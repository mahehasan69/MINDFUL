package com.mindful.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun guardianWarningThreshold(goalMinutes: Int): Long =
    (goalMinutes.coerceAtLeast(0).toLong() * 80L) / 100L

internal fun guardianAlertStage(trackedMinutes: Long, goalMinutes: Int): Int = when {
    goalMinutes <= 0 || trackedMinutes < guardianWarningThreshold(goalMinutes) -> 0
    trackedMinutes < goalMinutes.toLong() -> 1
    else -> 2
}

/** Alerts are evaluated only when the app refreshes usage data; this is not a background monitor. */
internal object GuardianAlerts {
    private const val PREFS = "mindful_guardian"
    private const val CHANNEL_ID = "mindful_guardian_alerts"
    private const val WARNING_ID = 801
    private const val GOAL_ID = 802

    fun evaluate(context: Context, trackedMinutes: Long, goalMinutes: Int) {
        if (!context.getSharedPreferences("mindful_memory_garden", Context.MODE_PRIVATE)
                .getBoolean("guardian_alerts_enabled", false)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val stage = guardianAlertStage(trackedMinutes, goalMinutes)
        if (stage == 0) return

        val day = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val warningSent = prefs.getString("warning_day", null) == day
        val goalSent = prefs.getString("goal_day", null) == day
        if (stage >= 1 && !warningSent) {
            show(context, WARNING_ID, "You're approaching your intention",
                "You've reached 80% of your daily screen-time intention.")
            prefs.edit().putString("warning_day", day).apply()
        }
        if (stage >= 2 && !goalSent) {
            show(context, GOAL_ID, "Daily intention reached",
                "You've reached your daily screen-time intention. Take a moment to choose what comes next.")
            prefs.edit().putString("goal_day", day).apply()
        }
    }

    private fun show(context: Context, id: Int, title: String, message: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Silent Guardian", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }
}
