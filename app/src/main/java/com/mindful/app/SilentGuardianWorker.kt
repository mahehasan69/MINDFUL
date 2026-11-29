package com.mindful.app

import android.Manifest
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageStatsManager
import android.app.usage.UsageEvents
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Periodically checks the user's daily screen-time goal and sends at most two
 * gentle alerts per day: at 80% and 100%. It never blocks or closes other apps.
 *
 * WorkManager's periodic schedule is best-effort; Android may delay checks
 * because of Doze, battery restrictions, or vendor background limits.
 */
class SilentGuardianWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {

    override fun doWork(): Result {
        val context = applicationContext
        if (!hasUsageAccess(context) || !canPostNotifications(context)) return Result.success()

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // A job may already be running when the user turns the feature off.
        // Re-check the persisted switch inside the worker before doing anything.
        if (!prefs.getBoolean(KEY_ENABLED, false)) return Result.success()
        val goalMinutes = prefs.getInt(KEY_GOAL_MINUTES, DEFAULT_GOAL_MINUTES).coerceAtLeast(1)
        val now = System.currentTimeMillis()
        val dayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val usageManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val trackedPackages = context.packageManager.getInstalledApplications(0)
            .asSequence()
            .map { it.packageName }
            .filter { it != context.packageName && context.packageManager.getLaunchIntentForPackage(it) != null }
            .toSet()

        // Match the Insights headline: count the union of tracked foreground
        // intervals, not the sum of per-app durations (which can overlap).
        val events = usageManager.queryEvents(dayStart, now) ?: return Result.retry()
        val activePackages = mutableSetOf<String>()
        var intervalStart = 0L
        var totalForegroundMillis = 0L
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName
            if (pkg !in trackedPackages) continue
            val resumed = event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            val paused = event.eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
                event.eventType == UsageEvents.Event.MOVE_TO_BACKGROUND

            if (resumed) {
                val wasEmpty = activePackages.isEmpty()
                activePackages.add(pkg)
                if (wasEmpty && activePackages.isNotEmpty()) intervalStart = event.timeStamp
            } else if (paused) {
                activePackages.remove(pkg)
                if (activePackages.isEmpty() && intervalStart > 0L) {
                    totalForegroundMillis += (event.timeStamp - intervalStart).coerceAtLeast(0L)
                    intervalStart = 0L
                }
            }
        }
        if (activePackages.isNotEmpty() && intervalStart > 0L) {
            totalForegroundMillis += (now - intervalStart).coerceAtLeast(0L)
        }
        val usedMinutes = totalForegroundMillis / 60_000L

        val threshold = when {
            usedMinutes >= goalMinutes -> 100
            usedMinutes >= (goalMinutes * 0.8).toInt().coerceAtLeast(1) -> 80
            else -> return Result.success()
        }

        val dayKey = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now))
        val sentKey = "alert_${dayKey}_${goalMinutes}_${threshold}"
        synchronized(alertLock) {
            // Re-check both state and deduplication under one process-wide lock:
            // the initial one-time check and periodic check can overlap.
            if (!prefs.getBoolean(KEY_ENABLED, false) || prefs.getBoolean(sentKey, false)) {
                return Result.success()
            }
            try {
                postAlert(context, usedMinutes, goalMinutes, threshold)
                prefs.edit().putBoolean(sentKey, true).apply()
            } catch (error: Exception) {
                android.util.Log.e("MindfulSilentGuardian", "Unable to post screen-time reminder", error)
                return Result.retry()
            }
        }
        return Result.success()
    }

    private fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun canPostNotifications(context: Context): Boolean {
        val runtimePermissionGranted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return runtimePermissionGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun postAlert(context: Context, usedMinutes: Long, goalMinutes: Int, threshold: Int) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Silent Guardian", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Gentle reminders when you approach your daily screen-time goal."
                }
            )
        }

        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (threshold == 100) "Daily screen-time goal reached" else "You're nearing your screen-time goal"
        val message = if (threshold == 100) {
            "You've used ${formatMinutes(usedMinutes)} of your ${formatMinutes(goalMinutes.toLong())} daily goal. Take a mindful pause."
        } else {
            "You've used ${formatMinutes(usedMinutes)} of your ${formatMinutes(goalMinutes.toLong())} daily goal."
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        manager.notify(
            if (threshold == 100) NOTIFICATION_REACHED_ID else NOTIFICATION_NEAR_ID,
            builder.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(Notification.BigTextStyle().bigText(message))
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build()
        )
    }

    private fun formatMinutes(minutes: Long): String {
        val hours = minutes / 60L
        val remainder = minutes % 60L
        return if (hours > 0L) "${hours}h ${remainder}m" else "${remainder}m"
    }

    companion object {
        private val alertLock = Any()
        const val PREFS = "mindful_guardian"
        const val KEY_ENABLED = "enabled"
        const val KEY_GOAL_MINUTES = "goal_minutes"
        const val DEFAULT_GOAL_MINUTES = 180
        const val UNIQUE_WORK_NAME = "mindful_silent_guardian"
        const val UNIQUE_INITIAL_WORK_NAME = "mindful_silent_guardian_initial"
        private const val CHANNEL_ID = "mindful_silent_guardian_alerts"
        private const val NOTIFICATION_NEAR_ID = 801
        private const val NOTIFICATION_REACHED_ID = 802
    }
}
