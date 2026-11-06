package com.mindful.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Opt-in focus guard. It reads only the foreground package name from accessibility
 * events; it does not inspect screen text, clicks, passwords, or transmit data.
 */
class FocusBlockAccessibilityService : AccessibilityService() {
    private var lastRedirectAt = 0L
    private var lastScrollCountAt = 0L
    private var lastScrollPackage: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val packageName = event.packageName?.toString() ?: return
        if (packageName == applicationContext.packageName) return

        // Count distinct vertical-scroll gestures in supported short-video/social apps.
        // Android does not expose a reliable "this exact item was a Reel" signal here,
        // so this is an estimate, not a guaranteed count of videos fully watched.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED &&
            packageName in REEL_MONITOR_PACKAGES) {
            val now = System.currentTimeMillis()
            if (packageName != lastScrollPackage || now - lastScrollCountAt >= 1400L) {
                lastScrollPackage = packageName
                lastScrollCountAt = now
                val prefs = getSharedPreferences(REEL_PREFS, MODE_PRIVATE)
                val today = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                    .format(java.util.Date(now))
                val savedDay = prefs.getString(KEY_REEL_DAY, null)
                val count = if (savedDay == today) prefs.getInt(KEY_REEL_COUNT, 0) else 0
                prefs.edit().putString(KEY_REEL_DAY, today)
                    .putInt(KEY_REEL_COUNT, count + 1).apply()
            }
        }

        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return

        val prefs = getSharedPreferences(FocusSessionService.PREFS, MODE_PRIVATE)
        val endTime = prefs.getLong(FocusSessionService.KEY_END_TIME, 0L)
        val blockingEnabled = prefs.getBoolean(KEY_BLOCK_SOCIAL_APPS, true)
        if (!blockingEnabled || endTime <= System.currentTimeMillis()) return
        if (packageName !in BLOCKED_PACKAGES) return

        val now = System.currentTimeMillis()
        if (now - lastRedirectAt < 1200L) return
        lastRedirectAt = now
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    override fun onInterrupt() = Unit

    companion object {
        const val KEY_BLOCK_SOCIAL_APPS = "block_social_apps"
        const val REEL_PREFS = "mindful_reel_monitor"
        const val KEY_REEL_DAY = "reel_day"
        const val KEY_REEL_COUNT = "reel_count"
        val REEL_MONITOR_PACKAGES = setOf(
            "com.facebook.katana",
            "com.instagram.android",
            "com.zhiliaoapp.musically"
        )
        val BLOCKED_PACKAGES = setOf(
            "com.facebook.katana",
            "com.zhiliaoapp.musically",
            "com.instagram.android"
        )
    }
}
