package com.mindful.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Opt-in focus guard. It reads only the foreground package name from accessibility
 * events; it does not inspect screen text, clicks, passwords, or transmit data.
 */
class FocusBlockAccessibilityService : AccessibilityService() {
    private var lastRedirectAt = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return

        val packageName = event.packageName?.toString() ?: return
        if (packageName == applicationContext.packageName) return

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
        val BLOCKED_PACKAGES = setOf(
            "com.facebook.katana",
            "com.zhiliaoapp.musically",
            "com.instagram.android"
        )
    }
}
