package com.mindful.app

import android.app.AppOpsManager
import android.Manifest
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.lifecycleScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import com.mindful.app.ui.theme.MINDFULTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFFF5F5F7)
private val Forest = Color(0xFF1C1C1E)
private val Leaf = Color(0xFF0A84FF)
private val Mint = Color(0xFF30D158)
private val CanvasColor = Color(0xFF000000)
private val Muted = Color(0xFF98989D)
private val Line = Color(0xFF38383A)
private val SocialPackages = setOf(
    "com.facebook.katana", "com.instagram.android", "com.zhiliaoapp.musically",
    "com.google.android.youtube", "com.twitter.android", "com.snapchat.android",
    "com.reddit.frontpage", "com.threads"
)

private data class AppUsage(val packageName: String, val label: String, val minutes: Long, val opens: Int, val category: String)
private data class DayUsage(val label: String, val minutes: Long)
private data class HourUsage(val label: String, val minutes: Long)
private data class UsageSnapshot(
    val hasAccess: Boolean,
    val trackedMinutes: Long,
    val appUsage: List<AppUsage>,
    val weeklyAppUsage: List<AppUsage>,
    val monthlyAppUsage: List<AppUsage>,
    val weeklyUsage: List<DayUsage>,
    val monthlyUsage: List<DayUsage>,
    val hourlyUsage: List<HourUsage>
)

private fun categoryFallback(pkg: String, label: String): String {
    val value = (pkg + " " + label).lowercase(Locale.ROOT)
    return when {
        listOf("facebook", "instagram", "tiktok", "telegram", "whatsapp", "snapchat", "reddit", "threads").any { value.contains(it) } -> "Social"
        listOf("game", "clash", "pubg", "free fire", "roblox", "minecraft").any { value.contains(it) } -> "Games"
        listOf("youtube", "netflix", "spotify", "music", "video").any { value.contains(it) } -> "Entertainment"
        listOf("class", "school", "learn", "duolingo", "coursera", "study").any { value.contains(it) } -> "Education"
        else -> "Other"
    }
}

private fun appAccent(packageName: String): Color = when (packageName) {
    "com.google.android.youtube" -> Color(0xFFFF453A)
    "com.android.chrome" -> Color(0xFF0A84FF)
    "com.facebook.katana" -> Color(0xFF1877F2)
    "com.whatsapp" -> Color(0xFF25D366)
    "org.telegram.messenger" -> Color(0xFF2AABEE)
    "com.instagram.android" -> Color(0xFFE1306C)
    "com.zhiliaoapp.musically" -> Color(0xFFFE2C55)
    "com.google.android.gm" -> Color(0xFFEA4335)
    "com.google.android.apps.maps" -> Color(0xFF34A853)
    else -> Color(0xFF30D158)
}

