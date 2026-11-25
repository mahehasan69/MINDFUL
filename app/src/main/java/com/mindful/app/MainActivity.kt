package com.mindful.app

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import com.mindful.app.ui.theme.MINDFULTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope
import kotlin.math.cos
import kotlin.math.sin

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
    val apps: List<AppUsage>,
    val week: List<DayUsage>,
    val month: List<DayUsage>,
    val hours: List<HourUsage>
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
    private var weeklyUsage by mutableStateOf<List<DayUsage>>(emptyList())
    private var monthlyUsage by mutableStateOf<List<DayUsage>>(emptyList())
    private var hourlyUsage by mutableStateOf<List<HourUsage>>(emptyList())
    private var goalMinutes by mutableStateOf(180)
    private var overlayAllowed by mutableStateOf(false)
    private var overlayEnabled by mutableStateOf(false)
    private var adultProtectionActive by mutableStateOf(false)
    private var websiteLockCount by mutableStateOf(0)
    private var focusEndTime by mutableStateOf(0L)
    private var focusBlockingReady by mutableStateOf(false)
    private var pendingExportContent: String = ""
    private var usageRefreshJob: Job? = null
    private lateinit var csvExportLauncher: ActivityResultLauncher<String>
    private lateinit var pdfExportLauncher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        csvExportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) {
                try {
                    contentResolver.openOutputStream(uri)?.use { it.write(pendingExportContent.toByteArray(Charsets.UTF_8)) }
                    Toast.makeText(this, "CSV report saved", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "Couldn't save the CSV report", Toast.LENGTH_LONG).show()
                }
            }
        }
        pdfExportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
            if (uri != null) writePdfReport(uri, pendingExportContent)
        }
        refreshUsage()
        refreshOverlayState()
        refreshAdultProtectionState()
        websiteLockCount = WebsiteLockStore.count(this)
        refreshFocusState()
        refreshFocusBlockingState()
        setContent {
            MINDFULTheme {
                Surface(Modifier.fillMaxSize(), color = CanvasColor) {
                    MindfulApp(
                        hasUsageAccess = hasUsageAccess,
                        trackedMinutes = trackedMinutes,
                        appUsage = appUsage,
                        weeklyUsage = weeklyUsage,
                        monthlyUsage = monthlyUsage,
                        hourlyUsage = hourlyUsage,
                        goalMinutes = goalMinutes,
                        onEnableAccess = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                        onRefresh = { refreshUsage() },
                        onGoalChange = { goalMinutes = it },
                        overlayAllowed = overlayAllowed,
                        overlayEnabled = overlayEnabled,
                        adultProtectionActive = adultProtectionActive,
                        websiteLockCount = websiteLockCount,
                        onLockWebsite = { rawDomain -> lockWebsite(rawDomain) },
                        onEnableAdultProtection = { requestAdultProtection() },
                        onEnableOverlay = { enableOverlay() },
                        onDisableOverlay = { disableOverlay() },
                        focusEndTime = focusEndTime,
                        focusBlockingReady = focusBlockingReady,
                        onEnableFocusBlocking = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        onStartFocus = { startFocusSession(it) },
                        onStopFocus = { stopFocusSession() },
                        onExportCsv = { period, content -> launchCsvExport(period, content) },
                        onExportPdf = { period, content -> launchPdfExport(period, content) }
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
        websiteLockCount = WebsiteLockStore.count(this)
        refreshFocusState()
        refreshFocusBlockingState()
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
        val prefs = getSharedPreferences("mindful_protection", MODE_PRIVATE)
        if (VpnService.prepare(this) == null) {
            startAdultProtectionService()
        } else if (!prefs.getBoolean("permission_prompted", false)) {
            prefs.edit().putBoolean("permission_prompted", true).apply()
            requestAdultProtection()
        }
    }

    private fun refreshAdultProtectionState() {
        adultProtectionActive = AdultContentVpnService.active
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

    private fun lockWebsite(rawDomain: String): Boolean {
        val added = WebsiteLockStore.add(this, rawDomain)
        if (!added) return false
        websiteLockCount = WebsiteLockStore.count(this)
        // Save first (encrypted and local), then request Android VPN consent if needed.
        // The VPN service loads the private list before handling DNS queries.
        if (VpnService.prepare(this) != null) requestAdultProtection() else startAdultProtectionService()
        return true
    }

    private fun startAdultProtectionService() {
        val intent = Intent(this, AdultContentVpnService::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        adultProtectionActive = true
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

    private fun launchCsvExport(period: String, content: String) {
        pendingExportContent = content
        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        csvExportLauncher.launch("MINDFUL-${period.lowercase(Locale.US)}-$date.csv")
    }

    private fun launchPdfExport(period: String, content: String) {
        pendingExportContent = content
        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        pdfExportLauncher.launch("MINDFUL-${period.lowercase(Locale.US)}-$date.pdf")
    }

    private fun writePdfReport(uri: Uri, content: String) {
        val document = android.graphics.pdf.PdfDocument()
        try {
            val lines = content.lines().flatMap { line ->
                if (line.length <= 72) listOf(line) else line.chunked(72)
            }
            val bodyPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(38, 48, 45)
                textSize = 11f
                typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            }
            val headingPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(18, 92, 70)
                textSize = 18f
                typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            }
            lines.chunked(40).forEachIndexed { pageIndex, pageLines ->
                val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, pageIndex + 1).create()
                val page = document.startPage(pageInfo)
                page.canvas.drawColor(android.graphics.Color.WHITE)
                page.canvas.drawText("MINDFUL  /  ACTIVITY REPORT", 42f, 48f, headingPaint)
                var y = 82f
                pageLines.forEach { line ->
                    page.canvas.drawText(line.take(95), 42f, y, bodyPaint)
                    y += 18f
                }
                document.finishPage(page)
            }
            contentResolver.openOutputStream(uri)?.use { document.writeTo(it) }
                ?: throw IllegalStateException("Unable to open destination")
            Toast.makeText(this, "PDF report saved", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Couldn't save the PDF report", Toast.LENGTH_LONG).show()
        } finally {
            document.close()
        }
    }

    private fun launchablePackageNames(): Set<String> = packageManager.getInstalledApplications(0)
        .asSequence()
        .filter { it.packageName != packageName && packageManager.getLaunchIntentForPackage(it.packageName) != null }
        .map { it.packageName }
        .toSet()

    private fun collectDailyTotals(manager: UsageStatsManager, start: Long, end: Long): Map<String, Long> {
        val trackedPackages = launchablePackageNames()
        val formatter = SimpleDateFormat("yyyyMMdd", Locale.US)
        val totals = linkedMapOf<String, Long>()
        val cursor = Calendar.getInstance().apply {
            timeInMillis = start
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        while (cursor.timeInMillis < end) {
            totals[formatter.format(Date(cursor.timeInMillis))] = 0L
            cursor.add(Calendar.DAY_OF_YEAR, 1)
        }
        // INTERVAL_DAILY gives Android's per-app daily buckets and retains
        // more history than the short-lived raw UsageEvents stream.
        val dailyStats = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
        dailyStats.forEach { stat ->
            val firstUse = stat.firstTimeStamp
            if (stat.packageName in trackedPackages && firstUse > 0L) {
                val key = formatter.format(Date(firstUse))
                if (totals.containsKey(key)) {
                    totals[key] = (totals[key] ?: 0L) + stat.totalTimeInForeground
                }
            }
        }
        return totals
    }

    private fun collectHourlyTotals(manager: UsageStatsManager, start: Long, end: Long): List<HourUsage> {
        val totals = LongArray(24)
        val trackedPackages = launchablePackageNames()
        val activeSince = mutableMapOf<String, Long>()
        fun addInterval(from: Long, to: Long) {
            var cursor = from.coerceAtLeast(start)
            val finish = to.coerceAtMost(end)
            while (cursor < finish) {
                val hour = Calendar.getInstance().apply { timeInMillis = cursor }
                val nextHour = (hour.clone() as Calendar).apply {
                    add(Calendar.HOUR_OF_DAY, 1)
                    set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val sliceEnd = minOf(finish, nextHour)
                totals[hour.get(Calendar.HOUR_OF_DAY)] += sliceEnd - cursor
                cursor = sliceEnd
            }
        }
        val events = manager.queryEvents(start, end)
        val event = android.app.usage.UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg !in trackedPackages) continue
            val foreground = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
            val background = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED ||
                event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND
            if (foreground && !activeSince.containsKey(pkg)) {
                activeSince[pkg] = event.timeStamp
            } else if (background) {
                val from = activeSince.remove(pkg)
                if (from != null) addInterval(from, event.timeStamp)
            }
        }
        activeSince.values.forEach { addInterval(it, end) }
        return totals.mapIndexed { hour, millis ->
            HourUsage(String.format(Locale.getDefault(), "%02d", hour), millis / 60_000L)
        }
    }

    private fun collectOpenCounts(manager: UsageStatsManager, start: Long, end: Long): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        val trackedPackages = launchablePackageNames()
        val active = mutableSetOf<String>()
        val events = manager.queryEvents(start, end)
        val event = android.app.usage.UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg !in trackedPackages) continue
            val foreground = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND
            val background = event.eventType == android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED ||
                event.eventType == android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND
            if (foreground && active.add(pkg)) counts[pkg] = (counts[pkg] ?: 0) + 1
            else if (background) active.remove(pkg)
        }
        return counts
    }

    private fun refreshUsage() {
        usageRefreshJob?.cancel()
        usageRefreshJob = lifecycleScope.launch {
            val snapshot = try {
                withContext(Dispatchers.IO) { loadUsageSnapshot() }
            } catch (_: SecurityException) {
                UsageSnapshot(false, 0L, emptyList(), emptyList(), emptyList(), emptyList())
            }
            if (!isFinishing && !isDestroyed) {
                hasUsageAccess = snapshot.hasAccess
                trackedMinutes = snapshot.trackedMinutes
                GuardianAlerts.evaluate(this@MainActivity, snapshot.trackedMinutes, goalMinutes)
                appUsage = snapshot.apps
                weeklyUsage = snapshot.week
                monthlyUsage = snapshot.month
                hourlyUsage = snapshot.hours
            }
        }
    }

    // UsageStats and UsageEvents queries can be expensive on some phones.
    // Collect them off the main thread so navigation and animations stay responsive.
    private fun loadUsageSnapshot(): UsageSnapshot {
        if (!checkUsageAccess()) {
            return UsageSnapshot(false, 0L, emptyList(), emptyList(), emptyList(), emptyList())
        }
        val now = System.currentTimeMillis()
        val todayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val manager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val todayStats = manager.queryAndAggregateUsageStats(todayStart, now)
        val openCounts = collectOpenCounts(manager, todayStart, now)
        val launchableApps = packageManager.getInstalledApplications(0)
            .filter { it.packageName != packageName && packageManager.getLaunchIntentForPackage(it.packageName) != null }
        val apps = launchableApps.mapNotNull { app ->
            val minutes = (todayStats[app.packageName]?.totalTimeInForeground ?: 0L) / 60_000L
            if (minutes > 0L) {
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
                AppUsage(app.packageName, label, minutes, openCounts[app.packageName] ?: 0, category)
            } else null
        }.sortedByDescending { it.minutes }
        val total = apps.sumOf { it.minutes }

        val monthStart = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val monthDays = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
        val monthTotals = collectDailyTotals(manager, monthStart, now)
        val month = (1..monthDays).map { day ->
            val date = Calendar.getInstance().apply {
                timeInMillis = monthStart
                add(Calendar.DAY_OF_YEAR, day - 1)
            }
            val key = SimpleDateFormat("yyyyMMdd", Locale.US).format(date.time)
            DayUsage(day.toString(), (monthTotals[key] ?: 0L) / 60_000L)
        }

        val weekStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -6)
        }.timeInMillis
        val weekTotals = collectDailyTotals(manager, weekStart, now)
        val weekFormatter = SimpleDateFormat("yyyyMMdd", Locale.US)
        val dayLabels = SimpleDateFormat("EEE", Locale.getDefault())
        val week = (0..6).map { offset ->
            val date = Calendar.getInstance().apply {
                timeInMillis = weekStart
                add(Calendar.DAY_OF_YEAR, offset)
            }
            val key = weekFormatter.format(date.time)
            DayUsage(dayLabels.format(date.time), (weekTotals[key] ?: 0L) / 60_000L)
        }
        val hours = collectHourlyTotals(manager, todayStart, now)
        return UsageSnapshot(true, total, apps, week, month, hours)
    }

    companion object { private const val REQUEST_ADULT_VPN = 701 }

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
    websiteLockCount: Int,
    onLockWebsite: (String) -> Boolean,
    onEnableAdultProtection: () -> Unit,
    onEnableOverlay: () -> Unit,
    onDisableOverlay: () -> Unit,
    focusEndTime: Long,
    focusBlockingReady: Boolean,
    onEnableFocusBlocking: () -> Unit,
    onStartFocus: (Int) -> Unit,
    onStopFocus: () -> Unit,
    onExportCsv: (String, String) -> Unit,
    onExportPdf: (String, String) -> Unit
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
                    "Today" -> HomeScreen(hasUsageAccess, trackedMinutes, goalMinutes, onEnableAccess, onRefresh, onGoalChange, overlayAllowed, overlayEnabled, adultProtectionActive, onEnableAdultProtection, onEnableOverlay, onDisableOverlay)
                    "Digital Monitor" -> InsightsScreen(hasUsageAccess, trackedMinutes, appUsage, weeklyUsage, monthlyUsage, hourlyUsage, goalMinutes, onEnableAccess, onRefresh, onExportCsv, onExportPdf)
                    "Digital Twin" -> DigitalTwinScreen(hasUsageAccess, trackedMinutes, appUsage, weeklyUsage, hourlyUsage, goalMinutes)
                    "Focus" -> FocusScreen(goalMinutes, onGoalChange, focusEndTime, focusBlockingReady, onEnableFocusBlocking, onStartFocus, onStopFocus)
                    "Website Lock" -> WebsiteLockScreen(websiteLockCount, adultProtectionActive, onLockWebsite)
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
    onEnableOverlay: () -> Unit,
    onDisableOverlay: () -> Unit
) {
    val progress = (trackedMinutes.toFloat() / goalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)
    val date = SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(Date())
    val remaining = (goalMinutes - trackedMinutes).coerceAtLeast(0)
    val dark = Color(0xFF000000)
    val panel = Color(0xFF1C1C1E)
    val soft = Color(0xFF98989D)
    val motion = rememberInfiniteTransition(label = "mindful_home_motion")
    val gemFloat by motion.animateFloat(-7f, 7f, infiniteRepeatable(tween(2600), repeatMode = RepeatMode.Reverse), label = "gem_float")
    val gemTilt by motion.animateFloat(-3f, 3f, infiniteRepeatable(tween(3400), repeatMode = RepeatMode.Reverse), label = "gem_tilt")
    val gemTurn by motion.animateFloat(0f, 360f, infiniteRepeatable(tween(18000, easing = androidx.compose.animation.core.LinearEasing)), label = "gem_turn")
    val orbitAngle by motion.animateFloat(0f, 360f, infiniteRepeatable(tween(14000, easing = androidx.compose.animation.core.LinearEasing)), label = "orbit_angle")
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
            Canvas(Modifier.fillMaxWidth().height(174.dp).graphicsLayer { translationY = gemFloat; rotationZ = gemTilt; rotationY = gemTurn }) {
                val cx = size.width / 2f
                val cy = size.height * 0.51f
                drawCircle(Brush.radialGradient(listOf(Color(0x6648D6A0), Color.Transparent), center = androidx.compose.ui.geometry.Offset(cx, cy), radius = 118f * glowPulse), radius = 118f * glowPulse, center = androidx.compose.ui.geometry.Offset(cx, cy))
                val orbitRadians = Math.toRadians(orbitAngle.toDouble())
                val orbitX = cx + cos(orbitRadians).toFloat() * 88f
                val orbitY = cy + sin(orbitRadians).toFloat() * 48f
                drawCircle(Color(0x8830D158), radius = 3.5f, center = androidx.compose.ui.geometry.Offset(orbitX, orbitY))
                drawCircle(Color(0x6648D6A0), radius = 7f, center = androidx.compose.ui.geometry.Offset(orbitX, orbitY))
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
            Text(if (hasUsageAccess) formatDuration(trackedMinutes) else "— : —", color = Color.White, fontSize = 39.sp, fontWeight = FontWeight.Light, letterSpacing = 1.sp)
            Text("SOCIAL SCREEN TIME TODAY", color = Color(0xFF98989D), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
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
            Text(if (adultProtectionActive) "VPN permission granted · filtering service running" else "Not active · one-time Android VPN approval required", color = Color(0xFF9BB9AA), fontSize = 11.sp)
            Button(onClick = onEnableAdultProtection, enabled = !adultProtectionActive, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF061712), disabledContainerColor = Color(0xFF38383A), disabledContentColor = Color.White)) {
                Text(if (adultProtectionActive) "Protection is active" else "Enable adult protection", fontWeight = FontWeight.Bold)
            }
            Text("DNS filtering covers known domains; it cannot guarantee removal of explicit posts inside every social-media feed.", color = Color(0xFF9BB9AA), fontSize = 10.sp, lineHeight = 15.sp)
        }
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
    weeklyUsage: List<DayUsage>,
    monthlyUsage: List<DayUsage>,
    hourlyUsage: List<HourUsage>,
    goalMinutes: Int,
    onEnableAccess: () -> Unit,
    onRefresh: () -> Unit,
    onExportCsv: (String, String) -> Unit,
    onExportPdf: (String, String) -> Unit
) {
    var reportPeriod by remember { mutableStateOf("Week") }
    val soft = Color(0xFF9BA6A2)
    val panel = Color(0xFF171F1D)
    val accent = Color(0xFF65DDB5)
    val reportData = when (reportPeriod) {
        "Day" -> hourlyUsage.map { DayUsage(it.label, it.minutes) }
        "Month" -> monthlyUsage
        else -> weeklyUsage
    }
    val reportTotal = when (reportPeriod) {
        "Day" -> trackedMinutes
        "Month" -> monthlyUsage.sumOf { it.minutes }
        else -> weeklyUsage.sumOf { it.minutes }
    }
    val periodLabel = when (reportPeriod) {
        "Day" -> "TODAY"
        "Month" -> "THIS MONTH"
        else -> "LAST 7 DAYS"
    }
    val average = when (reportPeriod) {
        "Day" -> reportTotal
        "Month" -> reportTotal / monthlyUsage.size.coerceAtLeast(1)
        else -> reportTotal / 7
    }
    val chartPeak = (reportData.maxOfOrNull { it.minutes } ?: 0L).coerceAtLeast(1L)
    val categoryTotals = appUsage.groupBy { it.category }
        .mapValues { (_, apps) -> apps.sumOf { it.minutes } }
        .toList().sortedByDescending { it.second }
    val categoryTotal = categoryTotals.sumOf { it.second }.coerceAtLeast(1L)

    val csvReport = remember(reportPeriod, trackedMinutes, appUsage, weeklyUsage, monthlyUsage, hourlyUsage) {
        buildString {
            appendLine("MINDFUL Activity Report")
            appendLine("Period,${reportPeriod}")
            appendLine("Generated,${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())}")
            appendLine("Total screen time,${formatDuration(reportTotal)}")
            appendLine()
            if (reportPeriod == "Day") {
                appendLine("Hour,Screen time")
                hourlyUsage.forEach { appendLine("${it.label}:00,${formatDuration(it.minutes)}") }
                appendLine()
                appendLine("App,Category,Screen time,Opens")
                appUsage.forEach { app ->
                    val safe = app.label.replace("\"", "\"\"")
                    appendLine("\"$safe\",${app.category},${formatDuration(app.minutes)},${app.opens}")
                }
            } else {
                appendLine("Day,Screen time (hours:minutes)")
                reportData.forEach { appendLine("${it.label},${formatDuration(it.minutes)}") }
                appendLine()
                appendLine("Note,Historical app-by-app breakdown is not provided by this report; Android supplies the daily totals shown above.")
            }
        }
    }
    val pdfReport = remember(reportPeriod, reportTotal, reportData, appUsage, average) {
        buildString {
            appendLine("MINDFUL ACTIVITY REPORT")
            appendLine("Period: ${if (reportPeriod == "Day") "Today" else if (reportPeriod == "Week") "Last 7 days" else "This month"}")
            appendLine("Generated: ${SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date())}")
            appendLine()
            appendLine("TOTAL SCREEN TIME")
            appendLine(formatDuration(reportTotal))
            appendLine("Average per day: ${formatDuration(average)}")
            appendLine()
            appendLine(if (reportPeriod == "Day") "HOURLY ACTIVITY" else "DAILY ACTIVITY")
            reportData.forEach { appendLine("${it.label.padEnd(8)} ${formatDuration(it.minutes)}") }
            if (reportPeriod == "Day") {
                appendLine()
                appendLine("MOST USED APPS TODAY")
                appUsage.take(15).forEach { app ->
                    appendLine("${app.label}: ${formatDuration(app.minutes)} · ${app.category} · ${app.opens} opens")
                }
            }
            appendLine()
            appendLine("ABOUT THIS DATA")
            appendLine("Screen time is the time Android records an app in the foreground.")
            appendLine("Opens count foreground launches, not notifications or background activity.")
            appendLine("Data is calculated locally. Android may limit older event history.")
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("MINDFUL  /  INSIGHTS", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                Text("Your activity", color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                Text("Understand where your attention goes.", color = soft, fontSize = 12.sp)
            }
            androidx.compose.material3.TextButton(onClick = onRefresh, enabled = hasUsageAccess) {
                Text("Refresh", color = accent)
            }
        }

        if (!hasUsageAccess) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(panel).border(1.dp, Color(0xFF33453F), RoundedCornerShape(24.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("YOUR ACTIVITY IS WAITING", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("Connect screen-time access", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Android needs your permission to show app usage. Your activity stays on this phone.", color = soft, fontSize = 12.sp, lineHeight = 18.sp)
                Button(onClick = onEnableAccess, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF062018))) {
                    Text("Connect usage access", fontWeight = FontWeight.Bold)
                }
            }
        } else {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(27.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF1C3B32), Color(0xFF17201E), Color(0xFF15191A))))
                    .border(1.dp, Color(0xFF365C4E), RoundedCornerShape(27.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text("SCREEN TIME · $periodLabel", color=Color(0xFFB6E9D5), fontSize=9.sp, fontWeight=FontWeight.Bold, letterSpacing=1.4.sp)
                Text(formatDuration(reportTotal), color=Color.White, fontSize=39.sp, fontWeight=FontWeight.Light, letterSpacing=(-1).sp)
                Text(
                    when(reportPeriod) {
                        "Day" -> "Total time across the apps you used today."
                        "Month" -> "Combined app time recorded so far this month."
                        else -> "Combined app time across the last seven days."
                    },
                    color=Color(0xFFB5C7C0), fontSize=12.sp, lineHeight=17.sp
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x4465DDB5)))
                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                    Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Text("DAILY AVERAGE", color=soft, fontSize=8.sp, fontWeight=FontWeight.Bold, letterSpacing=1.sp)
                        Text(formatDuration(average), color=Color.White, fontSize=16.sp, fontWeight=FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment=Alignment.End, verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Text("DAILY INTENTION", color=soft, fontSize=8.sp, fontWeight=FontWeight.Bold, letterSpacing=1.sp)
                        Text(formatGoal(goalMinutes), color=accent, fontSize=16.sp, fontWeight=FontWeight.SemiBold)
                    }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(panel)
                .border(1.dp, Color(0xFF2B3935), RoundedCornerShape(22.dp)).padding(7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("Day", "Week", "Month").forEach { period ->
                    val selected = reportPeriod == period
                    val chipColor by animateColorAsState(if (selected) Color(0xFFB5F2D2) else Color.Transparent, tween(220), label="period_chip")
                    val textColor by animateColorAsState(if (selected) Color(0xFF092319) else soft, tween(220), label="period_text")
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(15.dp)).background(chipColor)
                            .clickable { reportPeriod = period }.padding(vertical=12.dp),
                        contentAlignment=Alignment.Center
                    ) { Text(period, color=textColor, fontSize=12.sp, fontWeight=FontWeight.SemiBold) }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(panel)
                .border(1.dp, Color(0xFF2B3935), RoundedCornerShape(24.dp)).padding(18.dp)
                .animateContentSize(),
            verticalArrangement=Arrangement.spacedBy(13.dp)
        ) {
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(if (reportPeriod == "Day") "WHEN YOU USED YOUR PHONE" else "YOUR SCREEN-TIME TREND", color=accent, fontSize=9.sp, fontWeight=FontWeight.Bold, letterSpacing=1.1.sp)
                Text(if (reportPeriod == "Day") "Activity by hour" else if (reportPeriod == "Week") "Last seven days" else "Days this month", color=Color.White, fontSize=17.sp, fontWeight=FontWeight.Bold)
                Text(if (reportPeriod == "Day") "Each bar represents app time during that hour." else "Each bar represents the total app time for one day.", color=soft, fontSize=10.sp)
            }
            Row(Modifier.fillMaxWidth().height(142.dp), horizontalArrangement=Arrangement.spacedBy(if (reportPeriod == "Month") 2.dp else 5.dp), verticalAlignment=Alignment.Bottom) {
                reportData.forEachIndexed { index, point ->
                    val barHeight = (94f * point.minutes.toFloat() / chartPeak).coerceAtLeast(if (point.minutes > 0L) 4f else 2f)
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.Bottom) {
                        Box(Modifier.fillMaxWidth(if (reportPeriod == "Month") 0.76f else 0.66f).height(barHeight.dp)
                            .clip(RoundedCornerShape(topStart=5.dp, topEnd=5.dp))
                            .background(if (point.minutes > 0L) Brush.verticalGradient(listOf(Color(0xFF8AF0C7), Color(0xFF35A98A))) else Brush.verticalGradient(listOf(Color(0xFF303B37), Color(0xFF303B37)))))
                        Spacer(Modifier.height(7.dp))
                        val showLabel = when(reportPeriod) {
                            "Day" -> index % 6 == 0
                            "Month" -> index % 5 == 0 || index == reportData.lastIndex
                            else -> true
                        }
                        Text(if (showLabel) point.label else "", color=soft, fontSize=8.sp, maxLines=1)
                    }
                }
            }
            Text("Times are rounded to whole minutes. Android may not retain every older event.", color=soft, fontSize=9.sp, lineHeight=14.sp)
        }

        if (reportPeriod == "Day" && hasUsageAccess) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(panel)
                    .border(1.dp, Color(0xFF2B3935), RoundedCornerShape(23.dp)).padding(17.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text("APP ACTIVITY", color=accent, fontSize=9.sp, fontWeight=FontWeight.Bold, letterSpacing=1.2.sp)
                    Text("Most used today", color=Color.White, fontSize=17.sp, fontWeight=FontWeight.Bold)
                    Text("Time shows how long each app was open in the foreground.", color=soft, fontSize=10.sp)
                }
                if (appUsage.isEmpty()) {
                    Text("No app activity recorded today yet.", color=soft, fontSize=12.sp)
                } else {
                    appUsage.take(10).forEachIndexed { index, app ->
                        Row(Modifier.fillMaxWidth().padding(vertical=5.dp), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(11.dp)) {
                            Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(appAccent(app.packageName).copy(alpha=0.15f)), contentAlignment=Alignment.Center) {
                                AndroidView(
                                    factory = { context -> ImageView(context).apply {
                                        scaleType = ImageView.ScaleType.FIT_CENTER
                                        try { setImageDrawable(context.packageManager.getApplicationIcon(app.packageName)) }
                                        catch (_: Exception) { setImageResource(android.R.drawable.sym_def_app_icon) }
                                    } },
                                    update = { view ->
                                        try { view.setImageDrawable(view.context.packageManager.getApplicationIcon(app.packageName)) }
                                        catch (_: Exception) { view.setImageResource(android.R.drawable.sym_def_app_icon) }
                                    },
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                Text(app.label, color=Color.White, fontSize=13.sp, fontWeight=FontWeight.SemiBold, maxLines=1)
                                Text(app.category, color=soft, fontSize=10.sp)
                                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0xFF303B37))) {
                                    val fraction = app.minutes.toFloat() / appUsage.first().minutes.coerceAtLeast(1L)
                                    Box(Modifier.fillMaxWidth(fraction.coerceIn(0f,1f)).height(4.dp).clip(CircleShape).background(appAccent(app.packageName)))
                                }
                                Text(if (app.opens == 1) "Opened once" else if (app.opens > 1) "Opened ${app.opens} times" else "Open count unavailable", color=soft, fontSize=9.sp)
                            }
                            Text(formatDuration(app.minutes), color=Color.White, fontSize=13.sp, fontWeight=FontWeight.Bold)
                        }
                        if (index != appUsage.take(10).lastIndex) Box(Modifier.fillMaxWidth().padding(start=53.dp).height(1.dp).background(Color(0xFF2A3531)))
                    }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(panel)
                .border(1.dp, Color(0xFF2B3935), RoundedCornerShape(23.dp)).padding(17.dp),
            verticalArrangement=Arrangement.spacedBy(11.dp)
        ) {
            Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Text("APP CATEGORIES · TODAY", color=accent, fontSize=9.sp, fontWeight=FontWeight.Bold, letterSpacing=1.1.sp)
                Text("Where your time goes", color=Color.White, fontSize=17.sp, fontWeight=FontWeight.Bold)
                Text("Apps are grouped by their Android category or name.", color=soft, fontSize=10.sp)
            }
            if (categoryTotals.isEmpty()) {
                Text("Category insights will appear after apps record activity.", color=soft, fontSize=11.sp)
            } else {
                categoryTotals.forEach { (name, minutes) ->
                    val color = when(name) {
                        "Social" -> Color(0xFFE779A6)
                        "Games" -> Color(0xFFFFB45E)
                        "Education" -> Color(0xFF65DDB5)
                        "Entertainment" -> Color(0xFF72AFFF)
                        "Productivity" -> Color(0xFFC59BFF)
                        else -> Color(0xFF9CA7A2)
                    }
                    val fraction = minutes.toFloat() / categoryTotal
                    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween, verticalAlignment=Alignment.CenterVertically) {
                        Text(name, color=Color.White, fontSize=12.sp, fontWeight=FontWeight.Medium)
                        Text("${formatDuration(minutes)}  ·  ${(fraction*100).toInt()}%", color=color, fontSize=11.sp, fontWeight=FontWeight.SemiBold)
                    }
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0xFF303B37))) {
                        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f,1f)).height(6.dp).clip(CircleShape).background(color))
                    }
                }
            }
        }

        PersonalInsights(
            trackedMinutes = trackedMinutes,
            appUsage = appUsage.map { PersonalAppUsage(it.label, it.minutes, it.opens, it.category) },
            weeklyUsage = weeklyUsage.map { PersonalDay(it.label, it.minutes) },
            monthlyUsage = monthlyUsage.map { PersonalDay(it.label, it.minutes) },
            hourlyUsage = hourlyUsage.map { PersonalHour(it.label, it.minutes) },
            goalMinutes = goalMinutes
        )

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF192B25))
                .border(1.dp, Color(0xFF345C4C), RoundedCornerShape(23.dp)).padding(17.dp),
            verticalArrangement=Arrangement.spacedBy(9.dp)
        ) {
            Text("HOW TO READ THIS", color=accent, fontSize=9.sp, fontWeight=FontWeight.Bold, letterSpacing=1.2.sp)
            Text("Your activity, explained", color=Color.White, fontSize=17.sp, fontWeight=FontWeight.Bold)
            Text("Screen time", color=Color(0xFFB5F2D2), fontSize=12.sp, fontWeight=FontWeight.SemiBold)
            Text("How long Android records an app as visible and in the foreground. Background downloads and notifications are not counted.", color=soft, fontSize=10.sp, lineHeight=15.sp)
            Text("Opens", color=Color(0xFFB5F2D2), fontSize=12.sp, fontWeight=FontWeight.SemiBold)
            Text("How many times an app came to the foreground. It does not count every tap inside an app.", color=soft, fontSize=10.sp, lineHeight=15.sp)
            Text("Categories", color=Color(0xFFB5F2D2), fontSize=12.sp, fontWeight=FontWeight.SemiBold)
            Text("Groups such as Social, Games and Education are estimates based on Android app labels and categories.", color=soft, fontSize=10.sp, lineHeight=15.sp)
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(panel)
                .border(1.dp, Color(0xFF2B3935), RoundedCornerShape(23.dp)).padding(17.dp),
            verticalArrangement=Arrangement.spacedBy(11.dp)
        ) {
            Text("TAKE YOUR DATA WITH YOU", color=accent, fontSize=9.sp, fontWeight=FontWeight.Bold, letterSpacing=1.2.sp)
            Text("Export activity report", color=Color.White, fontSize=18.sp, fontWeight=FontWeight.Bold)
            Text("Save the selected ${reportPeriod.lowercase(Locale.getDefault())} report as a file. CSV works with spreadsheets; PDF is easy to read and share.", color=soft, fontSize=11.sp, lineHeight=16.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                Button(
                    onClick = { onExportCsv(reportPeriod, csvReport) },
                    enabled = hasUsageAccess,
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor=accent, contentColor=Color(0xFF062018)),
                    shape=RoundedCornerShape(14.dp)
                ) { Text("Export CSV", fontSize=12.sp, fontWeight=FontWeight.Bold) }
                androidx.compose.material3.OutlinedButton(
                    onClick = { onExportPdf(reportPeriod, pdfReport) },
                    enabled = hasUsageAccess,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape=RoundedCornerShape(14.dp)
                ) { Text("Export PDF", color=Color.White, fontSize=12.sp, fontWeight=FontWeight.Bold) }
            }
            Text("Only the report you choose is written to the location you select. MINDFUL does not upload it.", color=soft, fontSize=9.sp, lineHeight=14.sp)
        }
        Text("Activity records are supplied by Android and may be limited by device settings or retention.", color=soft, fontSize=9.sp, lineHeight=14.sp)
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
    onStopFocus: () -> Unit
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
            Text("Your social-app screen-time goal. Focus sessions are separate from this daily limit.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Text("A small promise to yourself", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("Put your phone aside when you can. Your session timer continues if you leave MINDFUL or lock your screen.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@androidx.compose.runtime.Composable
private fun WebsiteLockScreen(
    lockedCount: Int,
    vpnActive: Boolean,
    onLockWebsite: (String) -> Boolean
) {
    var domainInput by remember { mutableStateOf("") }
    var showConfirmation by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        ScreenHeading("Website Lock", "Make a distracting website inaccessible and keep its address private.")
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF173B30), Color(0xFF1C1C1E))))
                .border(1.dp, Color(0xFF315C4D), RoundedCornerShape(25.dp)).padding(19.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("PRIVATE COMMITMENT", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text("$lockedCount", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            Text("WEBSITES LOCKED", color = Color(0xFFB7C9C1), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Locked addresses are encrypted on this device and are never shown in this screen.", color = Color(0xFFD4E5DD), fontSize = 12.sp, lineHeight = 18.sp)
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF1C1C1E))
                .border(1.dp, Color(0xFF38383A), RoundedCornerShape(23.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("ADD A WEBSITE", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            androidx.compose.material3.OutlinedTextField(
                value = domainInput,
                onValueChange = { domainInput = it; errorMessage = null },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Paste website address") },
                placeholder = { Text("example.com") }
            )
            Button(
                onClick = { showConfirmation = true },
                enabled = domainInput.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(51.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF061712))
            ) { Text("LOCK FOREVER", fontWeight = FontWeight.Bold) }
            if (errorMessage != null) Text(errorMessage!!, color = Color(0xFFFF9F0A), fontSize = 11.sp)
        }
        InfoTile(
            "Device filtering",
            if (vpnActive) "Protection active" else "VPN permission required",
            if (vpnActive) "MINDFUL is filtering DNS requests. Some apps or encrypted-DNS configurations may bypass DNS filtering." else "Android will ask you to approve MINDFUL's local VPN so it can filter website lookups."
        )
        Text("Your private list stays encrypted on this phone. MINDFUL does not upload website addresses or browsing history.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
    }
    if (showConfirmation) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showConfirmation = false },
            title = { Text("Lock this website forever?") },
            text = { Text("After locking, its address disappears from MINDFUL. There is no in-app unlock option. Android's VPN protection must remain enabled for filtering to work.") },
            confirmButton = {
                Button(onClick = {
                    val accepted = onLockWebsite(domainInput)
                    domainInput = ""
                    errorMessage = if (accepted) null else "That address is invalid or has already been locked."
                    showConfirmation = false
                }) { Text("Lock forever") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showConfirmation = false }) { Text("Cancel") }
            }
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
    val tabs = listOf("Today" to "⌂", "Insights" to "◷", "Twin" to "✧", "Focus" to "◎", "Lock" to "⊘", "You" to "◌")
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF111114)).border(1.dp, Color(0xFF303036)).padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (label, symbol) ->
            val tabKey = when (label) {
                "Insights" -> "Digital Monitor"
                "Twin" -> "Digital Twin"
                "Lock" -> "Website Lock"
                else -> label
            }
            val selected = selectedTab == tabKey
            val tabBackground by animateColorAsState(if (selected) Color(0xFF2C2C2E) else Color.Transparent, tween(220), label = "tab_background")
            val tabTint by animateColorAsState(if (selected) Mint else Color(0xFF98989D), tween(220), label = "tab_tint")
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(tabBackground)
                    .clickable { onSelect(tabKey) }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(symbol, color = tabTint, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(label, color = tabTint, fontSize = 9.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}


@androidx.compose.runtime.Composable
private fun DigitalTwinScreen(
    hasUsageAccess: Boolean,
    trackedMinutes: Long,
    appUsage: List<AppUsage>,
    weeklyUsage: List<DayUsage>,
    hourlyUsage: List<HourUsage>,
    goalMinutes: Int
) {
    val accent = Color(0xFF72E2BE)
    val soft = Color(0xFF9BA6A2)
    val panel = Color(0xFF171F1D)
    val categoryTotals = appUsage.groupBy { it.category }.mapValues { (_, apps) -> apps.sumOf { it.minutes } }.toList().sortedByDescending { it.second }
    val categoryTotal = categoryTotals.sumOf { it.second }.coerceAtLeast(1L)
    val topCategory = categoryTotals.firstOrNull()?.first ?: "Other"
    val topApp = appUsage.firstOrNull()
    val averageDay = if (weeklyUsage.isNotEmpty()) weeklyUsage.sumOf { it.minutes } / weeklyUsage.size else 0L
    val strongestDay = weeklyUsage.maxByOrNull { it.minutes }
    val peakHour = hourlyUsage.maxByOrNull { it.minutes }
    val peakHourNumber = peakHour?.label?.toIntOrNull()
    val rhythm = when {
        peakHourNumber == null -> "Not enough hourly data"
        peakHourNumber < 12 -> "Morning rhythm"
        peakHourNumber < 17 -> "Afternoon rhythm"
        else -> "Evening rhythm"
    }
    val profile = when (topCategory) {
        "Social" -> "The Connector"
        "Education" -> "The Curious Mind"
        "Productivity" -> "The Builder"
        "Entertainment" -> "The Story Seeker"
        "Games" -> "The Challenger"
        else -> "The Explorer"
    }
    val profileDetail = when (topCategory) {
        "Social" -> "Your recorded app time leans toward conversations, communities and keeping up with people."
        "Education" -> "Learning apps take the largest share of your recorded app time today."
        "Productivity" -> "Your app activity is led by tools for making, planning or getting things done."
        "Entertainment" -> "Video, audio and entertainment apps currently take the largest share."
        "Games" -> "Games account for the largest share of your recorded app time today."
        else -> "Your activity is spread across different kinds of apps. Your pattern is still taking shape."
    }
    val motion = rememberInfiniteTransition(label = "digital_twin_orbit")
    val orbit by motion.animateFloat(0f, 360f, infiniteRepeatable(tween(22000, easing = androidx.compose.animation.core.LinearEasing)), label = "twin_orbit")
    val breathe by motion.animateFloat(0.92f, 1.08f, infiniteRepeatable(tween(2400), repeatMode = RepeatMode.Reverse), label = "twin_breathe")
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("MINDFUL  /  DIGITAL TWIN", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                Text("Your digital self", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                Text("A living portrait of your phone habits.", color = soft, fontSize = 12.sp)
            }
            Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF172B25)).border(1.dp, Color(0xFF365C4E), CircleShape), contentAlignment = Alignment.Center) {
                Text("✧", color = accent, fontSize = 23.sp)
            }
        }
        if (!hasUsageAccess) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp)).background(panel).border(1.dp, Color(0xFF2B3935), RoundedCornerShape(25.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("YOUR TWIN IS WAITING", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
                Text("Connect your activity", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("Allow Android usage access and MINDFUL will create a private snapshot from the activity available on this phone.", color = soft, fontSize = 12.sp, lineHeight = 18.sp)
            }
        } else {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(Color(0xFF183C32), Color(0xFF17211F), Color(0xFF14191B))))
                    .border(1.dp, Color(0xFF386552), RoundedCornerShape(28.dp)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("YOUR CURRENT DIGITAL SIGNATURE", color = Color(0xFFB8EBD7), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Canvas(Modifier.fillMaxWidth().height(178.dp)) {
                    val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
                    val radius = 61f * breathe
                    drawCircle(brush = Brush.radialGradient(listOf(Color(0xAA65DDB5), Color(0x443E9D87), Color.Transparent), center, radius * 1.8f), radius = radius * 1.8f, center = center)
                    drawCircle(Color(0x5578E8C1), radius = radius * 1.18f, center = center, style = Stroke(width = 1.4f))
                    drawCircle(Color(0x6678E8C1), radius = radius * 0.86f, center = center, style = Stroke(width = 1f))
                    drawArc(color = Color(0xFF9AF3D4), startAngle = orbit, sweepAngle = 112f, useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(center.x - radius * 1.32f, center.y - radius * 1.32f),
                        size = androidx.compose.ui.geometry.Size(radius * 2.64f, radius * 2.64f), style = Stroke(width = 3f, cap = StrokeCap.Round))
                    drawCircle(Brush.linearGradient(listOf(Color(0xFFB8FFE4), Color(0xFF37B995), Color(0xFF438DCE))), radius = radius * 0.56f, center = center)
                    val angle = Math.toRadians(orbit.toDouble())
                    val dot = androidx.compose.ui.geometry.Offset(center.x + cos(angle).toFloat() * radius * 1.32f, center.y + sin(angle).toFloat() * radius * 1.32f)
                    drawCircle(Color(0xFFB8FFE4), radius = 5f, center = dot)
                    drawCircle(Color(0x5578E8C1), radius = 11f, center = dot)
                }
                Text(profile.uppercase(Locale.getDefault()), color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                Text(profileDetail, color = Color(0xFFB5C7C0), fontSize = 11.sp, lineHeight = 17.sp)
                Text("BASED ON YOUR RECORDED APP CATEGORIES · NOT A PERSONALITY TEST", color = Color(0xFF8FA69C), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(panel).border(1.dp, Color(0xFF2B3935), RoundedCornerShape(20.dp)).padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("TODAY'S ACTIVITY", color = soft, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(formatDuration(trackedMinutes), color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                    Text("Across tracked apps", color = soft, fontSize = 10.sp)
                }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(panel).border(1.dp, Color(0xFF2B3935), RoundedCornerShape(20.dp)).padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("DAILY INTENTION", color = soft, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(formatGoal(goalMinutes), color = accent, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (trackedMinutes <= goalMinutes) "Within your goal" else "Above your goal", color = soft, fontSize = 10.sp)
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(panel).border(1.dp, Color(0xFF2B3935), RoundedCornerShape(23.dp)).padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("ATTENTION FINGERPRINT", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text("What shapes your day", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (categoryTotals.isEmpty()) {
                    Text("Your category pattern will appear after Android records app activity.", color = soft, fontSize = 11.sp)
                } else {
                    categoryTotals.take(4).forEach { (name, minutes) ->
                        val tint = when (name) {
                            "Social" -> Color(0xFFE779A6)
                            "Games" -> Color(0xFFFFB45E)
                            "Education" -> Color(0xFF65DDB5)
                            "Entertainment" -> Color(0xFF72AFFF)
                            "Productivity" -> Color(0xFFC59BFF)
                            else -> Color(0xFF9CA7A2)
                        }
                        val share = minutes.toFloat() / categoryTotal
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            Text("${(share * 100).toInt()}%  ·  ${formatDuration(minutes)}", color = tint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0xFF303B37))) {
                            Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).height(6.dp).clip(CircleShape).background(tint))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(panel).padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("YOUR RHYTHM", color = accent, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(rhythm, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(peakHour?.let { "Peak recorded hour: ${it.label}:00" } ?: "Hourly pattern is not available yet", color = soft, fontSize = 10.sp, lineHeight = 14.sp)
                }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(panel).padding(15.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("WEEKLY PULSE", color = accent, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(formatDuration(averageDay), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("Average per day", color = soft, fontSize = 10.sp)
                    Text(strongestDay?.let { "Highest: ${it.label}" } ?: "Building your baseline", color = soft, fontSize = 9.sp)
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF192B25)).border(1.dp, Color(0xFF345C4C), RoundedCornerShape(23.dp)).padding(17.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("MOST PRESENT APP", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(topApp?.label ?: "Your story is just starting", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(topApp?.let { "${formatDuration(it.minutes)} today · ${it.category}" } ?: "Use your phone normally and your digital twin will begin to take shape.", color = soft, fontSize = 11.sp)
            }
        }
        Text("Your Digital Twin is a descriptive snapshot calculated on this device from Android usage data. It does not infer emotions, diagnose behavior, or send your activity anywhere.", color = soft, fontSize = 9.sp, lineHeight = 14.sp)
    }
}

private fun formatDuration(minutes: Long): String = String.format(Locale.getDefault(), "%d:%02d", minutes / 60, minutes % 60)

private fun formatGoal(minutes: Int): String {
    val hours = minutes / 60
    val mins = minutes % 60
    return if (mins == 0) "${hours}h" else "${hours}h ${mins}m"
}
