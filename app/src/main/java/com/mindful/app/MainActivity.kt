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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindful.app.ui.theme.MINDFULTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF14251F)
private val Muted = Color(0xFF718078)
private val Leaf = Color(0xFF2E8062)
private val Canvas = Color(0xFFF4F7F3)
private val SocialPackages = setOf(
    "com.facebook.katana",
    "com.instagram.android",
    "com.zhiliaoapp.musically",
    "com.google.android.youtube",
    "com.twitter.android",
    "com.snapchat.android",
    "com.reddit.frontpage",
    "com.threads"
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
                Surface(modifier = Modifier.fillMaxSize(), color = Canvas) {
                    DashboardScreen(
                        hasUsageAccess = hasUsageAccess,
                        trackedMinutes = trackedMinutes,
                        goalMinutes = goalMinutes,
                        onEnableAccess = {
                            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                        },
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
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val manager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val stats = manager.queryAndAggregateUsageStats(calendar.timeInMillis, System.currentTimeMillis())
        trackedMinutes = stats.filterKeys { it in SocialPackages }
            .values.sumOf { it.totalTimeInForeground } / 60_000L
    }

    private fun checkUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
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
    val progressPercent = (progress * 100).toInt()
    val date = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
    val hours = trackedMinutes / 60
    val minutes = trackedMinutes % 60

    Column(
        modifier = Modifier.fillMaxSize().background(Canvas).padding(horizontal = 22.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("MINDFUL", color = Leaf, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("Make time matter.", color = Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Text(date, color = Muted, fontSize = 13.sp)
            }
            Text("✦", color = Leaf, fontSize = 32.sp)
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = Ink)
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text("TODAY'S SOCIAL SCREEN TIME", color = Color(0xFFB8CEC3), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Spacer(Modifier.height(12.dp))
                Text(
                    if (hasUsageAccess) String.format(Locale.getDefault(), "%dh %02dm", hours, minutes) else "—",
                    color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold
                )
                Text(
                    if (hasUsageAccess) "of " + (goalMinutes / 60) + "h daily goal" else "Allow usage access to see your real usage",
                    color = Color(0xFFB8CEC3), fontSize = 13.sp
                )
                Spacer(Modifier.height(18.dp))
                LinearProgressIndicator(
                    progress = { if (hasUsageAccess) progress else 0f },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = Color(0xFF82D6A9),
                    trackColor = Color(0xFF395249)
                )
                Spacer(Modifier.height(9.dp))
                Text(
                    if (hasUsageAccess) "$progressPercent% of your daily limit used" else "Your data stays on this device",
                    color = Color(0xFFB8CEC3), fontSize = 12.sp
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Your daily goal", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text((goalMinutes / 60).toString() + "h " + (goalMinutes % 60) + "m", color = Leaf, fontWeight = FontWeight.Bold)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(120, 150, 180, 240).forEach { value ->
                val selected = goalMinutes == value
                OutlinedButton(
                    onClick = { onGoalChange(value) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (selected) Leaf else Color.White,
                        contentColor = if (selected) Color.White else Ink
                    )
                ) {
                    Text("${value / 60}h", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text("Build healthier habits", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Start by understanding where your scrolling time goes. App limits and focus sessions are coming next.",
                    color = Muted, fontSize = 13.sp, style = TextStyle(lineHeight = 19.sp)
                )
                Spacer(Modifier.height(14.dp))
                if (!hasUsageAccess) {
                    Button(
                        onClick = onEnableAccess,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Leaf)
                    ) {
                        Text("Enable usage access")
                    }
                } else {
                    OutlinedButton(
                        onClick = onRefresh,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Refresh today's usage")
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))
        Text("MINDFUL • Your attention is valuable", modifier = Modifier.fillMaxWidth(), color = Muted, fontSize = 11.sp)
    }
}