class MainActivity : ComponentActivity() {
    private var hasUsageAccess by mutableStateOf(false)
    private var trackedMinutes by mutableStateOf(0L)
    private var appUsage by mutableStateOf<List<AppUsage>>(emptyList())
    private var weeklyAppUsage by mutableStateOf<List<AppUsage>>(emptyList())
    private var monthlyAppUsage by mutableStateOf<List<AppUsage>>(emptyList())
    private var weeklyUsage by mutableStateOf<List<DayUsage>>(emptyList())
    private var monthlyUsage by mutableStateOf<List<DayUsage>>(emptyList())
    private var hourlyUsage by mutableStateOf<List<HourUsage>>(emptyList())
    private var goalMinutes by mutableStateOf(180)
    private var overlayAllowed by mutableStateOf(false)
    private var overlayEnabled by mutableStateOf(false)
    private var adultProtectionActive by mutableStateOf(false)
    private var customBlockedDomains by mutableStateOf<Set<String>>(emptySet())
    private var siteInput by mutableStateOf("")
    private var siteInputError by mutableStateOf<String?>(null)
    private var focusEndTime by mutableStateOf(0L)
    private var focusBlockingReady by mutableStateOf(false)
    @Volatile private var usageRefreshInFlight = false
    private var silentGuardianEnabled by mutableStateOf(false)
    private var silentGuardianPermissionGranted by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshUsage()
        refreshOverlayState()
        refreshAdultProtectionState()
        customBlockedDomains = getSharedPreferences("mindful_protection", MODE_PRIVATE)
            .getStringSet(AdultContentVpnService.PREF_CUSTOM_DOMAINS, emptySet()).orEmpty().toSet()
        refreshFocusState()
        refreshFocusBlockingState()
        goalMinutes = getSharedPreferences(SilentGuardianWorker.PREFS, MODE_PRIVATE)
            .getInt(SilentGuardianWorker.KEY_GOAL_MINUTES, goalMinutes)
        silentGuardianEnabled = getSharedPreferences(SilentGuardianWorker.PREFS, MODE_PRIVATE)
            .getBoolean(SilentGuardianWorker.KEY_ENABLED, false)
        silentGuardianPermissionGranted = hasNotificationPermission()
        if (silentGuardianEnabled && silentGuardianPermissionGranted) scheduleSilentGuardian()
        setContent {
            MINDFULTheme {
                Surface(Modifier.fillMaxSize(), color = CanvasColor) {
                    MindfulApp(
                        hasUsageAccess = hasUsageAccess,
                        trackedMinutes = trackedMinutes,
                        appUsage = appUsage,
                        weeklyAppUsage = weeklyAppUsage,
                        monthlyAppUsage = monthlyAppUsage,
                        weeklyUsage = weeklyUsage,
                        monthlyUsage = monthlyUsage,
                        hourlyUsage = hourlyUsage,
                        goalMinutes = goalMinutes,
                        onEnableAccess = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                        onRefresh = { refreshUsage() },
                        onGoalChange = {
                            goalMinutes = it
                            getSharedPreferences(SilentGuardianWorker.PREFS, MODE_PRIVATE).edit()
                                .putInt(SilentGuardianWorker.KEY_GOAL_MINUTES, it).apply()
                        },
                        overlayAllowed = overlayAllowed,
                        overlayEnabled = overlayEnabled,
                        adultProtectionActive = adultProtectionActive,
                        onEnableAdultProtection = { requestAdultProtection() },
                        customBlockedDomains = customBlockedDomains,
                        siteInput = siteInput,
                        siteInputError = siteInputError,
                        onSiteInputChange = { siteInput = it; siteInputError = null },
                        onAddBlockedSite = { addBlockedSite() },
                        onRemoveBlockedSite = { removeBlockedSite(it) },
                        onEnableOverlay = { enableOverlay() },
                        onDisableOverlay = { disableOverlay() },
                        focusEndTime = focusEndTime,
                        focusBlockingReady = focusBlockingReady,
                        onEnableFocusBlocking = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        onStartFocus = { startFocusSession(it) },
                        onStopFocus = { stopFocusSession() },
                        silentGuardianEnabled = silentGuardianEnabled,
                        silentGuardianPermissionGranted = silentGuardianPermissionGranted,
                        onToggleSilentGuardian = { toggleSilentGuardian() }
                    )
                }
            }
        }
        window.decorView.post { startProtectionSetupIfNeeded() }
    }

    override fun onResume() {
        super.onResume()
        refreshUsage()
        refreshOverlayState()
        refreshAdultProtectionState()
        refreshFocusState()
        refreshFocusBlockingState()
        silentGuardianPermissionGranted = hasNotificationPermission()
        silentGuardianEnabled = getSharedPreferences(SilentGuardianWorker.PREFS, MODE_PRIVATE)
            .getBoolean(SilentGuardianWorker.KEY_ENABLED, false)
    }

    private fun hasNotificationPermission(): Boolean {
        val runtimePermissionGranted = android.os.Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return runtimePermissionGranted && NotificationManagerCompat.from(this).areNotificationsEnabled()
    }

    private fun toggleSilentGuardian() {
        silentGuardianPermissionGranted = hasNotificationPermission()
        if (silentGuardianEnabled) {
            WorkManager.getInstance(this).cancelUniqueWork(SilentGuardianWorker.UNIQUE_WORK_NAME)
            WorkManager.getInstance(this).cancelUniqueWork(SilentGuardianWorker.UNIQUE_INITIAL_WORK_NAME)
            getSharedPreferences(SilentGuardianWorker.PREFS, MODE_PRIVATE).edit()
                .putBoolean(SilentGuardianWorker.KEY_ENABLED, false).apply()
            silentGuardianEnabled = false
            return
        }
        if (!hasUsageAccess) {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            return
        }
        if (!silentGuardianPermissionGranted) {
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            } else {
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }
            return
        }
        getSharedPreferences(SilentGuardianWorker.PREFS, MODE_PRIVATE).edit()
            .putBoolean(SilentGuardianWorker.KEY_ENABLED, true)
            .putInt(SilentGuardianWorker.KEY_GOAL_MINUTES, goalMinutes)
            .apply()
        silentGuardianEnabled = true
        scheduleSilentGuardian()
    }

    private fun scheduleSilentGuardian() {
        val workManager = WorkManager.getInstance(this)
        val immediateCheck = OneTimeWorkRequestBuilder<SilentGuardianWorker>().build()
        workManager.enqueueUniqueWork(
            SilentGuardianWorker.UNIQUE_INITIAL_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            immediateCheck
        )
        val request = PeriodicWorkRequestBuilder<SilentGuardianWorker>(15, TimeUnit.MINUTES).build()
        workManager.enqueueUniquePeriodicWork(
            SilentGuardianWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    @Deprecated("Deprecated in Android API; retained for notification permission result")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATIONS) {
            silentGuardianPermissionGranted = hasNotificationPermission()
            if (silentGuardianPermissionGranted) toggleSilentGuardian()
        }
    }

    private fun refreshFocusBlockingState() {
        val expected = android.content.ComponentName(this, FocusBlockAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        focusBlockingReady = enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    private fun refreshFocusState() {
        val savedEnd = getSharedPreferences(FocusSessionService.PREFS, MODE_PRIVATE)
            .getLong(FocusSessionService.KEY_END_TIME, 0L)
        focusEndTime = if (savedEnd > System.currentTimeMillis()) savedEnd else 0L
    }

    private fun startFocusSession(minutes: Int) {
        val end = System.currentTimeMillis() + minutes * 60_000L
        getSharedPreferences(FocusSessionService.PREFS, MODE_PRIVATE).edit()
            .putLong(FocusSessionService.KEY_END_TIME, end).apply()
        focusEndTime = end
        val intent = Intent(this, FocusSessionService::class.java).apply {
            action = FocusSessionService.ACTION_START
            putExtra(FocusSessionService.EXTRA_END_TIME, end)
        }
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }

    private fun stopFocusSession() {
        stopService(Intent(this, FocusSessionService::class.java))
        getSharedPreferences(FocusSessionService.PREFS, MODE_PRIVATE).edit()
            .remove(FocusSessionService.KEY_END_TIME).apply()
        focusEndTime = 0L
    }

    private fun startProtectionSetupIfNeeded() {
        val prefs = getSharedPreferences(AdultContentVpnService.PREFS, MODE_PRIVATE)
        // Never activate the VPN merely because Android permission was granted.
        // Resume automatically only when the user previously enabled protection.
        if (!prefs.getBoolean(AdultContentVpnService.PREF_PROTECTION_ENABLED, false)) return
        if (VpnService.prepare(this) == null) {
            startAdultProtectionService()
        } else {
            // The user must grant VPN permission again from the protection control.
        }
    }

    private fun refreshAdultProtectionState() {
        adultProtectionActive = AdultContentVpnService.active
    }

    private fun addBlockedSite() {
        val raw = siteInput.trim()
        val candidate = if (raw.contains("://")) raw else "https://$raw"
        val host = runCatching { Uri.parse(candidate).host?.lowercase(Locale.ROOT)?.removePrefix("www.") }.getOrNull()
        val valid = host != null && host.length <= 253 && host.contains('.') &&
            host.split('.').all { label ->
                label.isNotEmpty() && label.length <= 63 &&
                    label.matches(Regex("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?"))
            }
        if (!valid || host == null) {
            siteInputError = "Enter a valid domain, like example.com"
            return
        }
        val updated = customBlockedDomains + host
        customBlockedDomains = updated
        getSharedPreferences("mindful_protection", MODE_PRIVATE).edit()
            .putStringSet(AdultContentVpnService.PREF_CUSTOM_DOMAINS, updated).apply()
        siteInput = ""
        siteInputError = null
        if (VpnService.prepare(this) == null) {
            startAdultProtectionService(AdultContentVpnService.ACTION_REFRESH_BLOCKLIST)
        } else {
            requestAdultProtection()
        }
    }

    private fun removeBlockedSite(domain: String) {
        val updated = customBlockedDomains - domain
        customBlockedDomains = updated
        getSharedPreferences("mindful_protection", MODE_PRIVATE).edit()
            .putStringSet(AdultContentVpnService.PREF_CUSTOM_DOMAINS, updated).apply()
        if (AdultContentVpnService.active) {
            startAdultProtectionService(AdultContentVpnService.ACTION_REFRESH_BLOCKLIST)
        }
    }

    private fun requestAdultProtection() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            @Suppress("DEPRECATION")
            startActivityForResult(prepareIntent, REQUEST_ADULT_VPN)
        } else {
            startAdultProtectionService()
        }
    }

    private fun startAdultProtectionService(action: String? = null) {
        getSharedPreferences("mindful_protection", MODE_PRIVATE).edit()
            .putBoolean(AdultContentVpnService.PREF_PROTECTION_ENABLED, true).apply()
        val monitorIntent = Intent(this, VpnHandoverMonitorService::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(monitorIntent) else startService(monitorIntent)
        val intent = Intent(this, AdultContentVpnService::class.java).apply { this.action = action }
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        lifecycleScope.launch {
            delay(350)
            refreshAdultProtectionState()
        }
    }

    @Deprecated("Deprecated in Android API; retained for VPN consent result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ADULT_VPN) {
            if (resultCode == RESULT_OK) {
                getSharedPreferences("mindful_protection", MODE_PRIVATE).edit().putBoolean("permission_granted", true).apply()
                startAdultProtectionService()
            }
            refreshAdultProtectionState()
        }
    }

    private fun refreshOverlayState() {
        overlayAllowed = Settings.canDrawOverlays(this)
        overlayEnabled = getSharedPreferences("mindful_overlay", MODE_PRIVATE).getBoolean("enabled", false)
    }

    private fun enableOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val intent = Intent(this, FloatingAssistantService::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        getSharedPreferences("mindful_overlay", MODE_PRIVATE).edit().putBoolean("enabled", true).apply()
        refreshOverlayState()
    }

    private fun disableOverlay() {
        stopService(Intent(this, FloatingAssistantService::class.java))
        getSharedPreferences("mindful_overlay", MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
        refreshOverlayState()
    }

    private fun refreshUsage() {
        if (usageRefreshInFlight) return
        usageRefreshInFlight = true
        lifecycleScope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) { buildUsageSnapshot() }
                hasUsageAccess = snapshot.hasAccess
                trackedMinutes = snapshot.trackedMinutes
                appUsage = snapshot.appUsage
                weeklyAppUsage = snapshot.weeklyAppUsage
                monthlyAppUsage = snapshot.monthlyAppUsage
                weeklyUsage = snapshot.weeklyUsage
                monthlyUsage = snapshot.monthlyUsage
                hourlyUsage = snapshot.hourlyUsage
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep the last successful snapshot if Android temporarily withholds usage history.
            } finally {
                usageRefreshInFlight = false
            }
        }
    }

    private fun buildUsageSnapshot(): UsageSnapshot {
        val access = checkUsageAccess()
        if (!access) {
            return UsageSnapshot(false, 0L, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        }
        val now = System.currentTimeMillis()
        val todayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val manager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val todayStats = manager.queryAndAggregateUsageStats(todayStart, now)
        val openCounts = mutableMapOf<String, Int>()
        val launchEvents = manager.queryEvents(todayStart, now)
        if (launchEvents != null) {
            val launchEvent = android.app.usage.UsageEvents.Event()
            var foregroundPackage: String? = null
            while (launchEvents.hasNextEvent()) {
                launchEvents.getNextEvent(launchEvent)
                val pkg = launchEvent.packageName
                val resumed = launchEvent.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ||
                    launchEvent.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
                val paused = launchEvent.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED ||
                    launchEvent.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND
                if (resumed && pkg != packageName && pkg != foregroundPackage) {
                    openCounts[pkg] = (openCounts[pkg] ?: 0) + 1
                    foregroundPackage = pkg
                } else if (paused && pkg == foregroundPackage) {
                    foregroundPackage = null
                }
            }
        }
        val launchableApps = packageManager.getInstalledApplications(0)
            .filter { it.packageName != packageName && packageManager.getLaunchIntentForPackage(it.packageName) != null }
        val trackedPackages = launchableApps.mapTo(hashSetOf()) { it.packageName }

        // Count the union of foreground intervals, not the sum of every app's
        // UsageStats duration. Some Android builds report overlapping app time.
        val totalEvents = manager.queryEvents(todayStart, now)
        val activeForegroundPackages = hashSetOf<String>()
        var foregroundIntervalStart = 0L
        var totalForegroundMillis = 0L
        if (totalEvents != null) {
            val event = android.app.usage.UsageEvents.Event()
            while (totalEvents.hasNextEvent()) {
                totalEvents.getNextEvent(event)
                val pkg = event.packageName
                if (pkg !in trackedPackages) continue
                val resumed = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ||
                    event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
                val paused = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED ||
                    event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND

                if (resumed) {
                    val wasEmpty = activeForegroundPackages.isEmpty()
                    activeForegroundPackages.add(pkg)
                    if (wasEmpty && activeForegroundPackages.isNotEmpty()) {
                        foregroundIntervalStart = event.timeStamp
                    }
                } else if (paused) {
                    activeForegroundPackages.remove(pkg)
                    if (activeForegroundPackages.isEmpty() && foregroundIntervalStart > 0L) {
                        totalForegroundMillis += (event.timeStamp - foregroundIntervalStart).coerceAtLeast(0L)
                        foregroundIntervalStart = 0L
                    }
                }
            }
        }
        if (activeForegroundPackages.isNotEmpty() && foregroundIntervalStart > 0L) {
            totalForegroundMillis += (now - foregroundIntervalStart).coerceAtLeast(0L)
        }
        val elapsedTodayMillis = (now - todayStart).coerceAtLeast(0L)
        val totalMinutes = (totalForegroundMillis.coerceIn(0L, elapsedTodayMillis) / 60_000L)
        fun buildAppBreakdown(start: Long, end: Long): List<AppUsage> {
            val stats = manager.queryAndAggregateUsageStats(start, end)
            val opens = mutableMapOf<String, Int>()
            val events = manager.queryEvents(start, end)
            if (events != null) {
                val event = android.app.usage.UsageEvents.Event()
                var foregroundPackage: String? = null
                while (events.hasNextEvent()) {
                    events.getNextEvent(event)
                    val pkg = event.packageName
                    val resumed = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ||
                        event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
                    val paused = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED ||
                        event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND
                    if (resumed && pkg != packageName && pkg != foregroundPackage) {
                        opens[pkg] = (opens[pkg] ?: 0) + 1
                        foregroundPackage = pkg
                    } else if (paused && pkg == foregroundPackage) {
                        foregroundPackage = null
                    }
                }
            }
            return launchableApps.mapNotNull { app ->
                val appMillis = stats[app.packageName]?.totalTimeInForeground ?: 0L
                if (appMillis < 30_000L) return@mapNotNull null
                val label = packageManager.getApplicationLabel(app).toString()
                val category = when (app.category) {
                    android.content.pm.ApplicationInfo.CATEGORY_GAME -> "Games"
                    android.content.pm.ApplicationInfo.CATEGORY_AUDIO,
                    android.content.pm.ApplicationInfo.CATEGORY_VIDEO,
                    android.content.pm.ApplicationInfo.CATEGORY_IMAGE -> "Entertainment"
                    android.content.pm.ApplicationInfo.CATEGORY_SOCIAL -> "Social"
                    android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
                    else -> categoryFallback(app.packageName, label)
                }
                AppUsage(app.packageName, label, (appMillis + 30_000L) / 60_000L, opens[app.packageName] ?: 0, category)
            }.sortedByDescending { it.minutes }
        }
        val apps = buildAppBreakdown(todayStart, now)
        val todayAppTotalMinutes = apps.sumOf { it.minutes }

        val monthStart = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        // Build daily totals from the union of foreground intervals. Summing
        // per-package UsageStats can double-count overlapping activity windows.
        fun buildDailyUnion(start: Long, end: Long): Map<String, Long> {
            val totals = linkedMapOf<String, Long>()
            val events = manager.queryEvents(start, end)
                ?: throw IllegalStateException("Daily usage events are temporarily unavailable")
            val active = hashSetOf<String>()
            var intervalStart = 0L
            fun addInterval(from: Long, to: Long) {
                var cursor = maxOf(from, start)
                val finish = minOf(to, end)
                while (cursor < finish) {
                    val dayStart = Calendar.getInstance().apply {
                        timeInMillis = cursor
                        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    val nextDay = Calendar.getInstance().apply {
                        timeInMillis = dayStart
                        add(Calendar.DAY_OF_YEAR, 1)
                    }.timeInMillis
                    val segmentEnd = minOf(finish, nextDay)
                    val key = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(dayStart))
                    totals[key] = (totals[key] ?: 0L) + (segmentEnd - cursor).coerceAtLeast(0L)
                    cursor = segmentEnd
                }
            }
            val event = android.app.usage.UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val pkg = event.packageName
                if (pkg !in trackedPackages) continue
                val resumed = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ||
                    event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
                val paused = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED ||
                    event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND
                if (resumed) {
                    if (active.isEmpty()) intervalStart = event.timeStamp
                    active.add(pkg)
                } else if (paused) {
                    active.remove(pkg)
                    if (active.isEmpty() && intervalStart > 0L) {
                        addInterval(intervalStart, event.timeStamp)
                        intervalStart = 0L
                    }
                }
            }
            if (active.isNotEmpty() && intervalStart > 0L) addInterval(intervalStart, end)
            return totals
        }
        val dayFormatter = SimpleDateFormat("yyyyMMdd", Locale.US)
        val monthFormatter = SimpleDateFormat("d", Locale.getDefault())
        val monthMap = linkedMapOf<String, Long>()
        val monthDays = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
        for (day in 1..monthDays) monthMap[day.toString()] = 0L
        val monthlyUnion = buildDailyUnion(monthStart, now)
        monthlyUnion.forEach { (key, millis) ->
            val date = dayFormatter.parse(key) ?: return@forEach
            val dayKey = monthFormatter.format(date)
            if (monthMap.containsKey(dayKey)) monthMap[dayKey] = millis
        }
        val monthly = monthMap.map { (day, millis) -> DayUsage(day, millis / 60_000L) }
        val monthlyApps = buildAppBreakdown(monthStart, now)

        val hourTotals = LongArray(24)
        val todayEvents = manager.queryEvents(todayStart, now)
        val todayEvent = android.app.usage.UsageEvents.Event()
        val hourlyActivePackages = hashSetOf<String>()
        var hourlyIntervalStart = 0L
        fun addHourly(from: Long, to: Long) {
            var cursor = maxOf(from, todayStart)
            val finish = minOf(to, now)
            while (cursor < finish) {
                val cal = Calendar.getInstance().apply { timeInMillis = cursor }
                val nextHour = (cal.clone() as Calendar).apply {
                    add(Calendar.HOUR_OF_DAY, 1)
                    set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val segmentEnd = minOf(finish, nextHour)
                hourTotals[cal.get(Calendar.HOUR_OF_DAY)] += segmentEnd - cursor
                cursor = segmentEnd
            }
        }
        if (todayEvents != null) {
            while (todayEvents.hasNextEvent()) {
                todayEvents.getNextEvent(todayEvent)
                val pkg = todayEvent.packageName
                if (pkg !in trackedPackages) continue
                val type = todayEvent.eventType
                val resumed = type == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ||
                    type == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
                val paused = type == android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED ||
                    type == android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND
                if (resumed) {
                    if (hourlyActivePackages.isEmpty()) hourlyIntervalStart = todayEvent.timeStamp
                    hourlyActivePackages.add(pkg)
                } else if (paused) {
                    hourlyActivePackages.remove(pkg)
                    if (hourlyActivePackages.isEmpty() && hourlyIntervalStart > 0L) {
                        addHourly(hourlyIntervalStart, todayEvent.timeStamp)
                        hourlyIntervalStart = 0L
                    }
                }
            }
            if (hourlyActivePackages.isNotEmpty() && hourlyIntervalStart > 0L) addHourly(hourlyIntervalStart, now)
        }
        val hourly = hourTotals.mapIndexed { hour, millis ->
            HourUsage(String.format(Locale.getDefault(), "%02d", hour), millis / 60_000L)
        }

        val weekStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -6)
        }.timeInMillis
        val dayFormatter = SimpleDateFormat("yyyyMMdd", Locale.US)
        val dayLabels = SimpleDateFormat("EEE", Locale.getDefault())
        val weekMap = linkedMapOf<String, Long>()
        repeat(7) { offset ->
            val day = Calendar.getInstance().apply {
                timeInMillis = weekStart
                add(Calendar.DAY_OF_YEAR, offset)
            }
            weekMap[dayFormatter.format(day.time)] = 0L
        }
        val weeklyUnion = buildDailyUnion(weekStart, now)
        weeklyUnion.forEach { (key, millis) ->
            if (weekMap.containsKey(key)) weekMap[key] = millis
        }
        val weekly = weekMap.map { (key, millis) ->
            val date = dayFormatter.parse(key) ?: Date()
            DayUsage(dayLabels.format(date), millis / 60_000L)
        }
        val weeklyApps = buildAppBreakdown(weekStart, now)
        return UsageSnapshot(true, totalMinutes, apps, weeklyApps, monthlyApps, weekly, monthly, hourly)
    }

    companion object { private const val REQUEST_ADULT_VPN = 701; private const val REQUEST_NOTIFICATIONS = 702 }

    private fun checkUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
    }
}

