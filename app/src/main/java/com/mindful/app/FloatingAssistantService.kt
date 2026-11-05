package com.mindful.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.TextView
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import java.util.Calendar

class FloatingAssistantService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var bubble: TextView? = null
    private var expanded = false

    private val refreshTask = object : Runnable {
        override fun run() {
            updateCounter()
            handler.postDelayed(this, 60_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        showBubble()
        updateCounter()
        handler.postDelayed(refreshTask, 60_000L)
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel("mindful_overlay", "MINDFUL floating assistant", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, "mindful_overlay")
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("MINDFUL assistant is active")
            .setContentText("Your social screen-time counter is available on top of other apps.")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(553, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(553, notification)
        }
    }

    private fun showBubble() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        bubble = TextView(this).apply {
            text = "🧠  --:--"
            textSize = 13f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(16, 11, 16, 11)
            background = GradientDrawable().apply {
                setColor(Color.argb(238, 19, 42, 34))
                cornerRadius = 60f
                setStroke(2, Color.rgb(89, 205, 151))
            }
            elevation = 12f
            setOnClickListener {
                expanded = !expanded
                updateCounter()
            }
        }
        @Suppress("DEPRECATION") val legacyType = LayoutParams.TYPE_PHONE
        val type = if (Build.VERSION.SDK_INT >= 26) LayoutParams.TYPE_APPLICATION_OVERLAY else legacyType
        val params = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, type,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 18
            y = 150
        }
        try {
            windowManager?.addView(bubble, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun updateCounter() {
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val manager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val stats = manager.queryAndAggregateUsageStats(start, System.currentTimeMillis())
        val socialPackages = setOf(
            "com.facebook.katana", "com.instagram.android", "com.zhiliaoapp.musically",
            "com.google.android.youtube", "com.twitter.android", "com.snapchat.android",
            "com.reddit.frontpage", "com.threads"
        )
        val minutes = stats.filterKeys { it in socialPackages }.values.sumOf { it.totalTimeInForeground } / 60_000L
        val label = String.format("%dh %02dm", minutes / 60, minutes % 60)
        bubble?.text = if (expanded) "🧠  MINDFUL  •  $label today  •  tap to collapse" else "🧠  $label"
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        handler.removeCallbacks(refreshTask)
        try {
            bubble?.let { windowManager?.removeView(it) }
        } catch (_: Exception) { }
        bubble = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
