package com.mindful.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

class FocusSessionService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var endTime = 0L

    private val ticker = object : Runnable {
        override fun run() {
            val remaining = endTime - System.currentTimeMillis()
            if (remaining <= 0L) {
                clearSession()
                stopSelf()
                return
            }
            updateNotification(remaining)
            handler.postDelayed(this, minOf(15_000L, remaining))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                clearSession()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                endTime = intent.getLongExtra(EXTRA_END_TIME, 0L)
                if (endTime <= System.currentTimeMillis()) {
                    clearSession()
                    stopSelf()
                    return START_NOT_STICKY
                }
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putLong(KEY_END_TIME, endTime).apply()
                startAsForeground()
                handler.removeCallbacks(ticker)
                handler.post(ticker)
            }
            else -> {
                endTime = getSharedPreferences(PREFS, MODE_PRIVATE).getLong(KEY_END_TIME, 0L)
                if (endTime <= System.currentTimeMillis()) {
                    clearSession()
                    stopSelf()
                    return START_NOT_STICKY
                }
                startAsForeground()
                handler.post(ticker)
            }
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        ensureChannel()
        val notification = buildNotification(endTime - System.currentTimeMillis())
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(remaining: Long) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(remaining))
    }

    private fun buildNotification(remaining: Long): Notification {
        val totalSeconds = (remaining.coerceAtLeast(0L) / 1000L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder.setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("MINDFUL focus session")
            .setContentText(String.format("%02d:%02d remaining · Stay with your intention", minutes, seconds))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Focus sessions", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun clearSession() {
        handler.removeCallbacks(ticker)
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(KEY_END_TIME).apply()
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.mindful.app.focus.START"
        const val ACTION_STOP = "com.mindful.app.focus.STOP"
        const val EXTRA_END_TIME = "focus_end_time"
        const val PREFS = "mindful_focus"
        const val KEY_END_TIME = "end_time"
        private const val CHANNEL_ID = "mindful_focus_sessions"
        private const val NOTIFICATION_ID = 605
    }
}