@androidx.compose.runtime.Composable
private fun MindfulApp(
    hasUsageAccess: Boolean,
    trackedMinutes: Long,
    appUsage: List<AppUsage>,
    weeklyAppUsage: List<AppUsage>,
    monthlyAppUsage: List<AppUsage>,
    weeklyUsage: List<DayUsage>,
    monthlyUsage: List<DayUsage>,
    hourlyUsage: List<HourUsage>,
    goalMinutes: Int,
    onEnableAccess: () -> Unit,
    onRefresh: () -> Unit,
    onGoalChange: (Int) -> Unit,
    overlayAllowed: Boolean,
    overlayEnabled: Boolean,
    adultProtectionActive: Boolean,
    onEnableAdultProtection: () -> Unit,
    customBlockedDomains: Set<String>,
    siteInput: String,
    siteInputError: String?,
    onSiteInputChange: (String) -> Unit,
    onAddBlockedSite: () -> Unit,
    onRemoveBlockedSite: (String) -> Unit,
    onEnableOverlay: () -> Unit,
    onDisableOverlay: () -> Unit,
    focusEndTime: Long,
    focusBlockingReady: Boolean,
    onEnableFocusBlocking: () -> Unit,
    onStartFocus: (Int) -> Unit,
    onStopFocus: () -> Unit,
    silentGuardianEnabled: Boolean,
    silentGuardianPermissionGranted: Boolean,
    onToggleSilentGuardian: () -> Unit
) {
    var selectedTab by remember { mutableStateOf("Today") }
    Column(Modifier.fillMaxSize().background(CanvasColor)) {
        Box(Modifier.weight(1f)) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    (fadeIn(tween(260)) + slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it / 24 }) togetherWith
                        (fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 30 })
                },
                label = "mindful_screen_transition"
            ) { tab ->
                when (tab) {
                    "Today" -> HomeScreen(hasUsageAccess, trackedMinutes, goalMinutes, onEnableAccess, onRefresh, onGoalChange, overlayAllowed, overlayEnabled, adultProtectionActive, onEnableAdultProtection, customBlockedDomains, siteInput, siteInputError, onSiteInputChange, onAddBlockedSite, onRemoveBlockedSite, onEnableOverlay, onDisableOverlay)
                    "Digital Monitor" -> InsightsScreen(hasUsageAccess, trackedMinutes, appUsage, weeklyAppUsage, monthlyAppUsage, weeklyUsage, monthlyUsage, hourlyUsage, goalMinutes, onEnableAccess)
                    "Focus" -> FocusScreen(goalMinutes, onGoalChange, focusEndTime, focusBlockingReady, onEnableFocusBlocking, onStartFocus, onStopFocus, hasUsageAccess, silentGuardianEnabled, silentGuardianPermissionGranted, onToggleSilentGuardian)
                    else -> AccountScreen(hasUsageAccess, onEnableAccess, onRefresh)
                }
            }
        }
        BottomNavigation(selectedTab) { selectedTab = it }
    }
}

