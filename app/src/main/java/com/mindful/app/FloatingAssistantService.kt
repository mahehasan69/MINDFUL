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
import android.view.MotionEvent
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import java.util.Calendar
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class FloatingAssistantService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val usageExecutor = Executors.newSingleThreadExecutor()
    private val usageRefreshRunning = AtomicBoolean(false)
    @Volatile private var destroyed = false
    private var windowManager: WindowManager? = null
    private var bubble: LinearLayout? = null
    private var counter: TextView? = null
    private var reelCounter: TextView? = null
    private var expanded = false
    private var layoutParams: LayoutParams? = null
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragged = false

    private val refreshTask = object : Runnable {
        override fun run() {
            updateCounter()
            handler.postDelayed(this, 15_000L)
        }
    }
    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        showBubble()
        updateCounter()
        updateReelCounter()
        handler.postDelayed(refreshTask, 15_000L)
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel("mindful_overlay", "MINDFUL floating assistant", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, "mindful_overlay") else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }.setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("MINDFUL assistant is active")
            .setContentText("Your daily social-app usage is shown in the floating assistant.")
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(553, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(553, notification)
    }

    private fun showBubble() {
        if (!android.provider.Settings.canDrawOverlays(this)) { stopSelf(); return }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), dp(8), dp(13), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(246, 9, 31, 24))
                cornerRadius = dp(30).toFloat()
                setStroke(dp(1), Color.rgb(89, 205, 151))
            }
            elevation = dp(10).toFloat()
        }
        val brain = TextView(this).apply {
            text = "🧠"
            textSize = 19f
            setPadding(0, 0, dp(7), 0)
        }
        val value = TextView(this).apply {
            text = "--:--"
            textSize = 13f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val reels = TextView(this).apply {
            text = "  🎞️ 0"
            textSize = 12f
            setTextColor(Color.rgb(155, 224, 188))
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(8), 0, 0, 0)
        }
        root.addView(brain)
        root.addView(value)
        root.addView(reels)
        bubble = root
        counter = value
        reelCounter = reels

        @Suppress("DEPRECATION") val legacyType = LayoutParams.TYPE_PHONE
        val type = if (Build.VERSION.SDK_INT >= 26) LayoutParams.TYPE_APPLICATION_OVERLAY else legacyType
        val prefs = getSharedPreferences("mindful_overlay", MODE_PRIVATE)
        val params = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, type,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("bubble_x", dp(18)).coerceAtLeast(0)
            y = prefs.getInt("bubble_y", dp(260)).coerceAtLeast(dp(40))
        }
        layoutParams = params
        root.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > dp(5) || abs(dy) > dp(5)) dragged = true
                    if (dragged) {
                        params.x = (startX + dx).coerceAtLeast(0)
                        params.y = (startY + dy).coerceAtLeast(dp(30))
                        try { windowManager?.updateViewLayout(root, params) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (dragged) {
                        prefs.edit().putInt("bubble_x", params.x).putInt("bubble_y", params.y).apply()
                    } else {
                        expanded = !expanded
                        updateCounter()
                    }
                    true
                }
                else -> true
            }
        }
        try { windowManager?.addView(root, params) } catch (_: Exception) { stopSelf() }
    }

    private fun updateCounter() {
        if (!usageRefreshRunning.compareAndSet(false, true)) return
        usageExecutor.execute {
            try {
                val start = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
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
                handler.post {
                    if (!destroyed) {
                        counter?.text = if (expanded) "$label today" else label
                        updateReelCounter()
                    }
                }
            } catch (_: Exception) {
                // Keep the last displayed value if Android temporarily withholds usage history.
            } finally {
                usageRefreshRunning.set(false)
            }
        }
    }

    private fun updateReelCounter() {
        val reelPrefs = getSharedPreferences(FocusBlockAccessibilityService.REEL_PREFS, MODE_PRIVATE)
        val today = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
            .format(java.util.Date())
        val savedDay = reelPrefs.getString(FocusBlockAccessibilityService.KEY_REEL_DAY, null)
        val reelCount = if (savedDay == today) reelPrefs.getInt(FocusBlockAccessibilityService.KEY_REEL_COUNT, 0) else 0
        reelCounter?.text = "🎞️ $reelCount"
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        destroyed = true
        usageExecutor.shutdownNow()
        handler.removeCallbacks(refreshTask)
        try { bubble?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
        bubble = null
        counter = null
        reelCounter = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}