package com.mindful.app

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindful.app.ui.theme.MINDFULTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF12251F)
private val InkSoft = Color(0xFF1B342B)
private val Leaf = Color(0xFF28785D)
private val Mint = Color(0xFF9BE0BC)
private val Pale = Color(0xFFE2F2E9)
private val CanvasColor = Color(0xFFF4F7F3)
private val Muted = Color(0xFF7B8981)
private val Line = Color(0xFFE4EAE5)
private val SocialPackages = setOf(
    "com.facebook.katana", "com.instagram.android", "com.zhiliaoapp.musically",
    "com.google.android.youtube", "com.twitter.android", "com.snapchat.android",
    "com.reddit.frontpage", "com.threads"
)

class MainActivity : ComponentActivity() {
    private var hasUsageAccess by mutableStateOf(false)
    private var trackedMinutes by mutableStateOf(0L)
    private var goalMinutes by mutableStateOf(180)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshUsage()
        setContent {
            MINDFULTheme {
                Surface(Modifier.fillMaxSize(), color = CanvasColor) {
                    MindfulApp(
                        hasUsageAccess = hasUsageAccess,
                        trackedMinutes = trackedMinutes,
                        goalMinutes = goalMinutes,
                        onEnableAccess = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                        onRefresh = { refreshUsage() },
                        onGoalChange = { goalMinutes = it }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshUsage()
    }

    private fun refreshUsage() {
        hasUsageAccess = checkUsageAccess()
        if (!hasUsageAccess) {
            trackedMinutes = 0L
            return
        }
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val manager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val stats = manager.queryAndAggregateUsageStats(start.timeInMillis, System.currentTimeMillis())
        trackedMinutes = stats.filterKeys { it in SocialPackages }.values.sumOf { it.totalTimeInForeground } / 60_000L
    }

    private fun checkUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        ) == AppOpsManager.MODE_ALLOWED
    }
}

@androidx.compose.runtime.Composable
private fun MindfulApp(
    hasUsageAccess: Boolean,
    trackedMinutes: Long,
    goalMinutes: Int,
    onEnableAccess: () -> Unit,
    onRefresh: () -> Unit,
    onGoalChange: (Int) -> Unit
) {
    var selectedTab by remember { mutableStateOf("Home") }
    Column(Modifier.fillMaxSize().background(CanvasColor)) {
        Box(Modifier.weight(1f)) {
            when (selectedTab) {
                "Home" -> HomeScreen(hasUsageAccess, trackedMinutes, goalMinutes, onEnableAccess, onRefresh, onGoalChange)
                "Insights" -> InsightsScreen(hasUsageAccess, trackedMinutes, goalMinutes, onEnableAccess)
                "Focus" -> FocusScreen(goalMinutes, onGoalChange)
                else -> ProfileScreen(hasUsageAccess, onEnableAccess, onRefresh)
            }
        }
        BottomNavigation(selectedTab = selectedTab, onSelect = { selectedTab = it })
    }
}

@androidx.compose.runtime.Composable
private fun HomeScreen(
    hasUsageAccess: Boolean,
    trackedMinutes: Long,
    goalMinutes: Int,
    onEnableAccess: () -> Unit,
    onRefresh: () -> Unit,
    onGoalChange: (Int) -> Unit
) {
    val progress = (trackedMinutes.toFloat() / goalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)
    val date = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(21.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("MINDFUL", color = Leaf, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                Text("Make room for life.", color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(date, color = Muted, fontSize = 13.sp)
            }
            Box(Modifier.size(46.dp).clip(CircleShape).background(Pale), contentAlignment = Alignment.Center) {
                Text("✳", color = Leaf, fontSize = 25.sp)
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(
                androidx.compose.ui.graphics.Brush.linearGradient(listOf(InkSoft, Ink))
            ).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("TODAY, IN BALANCE", color = Color(0xFFB9D3C6), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
                Text(if (hasUsageAccess) "● TRACKING" else "○ NOT CONNECTED", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(Modifier.size(142.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 11.dp.toPx()
                        drawArc(Color(0xFF355247), -90f, 360f, false, style = Stroke(stroke, cap = StrokeCap.Round))
                        if (hasUsageAccess) {
                            drawArc(Mint, -90f, 360f * progress, false, style = Stroke(stroke, cap = StrokeCap.Round))
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(if (hasUsageAccess) formatDuration(trackedMinutes) else "—:—", color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Bold)
                        Text("SOCIAL TIME", color = Color(0xFFB9D3C6), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (hasUsageAccess) "${(progress * 100).toInt()}%" else "A fresh start", color = Mint, fontSize = 31.sp, fontWeight = FontWeight.Bold)
                    Text(if (hasUsageAccess) "of your daily intention" else "Connect your usage to see your real social app time.", color = Color(0xFFB9D3C6), fontSize = 12.sp, lineHeight = 17.sp)
                    Text("${goalMinutes / 60}h ${goalMinutes % 60}m daily goal", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (!hasUsageAccess) {
                Button(
                    onClick = onEnableAccess,
                    Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)
                ) { Text("Connect screen time  →", fontWeight = FontWeight.Bold) }
                Text("Your usage data stays on this device.", color = Color(0xFFB9D3C6), fontSize = 11.sp)
            } else {
                val left = (goalMinutes - trackedMinutes).coerceAtLeast(0)
                Text(if (left > 0) "${formatDuration(left)} left to your daily goal" else "Daily goal reached. Take a mindful pause.", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text("REFRESH DATA  ↻", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onRefresh() })
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Your daily intention", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("A goal that feels realistic, not restrictive.", color = Muted, fontSize = 11.sp)
            }
            Text("EDIT", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(120, 150, 180, 240).forEach { value ->
                val selected = goalMinutes == value
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .background(if (selected) Leaf else Color.White)
                        .then(if (selected) Modifier else Modifier.border(1.dp, Line, RoundedCornerShape(16.dp)))
                        .clickable { onGoalChange(value) }.padding(vertical = 13.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(formatGoal(value), color = if (selected) Color.White else Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(if (selected) "SELECTED" else "GOAL", color = if (selected) Color(0xFFD7F0E2) else Muted, fontSize = 7.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                }
            }
        }

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color.White).padding(19.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("A thought to carry today", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
            Text("Your attention is a little like a garden. What you give it time to grow matters.", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 23.sp)
            Text("Take one intentional pause before your next scroll.", color = Muted, fontSize = 11.sp)
        }
        Text("MINDFUL  ·  Your attention is valuable", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 8.dp))
    }
}

@androidx.compose.runtime.Composable
private fun InsightsScreen(hasUsageAccess: Boolean, trackedMinutes: Long, goalMinutes: Int, onEnableAccess: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        ScreenHeading("Your insights", "Understand your patterns without judgement.")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Ink).padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("TODAY'S SOCIAL APP TIME", color = Color(0xFFB9D3C6), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Text(if (hasUsageAccess) formatDuration(trackedMinutes) else "Not connected", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold)
            Text(if (hasUsageAccess) "Your combined time across supported social apps." else "Connect usage access to begin seeing your daily total.", color = Color(0xFFB9D3C6), fontSize = 12.sp, lineHeight = 18.sp)
            if (!hasUsageAccess) {
                Button(onClick = onEnableAccess, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) {
                    Text("Connect usage access", fontWeight = FontWeight.Bold)
                }
            }
        }
        InfoTile("Daily intention", formatGoal(goalMinutes), "Your current personal screen-time goal.")
        InfoTile("Your data", "On this device", "MINDFUL reads Android usage statistics locally. It does not upload them.")
        InfoTile("Next insight", "App-by-app breakdown", "Detailed app rankings and weekly trends are planned for a future update.")
    }
}

@androidx.compose.runtime.Composable
private fun FocusScreen(goalMinutes: Int, onGoalChange: (Int) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        ScreenHeading("Make space to focus", "Small, intentional breaks can change the shape of your day.")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Ink).padding(23.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("YOUR DAILY PROMISE", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text(formatGoal(goalMinutes), color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            Text("A gentle boundary for social apps. You can adjust it whenever life changes.", color = Color(0xFFB9D3C6), fontSize = 13.sp, lineHeight = 19.sp)
        }
        Text("Choose a goal", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        listOf(120, 150, 180, 240).forEach { value ->
            val selected = value == goalMinutes
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp))
                    .background(if (selected) Pale else Color.White)
                    .border(1.dp, if (selected) Leaf else Line, RoundedCornerShape(17.dp))
                    .clickable { onGoalChange(value) }.padding(17.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(formatGoal(value), color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(when (value) { 120 -> "A little more room"; 150 -> "A balanced day"; 180 -> "A flexible routine"; else -> "A relaxed limit" }, color = Muted, fontSize = 11.sp)
                }
                Text(if (selected) "✓" else "○", color = Leaf, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        InfoTile("Coming next", "Focus sessions", "Timed focus sessions and app-blocking controls are not active in this version yet.")
    }
}

@androidx.compose.runtime.Composable
private fun ProfileScreen(hasUsageAccess: Boolean, onEnableAccess: () -> Unit, onRefresh: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        ScreenHeading("Your space", "Your settings, your boundaries, your data.")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White).padding(19.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("PRIVACY & PERMISSIONS", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Usage access", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(if (hasUsageAccess) "Connected. MINDFUL can read supported app usage on this device." else "Not connected. Allow access to show your social app time.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            Button(onClick = if (hasUsageAccess) onRefresh else onEnableAccess, colors = ButtonDefaults.buttonColors(containerColor = Leaf)) {
                Text(if (hasUsageAccess) "Refresh usage data" else "Open usage access settings")
            }
        }
        InfoTile("Privacy", "Local by design", "Your screen-time totals are read on your phone. No account is required for this foundation.")
        InfoTile("About MINDFUL", "Make room for life.", "A calmer relationship with your attention, one day at a time.")
        Text("Version 0.1 · Early access", color = Muted, fontSize = 11.sp)
    }
}

@androidx.compose.runtime.Composable
private fun ScreenHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("MINDFUL", color = Leaf, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.5.sp)
        Text(title, color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@androidx.compose.runtime.Composable
private fun InfoTile(title: String, value: String, detail: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(Color.White).padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title.uppercase(Locale.getDefault()), color = Leaf, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(value, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@androidx.compose.runtime.Composable
private fun BottomNavigation(selectedTab: String, onSelect: (String) -> Unit) {
    val tabs = listOf("Home" to "⌂", "Insights" to "◷", "Focus" to "◎", "Profile" to "◌")
    Row(
        Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (label, symbol) ->
            val selected = selectedTab == label
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(15.dp))
                    .background(if (selected) Pale else Color.Transparent)
                    .clickable { onSelect(label) }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(symbol, color = if (selected) Leaf else Muted, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(label, color = if (selected) Leaf else Muted, fontSize = 9.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

private fun formatDuration(minutes: Long): String = String.format(Locale.getDefault(), "%d:%02d", minutes / 60, minutes % 60)

private fun formatGoal(minutes: Int): String {
    val hours = minutes / 60
    val mins = minutes % 60
    return if (mins == 0) "${hours}h" else "${hours}h ${mins}m"
}