@androidx.compose.runtime.Composable
private fun HomeScreen(
    hasUsageAccess: Boolean,
    trackedMinutes: Long,
    goalMinutes: Int,
    onEnableAccess: () -> Unit,
    onRefresh: () -> Unit,
    onGoalChange: (Int) -> Unit,
    overlayAllowed: Boolean,
    overlayEnabled: Boolean,
    adultProtectionActive: Boolean,
    onEnableAdultProtection: () -> Unit,
    customBlockedDomains: Set<String>,
    siteInput: String,
    siteInputError: String?,
    onSiteInputChange: (String) -> Unit,
    onAddBlockedSite: () -> Unit,
    onRemoveBlockedSite: (String) -> Unit,
    onEnableOverlay: () -> Unit,
    onDisableOverlay: () -> Unit
) {
    val progress = (trackedMinutes.toFloat() / goalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)
    val date = SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(Date())
    val remaining = (goalMinutes - trackedMinutes).coerceAtLeast(0)
    val protectionContext = LocalContext.current
    val protectionPrefs = protectionContext.getSharedPreferences(AdultContentVpnService.PREFS, Context.MODE_PRIVATE)
    val downloadedDomainCount = protectionPrefs.getInt(AdultContentVpnService.PREF_BLOCKLIST_DOMAIN_COUNT, 0)
    val blocklistUpdatedAt = protectionPrefs.getLong(AdultContentVpnService.PREF_BLOCKLIST_UPDATED_AT, 0L)
    val blockedLookupCount = protectionPrefs.getLong(AdultContentVpnService.PREF_BLOCKED_LOOKUP_COUNT, 0L)
    val upstreamFailureCount = protectionPrefs.getLong(AdultContentVpnService.PREF_UPSTREAM_FAILURE_COUNT, 0L)
    val privateDnsMode = Settings.Global.getString(protectionContext.contentResolver, "private_dns_mode")
    val privateDnsEnabled = privateDnsMode != null && privateDnsMode != "off"
    val dark = Color(0xFF000000)
    val panel = Color(0xFF1C1C1E)
    val soft = Color(0xFF98989D)
    val motion = rememberInfiniteTransition(label = "mindful_home_motion")
    val gemFloat by motion.animateFloat(-7f, 7f, infiniteRepeatable(tween(2600), repeatMode = RepeatMode.Reverse), label = "gem_float")
    val glowPulse by motion.animateFloat(0.78f, 1.12f, infiniteRepeatable(tween(2200), repeatMode = RepeatMode.Reverse), label = "gem_glow")
    val animatedProgress by animateFloatAsState(progress, animationSpec = tween(900), label = "goal_progress")
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF000000), dark))).verticalScroll(rememberScrollState()).padding(horizontal = 21.dp, vertical = 17.dp),
        verticalArrangement = Arrangement.spacedBy(19.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("MINDFUL", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(date.uppercase(Locale.getDefault()), color = soft, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            }
            Box(Modifier.size(39.dp).clip(CircleShape).border(1.dp, Color(0xFF38383A), CircleShape).background(Color(0xFF1C1C1E)), contentAlignment = Alignment.Center) {
                Text("M", color = Mint, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
                .background(Brush.radialGradient(listOf(Color(0xFF343438), Color(0xFF1C1C1E), Color(0xFF000000))))
                .border(1.dp, Color(0xFF48484D), RoundedCornerShape(30.dp))
                .padding(horizontal = 18.dp, vertical = 17.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("YOUR ATTENTION, IN BALANCE", color = Color(0xFF98989D), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            Canvas(Modifier.fillMaxWidth().height(174.dp).graphicsLayer { translationY = gemFloat }) {
                val cx = size.width / 2f
                val cy = size.height * 0.51f
                drawCircle(Brush.radialGradient(listOf(Color(0x6648D6A0), Color.Transparent), center = androidx.compose.ui.geometry.Offset(cx, cy), radius = 118f * glowPulse), radius = 118f * glowPulse, center = androidx.compose.ui.geometry.Offset(cx, cy))
                drawCircle(Color(0x8830D158), radius = 3.5f, center = androidx.compose.ui.geometry.Offset(cx + 88f, cy + 34f))
                drawCircle(Color(0x6648D6A0), radius = 7f, center = androidx.compose.ui.geometry.Offset(cx + 88f, cy + 34f))
                val top = androidx.compose.ui.geometry.Offset(cx, cy - 68f)
                val left = androidx.compose.ui.geometry.Offset(cx - 45f, cy - 7f)
                val right = androidx.compose.ui.geometry.Offset(cx + 45f, cy - 7f)
                val bottom = androidx.compose.ui.geometry.Offset(cx, cy + 49f)
                val gem = androidx.compose.ui.graphics.Path().apply { moveTo(top.x, top.y); lineTo(right.x, right.y); lineTo(bottom.x, bottom.y); lineTo(left.x, left.y); close() }
                drawPath(gem, Brush.linearGradient(listOf(Color(0xFFB6FFE2), Color(0xFF40CDAA), Color(0xFF398CE0))))
                val facets = listOf(
                    Triple(top, androidx.compose.ui.geometry.Offset(cx, cy + 2f), left),
                    Triple(top, androidx.compose.ui.geometry.Offset(cx + 8f, cy - 1f), right),
                    Triple(left, androidx.compose.ui.geometry.Offset(cx, cy + 2f), bottom),
                    Triple(right, androidx.compose.ui.geometry.Offset(cx, cy + 2f), bottom)
                )
                facets.forEachIndexed { index, f ->
                    val path = androidx.compose.ui.graphics.Path().apply { moveTo(f.first.x,f.first.y); lineTo(f.second.x,f.second.y); lineTo(f.third.x,f.third.y); close() }
                    drawPath(path, listOf(Color(0x887DFFE0), Color(0x7772B9FF), Color(0x6654F0C4), Color(0x884B9DEB))[index])
                }
                drawLine(Color(0xFFDAFFF1), androidx.compose.ui.geometry.Offset(cx - 25f, cy - 36f), androidx.compose.ui.geometry.Offset(cx - 3f, cy - 55f), strokeWidth = 3f, cap = StrokeCap.Round)
                drawRoundRect(Color(0xFF020B08), topLeft = androidx.compose.ui.geometry.Offset(cx - 25f, cy + 51f), size = androidx.compose.ui.geometry.Size(50f, 8f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f))
            }
            Text("TOTAL SCREEN TIME TODAY", color = Color(0xFF98989D), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            Text(if (hasUsageAccess) formatDurationCompact(trackedMinutes) else "—", color = Color.White, fontSize = 39.sp, fontWeight = FontWeight.Light, letterSpacing = 1.sp)
            Text(
                if (hasUsageAccess) formatDurationWords(trackedMinutes) else "Connect screen-time access to see your total",
                color = Color(0xFF98989D),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            if (!hasUsageAccess) {
                Button(onClick = onEnableAccess, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = dark)) { Text("Connect screen time  →", fontWeight = FontWeight.Bold) }
            } else {
                Text("↻ Refresh usage", color = Mint, fontSize = 11.sp, modifier = Modifier.clickable { onRefresh() }.padding(top = 5.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(panel).border(1.dp, Color(0xFF38383A), RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("DAILY GOAL", color = soft, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(formatGoal(goalMinutes), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Your intention", color = soft, fontSize = 10.sp)
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(panel).border(1.dp, Color(0xFF38383A), RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("FOCUS METER", color = soft, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(if (hasUsageAccess) "${(animatedProgress * 100).toInt()}%" else "—", color = Mint, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(if (hasUsageAccess) "of daily limit used" else "Connect to calculate", color = soft, fontSize = 10.sp)
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(panel).border(1.dp, Color(0xFF38383A), RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("TIME LEFT", color = soft, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(if (hasUsageAccess) formatDuration(remaining) else "—", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text("until your goal", color = soft, fontSize = 10.sp)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF1C1C1E)).border(1.dp, Color(0xFF0A84FF), RoundedCornerShape(23.dp)).padding(17.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("ADULT CONTENT PROTECTION", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text("Block known adult domains across apps using private DNS filtering.", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(if (adultProtectionActive) "VPN filtering tunnel is running" else "Not active · Android VPN approval is required", color = Color(0xFF9BB9AA), fontSize = 11.sp)
            Button(onClick = onEnableAdultProtection, enabled = !adultProtectionActive, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF061712), disabledContainerColor = Color(0xFF38383A), disabledContentColor = Color.White)) {
                Text(if (adultProtectionActive) "Protection is active" else "Enable adult protection", fontWeight = FontWeight.Bold)
            }
            Text(if (downloadedDomainCount > 0) "$downloadedDomainCount downloaded adult domains + built-in protection" else "Built-in protection loaded · online blocklist sync pending", color = Color(0xFF9BB9AA), fontSize = 10.sp)
            Text(if (blocklistUpdatedAt > 0L) "Blocklist updated ${SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(blocklistUpdatedAt))}" else "Blocklist has not synced yet", color = Color(0xFF9BB9AA), fontSize = 10.sp)
            Text("$blockedLookupCount blocked DNS lookups · $upstreamFailureCount DNS forwarding errors", color = Color(0xFF9BB9AA), fontSize = 10.sp)
            if (privateDnsEnabled) Text("Android Private DNS is enabled. Encrypted DNS may bypass MINDFUL's DNS filter; switch Private DNS off for stronger coverage.", color = Color(0xFFFFB547), fontSize = 10.sp, lineHeight = 15.sp)
            Text("Limits: DNS filtering cannot reliably block app-level DNS-over-HTTPS or direct-IP connections, or remove explicit content inside social feeds.", color = Color(0xFF9BB9AA), fontSize = 10.sp, lineHeight = 15.sp)
        }
        SiteBlocklistCard(
            input = siteInput,
            inputError = siteInputError,
            protectionActive = adultProtectionActive,
            onInputChange = onSiteInputChange,
            onAdd = onAddBlockedSite
        )
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF102820)).border(1.dp, Color(0xFF38383A), RoundedCornerShape(23.dp)).padding(17.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("FLOATING MINDFUL ASSISTANT", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text("See your screen-time counter while using other apps.", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(if (overlayEnabled) "Assistant is enabled. You can turn it off anytime." else if (overlayAllowed) "Overlay permission is ready." else "Allow display over other apps to show the floating counter.", color = Color(0xFF9BB9AA), fontSize = 11.sp)
            Button(onClick = if (overlayEnabled) onDisableOverlay else onEnableOverlay, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF061712))) {
                Text(if (overlayEnabled) "Turn off floating assistant" else if (overlayAllowed) "Start floating assistant" else "Allow floating assistant", fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(panel).border(1.dp, Color(0xFF38383A), RoundedCornerShape(23.dp)).padding(17.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Your daily intention", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("Choose a limit that feels right", color = soft, fontSize = 10.sp)
                }
                Text(formatGoal(goalMinutes), color = Mint, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(120, 150, 180, 240).forEach { value ->
                    val selected = goalMinutes == value
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (selected) Color(0xFFB5F2D2) else Color(0xFF2C2C2E)).clickable { onGoalChange(value) }.padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                        Text(formatGoal(value), color = if (selected) dark else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Text("A little less scrolling. A little more living.", color = Color(0xFF98989D), fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 7.dp))
    }
}

@androidx.compose.runtime.Composable
private fun InsightsScreen(
    hasUsageAccess: Boolean,
    trackedMinutes: Long,
    appUsage: List<AppUsage>,
    weeklyAppUsage: List<AppUsage>,
    monthlyAppUsage: List<AppUsage>,
    weeklyUsage: List<DayUsage>,
    monthlyUsage: List<DayUsage>,
    hourlyUsage: List<HourUsage>,
    goalMinutes: Int,
    onEnableAccess: () -> Unit
) {
    var reportPeriod by remember { mutableStateOf("Day") }
    val soft = Color(0xFF98989D)
    val selectedApps = when (reportPeriod) {
        "Week" -> weeklyAppUsage
        "Month" -> monthlyAppUsage
        else -> appUsage
    }
    // Period totals use union foreground time. Per-app rows are individual
    // package durations and can overlap on Android multi-window/device builds.
    val selectedTotal = when (reportPeriod) {
        "Week" -> weeklyUsage.sumOf { it.minutes }
        "Month" -> monthlyUsage.sumOf { it.minutes }
        else -> trackedMinutes
    }
    val periodTitle = when (reportPeriod) {
        "Week" -> "THIS WEEK"
        "Month" -> "THIS MONTH"
        else -> "TODAY"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
        ScreenHeading("Digital Monitor", "Each period has its own total, app breakdown, and usage chart.")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF1C1C1E)).padding(6.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Day", "Week", "Month").forEach { period ->
                    val selected = reportPeriod == period
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (selected) Color(0xFFB5F2D2) else Color.Transparent).clickable { reportPeriod = period }.padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                        Text(period, color = if (selected) Color(0xFF101B16) else Color(0xFFB0B0B5), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C1E)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("TOTAL SCREEN TIME · $periodTitle", color = Color(0xFF98989D), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Text(if (hasUsageAccess) formatDuration(selectedTotal) else "Not connected", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold)
            Text(if (hasUsageAccess) "Unique foreground time from Android usage events. Individual app rows can overlap and may not add up to this total." else "Connect usage access to begin seeing your usage.", color = Color(0xFFB0B0B5), fontSize = 12.sp, lineHeight = 18.sp)
            if (!hasUsageAccess) Button(onClick = onEnableAccess, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) { Text("Connect screen time", fontWeight = FontWeight.Bold) }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF1C1C1E)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Text("APP BREAKDOWN · $periodTitle", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            if (!hasUsageAccess) {
                Text("Connect usage access to see your app rankings.", color = Muted, fontSize = 12.sp)
            } else if (selectedApps.isEmpty()) {
                Text("No app usage recorded for this period yet.", color = Muted, fontSize = 12.sp)
            } else {
                selectedApps.forEachIndexed { index, app ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                        Box(Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)).background(appAccent(app.packageName).copy(alpha = 0.16f)).border(1.dp, appAccent(app.packageName).copy(alpha = 0.30f), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                            AndroidView(
                                factory = { context -> ImageView(context).apply {
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                    tag = app.packageName
                                    try { setImageDrawable(context.packageManager.getApplicationIcon(app.packageName)) }
                                    catch (_: Exception) { setImageResource(android.R.drawable.sym_def_app_icon) }
                                } },
                                update = { view ->
                                    if (view.tag != app.packageName) {
                                        view.tag = app.packageName
                                        try { view.setImageDrawable(view.context.packageManager.getApplicationIcon(app.packageName)) }
                                        catch (_: Exception) { view.setImageResource(android.R.drawable.sym_def_app_icon) }
                                    }
                                },
                                modifier = Modifier.size(37.dp)
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(app.label, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                            Text("${formatDuration(app.minutes)}  ·  ${app.opens} opens  ·  ${app.category}", color = appAccent(app.packageName), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Box(Modifier.fillMaxWidth(0.92f).height(3.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF303034))) {
                                Box(Modifier.fillMaxWidth((app.minutes.toFloat() / (selectedApps.firstOrNull()?.minutes ?: 1L).coerceAtLeast(1L)).coerceIn(0f, 1f)).height(3.dp).background(Brush.horizontalGradient(listOf(appAccent(app.packageName), appAccent(app.packageName).copy(alpha = 0.45f)))))
                            }
                        }
                    }
                    if (index != selectedApps.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 56.dp).height(1.dp).background(Color(0xFF303034)))
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF1C1C1E)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("USAGE BY CATEGORY · $periodTitle", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            val categories = selectedApps.groupBy { it.category }.mapValues { entry -> entry.value.sumOf { it.minutes } }.toList().sortedByDescending { it.second }
            val categoryTotal = categories.sumOf { it.second }.coerceAtLeast(1L)
            categories.forEach { (name, minutes) ->
                val color = when (name) {
                    "Social" -> Color(0xFFE1306C)
                    "Games" -> Color(0xFFFF9F0A)
                    "Education" -> Color(0xFF30D158)
                    "Entertainment" -> Color(0xFF0A84FF)
                    "Productivity" -> Color(0xFFBF5AF2)
                    else -> Color(0xFF8E8E93)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(name, color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text(formatDuration(minutes), color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF303034))) {
                    Box(Modifier.fillMaxWidth(minutes.toFloat() / categoryTotal).height(7.dp).clip(RoundedCornerShape(8.dp)).background(color))
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF1C1C1E)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("HOURLY TIMELINE · TODAY", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            val peak = (hourlyUsage.maxOfOrNull { it.minutes } ?: 0L).coerceAtLeast(1L)
            Row(Modifier.fillMaxWidth().height(118.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                hourlyUsage.forEachIndexed { index, hour ->
                    Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.fillMaxWidth(0.72f).height((78f * hour.minutes.toFloat() / peak).coerceAtLeast(if (hour.minutes > 0) 3f else 1f).dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(if (hour.minutes > 0) Brush.verticalGradient(listOf(Mint, Leaf)) else Brush.verticalGradient(listOf(Color(0xFF303034), Color(0xFF303034)))))
                        }
                        if (index % 4 == 0) Text(hour.label, color = Muted, fontSize = 8.sp)
                    }
                }
            }
            Text("Foreground time grouped by the hour, based on Android usage events.", color = Muted, fontSize = 10.sp)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF1C1C1E)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("SCREEN-TIME REPORT", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            val reportData = when (reportPeriod) {
                "Day" -> hourlyUsage.map { DayUsage(it.label, it.minutes) }
                "Month" -> monthlyUsage
                else -> weeklyUsage
            }
            val reportTotal = reportData.sumOf { it.minutes }
            Text(if (reportPeriod == "Day") formatDuration(reportTotal) + " today" else if (reportPeriod == "Week") formatDuration(reportTotal) + " this week" else formatDuration(reportTotal) + " this month", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            val reportPeak = (reportData.maxOfOrNull { it.minutes } ?: 0L).coerceAtLeast(1L)
            Row(Modifier.fillMaxWidth().height(100.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                reportData.forEachIndexed { index, point ->
                    Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.fillMaxWidth(0.78f).height((70f * point.minutes.toFloat() / reportPeak).coerceAtLeast(if (point.minutes > 0) 3f else 1f).dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(Brush.verticalGradient(listOf(Color(0xFF30D158), Color(0xFF0A84FF)))))
                        }
                        if (reportPeriod != "Month" || index % 3 == 0 || index == reportData.lastIndex) Text(point.label, color = Muted, fontSize = 8.sp)
                    }
                }
            }
            Text(
                when (reportPeriod) {
                    "Day" -> "Hourly foreground time recorded today."
                    "Week" -> "Daily foreground time across the last 7 calendar days."
                    else -> "Daily foreground time from the start of this month."
                },
                color = Muted,
                fontSize = 10.sp
            )
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF102820)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Text("LAST 7 DAYS", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            if (!hasUsageAccess) {
                Text("Connect usage access to build your weekly trend.", color = soft, fontSize = 12.sp)
            } else {
                val maxDay = (weeklyUsage.maxOfOrNull { it.minutes } ?: 0L).coerceAtLeast(1L)
                Row(Modifier.fillMaxWidth().height(132.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    weeklyUsage.forEach { day ->
                        Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (day.minutes > 0) formatDuration(day.minutes) else "—", color = soft, fontSize = 8.sp, maxLines = 1)
                            Spacer(Modifier.height(5.dp))
                            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
                                Box(Modifier.fillMaxWidth(0.72f).height((92f * day.minutes.toFloat() / maxDay).coerceAtLeast(if (day.minutes > 0) 5f else 2f).dp).clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp)).background(Brush.verticalGradient(listOf(Mint, Leaf))))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(day.label, color = soft, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Text("Daily app foreground time, calculated on this device.", color = soft, fontSize = 10.sp)
            }
        }
        InfoTile("Your daily intention", formatGoal(goalMinutes), "A personal boundary you can change at any time.")
        InfoTile("Privacy", "On this device", "Usage totals are calculated locally. MINDFUL does not upload your screen-time data.")
    }
}

@androidx.compose.runtime.Composable
private fun FocusScreen(
    goalMinutes: Int,
    onGoalChange: (Int) -> Unit,
    focusEndTime: Long,
    focusBlockingReady: Boolean,
    onEnableFocusBlocking: () -> Unit,
    onStartFocus: (Int) -> Unit,
    onStopFocus: () -> Unit,
    hasUsageAccess: Boolean,
    silentGuardianEnabled: Boolean,
    silentGuardianPermissionGranted: Boolean,
    onToggleSilentGuardian: () -> Unit
) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(focusEndTime) {
        while (focusEndTime > 0L) {
            now = System.currentTimeMillis()
            if (now >= focusEndTime) {
                onStopFocus()
                break
            }
            delay(1000L)
        }
    }
    val active = focusEndTime > now
    val secondsLeft = if (active) ((focusEndTime - now + 999L) / 1000L).coerceAtLeast(0L) else 0L
    val timeLabel = String.format(Locale.getDefault(), "%02d:%02d", secondsLeft / 60L, secondsLeft % 60L)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
        ScreenHeading("Find your focus", "Give one thing your full attention. MINDFUL will keep your session on track.")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(27.dp)).background(Brush.linearGradient(listOf(Color(0xFF2C2C2E), Ink))).padding(23.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (active) "FOCUS SESSION IN PROGRESS" else "YOUR NEXT FOCUS SESSION", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text(if (active) timeLabel else "Ready?", color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Light, letterSpacing = 1.5.sp)
            Text(if (active) "Stay present. One task at a time." else "Choose a duration and begin when you're ready.", color = Color(0xFFB0B0B5), fontSize = 13.sp)
            if (active) {
                Button(onClick = onStopFocus, modifier = Modifier.fillMaxWidth().height(50.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF453A), contentColor = Color(0xFFFFFFFF))) {
                    Text("End focus session", fontWeight = FontWeight.Bold)
                }
            } else {
                Text("No session running", color = Color(0xFF9BB9AA), fontSize = 11.sp)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C1E)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("SILENT GUARDIAN", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("Gentle screen-time alerts", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
                when {
                    silentGuardianEnabled && silentGuardianPermissionGranted -> "On · Checks approximately every 15 minutes. Android may delay background checks."
                    !hasUsageAccess -> "Connect usage access first so MINDFUL can calculate your screen time and trigger alerts."
                    !silentGuardianPermissionGranted -> "Notification permission is off. Allow alerts to receive gentle reminders."
                    else -> "Get one reminder near 80% of your daily goal and another when you reach it. This does not block apps."
                },
                color = Muted, fontSize = 11.sp, lineHeight = 16.sp
            )
            Button(
                onClick = onToggleSilentGuardian,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (silentGuardianEnabled) Color(0xFF38383A) else Mint, contentColor = if (silentGuardianEnabled) Color.White else Color(0xFF062015))
            ) {
                Text(if (silentGuardianEnabled) "Turn off Silent Guardian" else if (!silentGuardianPermissionGranted) "Allow alerts" else "Enable Silent Guardian", fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C1E)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("DISTRACTION BLOCKER", color = Leaf, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("Facebook · TikTok · Instagram", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
                if (focusBlockingReady) "App blocking is ready. During an active focus session, opening any of these apps sends you back to your home screen."
                else "Enable MINDFUL in Android Accessibility settings. Then these three apps will be blocked only while a focus session is running.",
                color = Muted, fontSize = 11.sp, lineHeight = 16.sp
            )
            if (!focusBlockingReady) {
                Button(onClick = onEnableFocusBlocking, modifier = Modifier.fillMaxWidth().height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = Leaf)) {
                    Text("Enable app blocking")
                }
            } else {
                Text("✓ ACCESSIBILITY CONNECTED", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text("Choose your session", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            listOf(25, 45, 60, 90).forEach { minutes ->
                val label = if (minutes == 60) "1h" else if (minutes == 90) "1.5h" else minutes.toString() + "m"
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .background(if (active) Color(0xFF2C2C2E) else Color(0xFF1C1C1E))
                        .border(1.dp, if (!active) Leaf.copy(alpha = 0.35f) else Line, RoundedCornerShape(16.dp))
                        .clickable(enabled = !active) { onStartFocus(minutes) }.padding(vertical = 17.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(label, color = if (active) Muted else Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("FOCUS", color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                }
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C1E)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("YOUR DAILY INTENTION", color = Leaf, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(formatGoal(goalMinutes), color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text("Your daily screen-time goal across launchable apps. Focus sessions are separate from this limit.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Text("A small promise to yourself", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("Put your phone aside when you can. Your session timer continues if you leave MINDFUL or lock your screen.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
    }
}


@androidx.compose.runtime.Composable
private fun SiteBlocklistCard(
    input: String,
    inputError: String?,
    protectionActive: Boolean,
    onInputChange: (String) -> Unit,
    onAdd: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp))
            .background(Color(0xFF171719))
            .border(1.dp, Color(0xFF38383A), RoundedCornerShape(23.dp))
            .padding(17.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Text("YOUR BLOCKLIST", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Text("Add any distracting website", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("Add a domain once. MINDFUL will block that domain and its subdomains alongside the built-in adult filter.", color = Color(0xFF9BB9AA), fontSize = 11.sp, lineHeight = 16.sp)
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("example.com", color = Color(0xFF77777D)) },
            label = { Text("Website domain") }
        )
        if (inputError != null) Text(inputError, color = Color(0xFFFF6B6B), fontSize = 11.sp)
        Button(
            onClick = onAdd,
            enabled = input.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF061712))
        ) { Text("Add to blocklist", fontWeight = FontWeight.Bold) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (protectionActive) Mint else Color(0xFFFFB547)))
            Text(if (protectionActive) "Filtering service is running" else "VPN protection needs to be enabled",
                color = if (protectionActive) Mint else Color(0xFFFFB547), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(
            "Your custom blocked domains are saved privately. MINDFUL keeps filtering them without displaying their names here.",
            color = Color(0xFF98989D),
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
    }
}

@androidx.compose.runtime.Composable
private fun AccountScreen(hasUsageAccess: Boolean, onEnableAccess: () -> Unit, onRefresh: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp)
    ) {
        ScreenHeading("Your MINDFUL space", "Your wellbeing dashboard stays on this device. No account required.")
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF2C2C2E), Ink)))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("PERSONAL MODE", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text("Welcome to MINDFUL.", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("No login, password, or account creation. Open the app and focus on building healthier habits.", color = Color(0xFFB0B0B5), fontSize = 13.sp, lineHeight = 19.sp)
        }
        InfoTile(
            "Screen-time permission",
            if (hasUsageAccess) "Connected" else "Not connected",
            if (hasUsageAccess) "MINDFUL can read supported app usage on this phone." else "Allow usage access to calculate your daily social-app totals."
        )
        Button(
            onClick = if (hasUsageAccess) onRefresh else onEnableAccess,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Leaf)
        ) {
            Text(if (hasUsageAccess) "Refresh screen-time data" else "Connect screen time")
        }
        InfoTile("Your privacy", "Stored on this device", "The current app does not require a MINDFUL cloud account or send account credentials to a server.")
        InfoTile("Your goal", "Personal wellbeing", "Set your daily social-media limit in the Focus tab and review your app usage in Digital Monitor.")
        MemoryGardenCard()
        Text("MINDFUL  ·  YOUR SPACE, YOUR PACE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

@androidx.compose.runtime.Composable
private fun ScreenHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("MINDFUL  /  EXPLORE", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.8.sp)
        Text(title, color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
        Text(subtitle, color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@androidx.compose.runtime.Composable
private fun InfoTile(title: String, value: String, detail: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(Color(0xFF1C1C1E)).padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title.uppercase(Locale.getDefault()), color = Leaf, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(value, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@androidx.compose.runtime.Composable
private fun BottomNavigation(selectedTab: String, onSelect: (String) -> Unit) {
    val tabs = listOf("Today" to "⌂", "Digital Monitor" to "◷", "Focus" to "◎", "You" to "◌")
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF111114)).border(1.dp, Color(0xFF303036)).padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (label, symbol) ->
            val selected = selectedTab == label
            val tabBackground by animateColorAsState(if (selected) Color(0xFF2C2C2E) else Color.Transparent, tween(220), label = "tab_background")
            val tabTint by animateColorAsState(if (selected) Mint else Color(0xFF98989D), tween(220), label = "tab_tint")
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(tabBackground)
                    .clickable { onSelect(label) }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(symbol, color = tabTint, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(label, color = tabTint, fontSize = 9.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

private fun formatDurationCompact(minutes: Long): String {
    val hours = minutes / 60
    val remainingMinutes = minutes % 60
    return if (hours > 0) "${hours}h ${remainingMinutes}m" else "${remainingMinutes}m"
}

private fun formatDurationWords(minutes: Long): String {
    val hours = minutes / 60
    val remainingMinutes = minutes % 60
    return when {
        hours > 0 && remainingMinutes > 0 -> "${hours} hours and ${remainingMinutes} minutes"
        hours > 0 -> "${hours} hours"
        else -> "${remainingMinutes} minutes"
    }
}

private fun formatDuration(minutes: Long): String = String.format(Locale.getDefault(), "%d:%02d", minutes / 60, minutes % 60)

private fun formatGoal(minutes: Int): String {
    val hours = minutes / 60
    val mins = minutes % 60
    return if (mins == 0) "${hours}h" else "${hours}h ${mins}m"
}
