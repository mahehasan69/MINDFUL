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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mindful.app.ui.theme.MINDFULTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF172B25)
private val Muted = Color(0xFF77847D)
private val Leaf = Color(0xFF28785D)
private val Mint = Color(0xFFDCEFE5)
private val Canvas = Color(0xFFF5F7F2)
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
                Surface(Modifier.fillMaxSize(), color = Canvas) {
                    DashboardScreen(
                        hasUsageAccess, trackedMinutes, goalMinutes,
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
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val manager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val stats = manager.queryAndAggregateUsageStats(start.timeInMillis, System.currentTimeMillis())
        trackedMinutes = stats.filterKeys { it in SocialPackages }.values.sumOf { it.totalTimeInForeground } / 60_000L
    }

    private fun checkUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
    }
}

@androidx.compose.runtime.Composable
private fun DashboardScreen(
    hasUsageAccess: Boolean,
    trackedMinutes: Long,
    goalMinutes: Int,
    onEnableAccess: () -> Unit,
    onRefresh: () -> Unit,
    onGoalChange: (Int) -> Unit
) {
    val progress = (trackedMinutes.toFloat() / goalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)
    val percent = (progress * 100).toInt()
    val date = SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(Date())
    val hours = trackedMinutes / 60
    val minutes = trackedMinutes % 60
    val remaining = (goalMinutes - trackedMinutes).coerceAtLeast(0)

    Column(
        Modifier.fillMaxSize().background(Canvas).verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("MINDFUL", color = Leaf, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                Text("Make room for life.", color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Text(date, color = Muted, fontSize = 13.sp)
            }
            Box(Modifier.size(48.dp).clip(CircleShape).background(Mint), contentAlignment = Alignment.Center) {
                Text("✳", color = Leaf, fontSize = 27.sp)
            }
        }

        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(30.dp), colors = CardDefaults.cardColors(containerColor = Ink)) {
            Column(Modifier.padding(23.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("YOUR DIGITAL BALANCE", color = Color(0xFFB8D2C5), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.clip(CircleShape).background(Color(0xFF29483C)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(if (hasUsageAccess) "LIVE TODAY" else "SETUP", color = Color(0xFFBCE8D0), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(if (hasUsageAccess) String.format(Locale.getDefault(), "%d:%02d", hours, minutes) else "—:—",
                        color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Bold, letterSpacing = (-2).sp)
                    Spacer(Modifier.width(9.dp))
                    Text("hours", color = Color(0xFFB8D2C5), fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
                }
                Text(if (hasUsageAccess) "Social app time recorded today" else "A clearer picture starts with one small permission.",
                    color = Color(0xFFB8D2C5), fontSize = 13.sp)
                LinearProgressIndicator(
                    progress = { if (hasUsageAccess) progress else 0f },
                    modifier = Modifier.fillMaxWidth().height(9.dp).clip(CircleShape),
                    color = Color(0xFF8BD6B0), trackColor = Color(0xFF365448)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (hasUsageAccess) "$percent% of your daily goal" else "Your data stays on this device", color = Color(0xFFB8D2C5), fontSize = 11.sp)
                    Text(if (hasUsageAccess) "${goalMinutes / 60}h goal" else "Private by design", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                if (!hasUsageAccess) {
                    Button(onClick = onEnableAccess, modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(17.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9ADDBB), contentColor = Ink)) {
                        Text("Connect screen time  →", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                } else {
                    Text(if (remaining > 0) "${remaining / 60}h ${remaining % 60}m left in your goal" else "You've reached today's goal. Take a mindful pause.",
                        color = Color(0xFFBCE8D0), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Set your intention", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Choose a daily social-time goal", color = Muted, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(120, 150, 180, 240).forEach { value ->
                    val selected = goalMinutes == value
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(17.dp))
                            .background(if (selected) Leaf else Color.White)
                            .then(if (selected) Modifier else Modifier.border(1.dp, Color(0xFFE4E9E3), RoundedCornerShape(17.dp)))
                            .clickable { onGoalChange(value) }.padding(vertical = 15.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text("${value / 60}h", color = if (selected) Color.White else Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(when (value) { 120 -> "LIGHT"; 150 -> "BALANCED"; 180 -> "FLEX"; else -> "OPEN" },
                            color = if (selected) Color(0xFFD5F0E2) else Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(25.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Row(Modifier.padding(19.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Mint), contentAlignment = Alignment.Center) {
                    Text("☘", color = Leaf, fontSize = 22.sp)
                }
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("A little more present", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(if (hasUsageAccess) "Small changes add up. Check in with your intention before opening another app."
                        else "Your attention is worth protecting. Connect usage access to see your real screen-time picture.",
                        color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                    if (hasUsageAccess) {
                        Text("REFRESH TODAY'S DATA  ↻", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp, modifier = Modifier.clickable { onRefresh() }.padding(top = 5.dp))
                    }
                }
            }
        }
        Text("MINDFUL  ·  Your attention is valuable", Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp), color = Muted, fontSize = 11.sp)
    }
}
