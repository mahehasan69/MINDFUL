package com.mindful.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

internal data class PersonalAppUsage(val label: String, val minutes: Long, val opens: Int, val category: String)
internal data class PersonalDay(val label: String, val minutes: Long)
internal data class PersonalHour(val label: String, val minutes: Long)

internal fun digitalDebtMinutes(actual: Long, goal: Int): Long = (actual - goal.coerceAtLeast(0)).coerceAtLeast(0L)
internal fun projectedWeeklyMinutes(daily: Long): Long = daily.coerceAtLeast(0L) * 7L
internal fun weeklyTimeSaved(current: Long, reduced: Long): Long = (current.coerceAtLeast(0L) - reduced.coerceAtLeast(0L)).coerceAtLeast(0L) * 7L
internal fun focusWindow(hour: Int): String = when (hour) {
    in 5..11 -> "Morning"
    in 12..16 -> "Afternoon"
    in 17..21 -> "Evening"
    in 0..4, in 22..23 -> "Late night"
    else -> "Unknown"
}
internal fun realityCheckPercent(actual: Long, goal: Int): Int =
    if (goal <= 0) if (actual <= 0) 100 else 0
    else (((goal.toLong() - actual.coerceAtLeast(0L)).coerceAtLeast(0L) * 100L) / goal.toLong()).toInt().coerceIn(0, 100)

@Composable
internal fun PersonalInsights(
    trackedMinutes: Long,
    appUsage: List<PersonalAppUsage>,
    weeklyUsage: List<PersonalDay>,
    monthlyUsage: List<PersonalDay>,
    hourlyUsage: List<PersonalHour>,
    goalMinutes: Int
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("mindful_memory_garden", android.content.Context.MODE_PRIVATE) }
    val todayKey = remember { java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date()) }
    var memory by remember { mutableStateOf(prefs.getString("memory_$todayKey", prefs.getString("daily_note", "")).orEmpty()) }
    var saved by remember { mutableStateOf(false) }
    var memoryHistory by remember {
        mutableStateOf(
            prefs.all.entries
                .filter { it.key.startsWith("memory_") && it.value is String && (it.value as String).isNotBlank() }
                .map { it.key.removePrefix("memory_") to (it.value as String) }
                .sortedByDescending { it.first }
                .take(7)
        )
    }
    var reduction by remember { mutableFloatStateOf(30f) }
    var guardianEnabled by remember { mutableStateOf(prefs.getBoolean("guardian_alerts_enabled", false)) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        guardianEnabled = granted
        prefs.edit().putBoolean("guardian_alerts_enabled", granted).apply()
    }
    val accent = Color(0xFF65DDB5)
    val soft = Color(0xFF9BA6A2)
    val panel = Color(0xFF171F1D)
    val topApp = appUsage.maxByOrNull { it.minutes }
    val peak = hourlyUsage.maxByOrNull { it.minutes }
    val debt = digitalDebtMinutes(trackedMinutes, goalMinutes)
    val social = appUsage.filter { it.category == "Social" }.sumOf { it.minutes }
    val entertainment = appUsage.filter { it.category == "Entertainment" }.sumOf { it.minutes }
    val quietDay = weeklyUsage.minByOrNull { it.minutes }
    val busyDay = weeklyUsage.maxByOrNull { it.minutes }
    val monthAverage = if (monthlyUsage.isEmpty()) 0L else monthlyUsage.sumOf { it.minutes } / monthlyUsage.size
    val adjustedDaily = (trackedMinutes * (1f - reduction / 100f)).toLong()
    val savedWeekly = weeklyTimeSaved(trackedMinutes, adjustedDaily)

    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
        InsightPanel(panel) {
            Text("TIME MACHINE", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Your recent timeline", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Daily totals retained by Android. Historical app-by-app detail is not reconstructed.", color = soft, fontSize = 10.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("QUIETER DAY", color = soft, fontSize = 9.sp)
                Text(quietDay?.let { "${it.label} · ${durationText(it.minutes)}" } ?: "Not available", color = accent, fontSize = 10.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("BUSIEST DAY", color = soft, fontSize = 9.sp)
                Text(busyDay?.let { "${it.label} · ${durationText(it.minutes)}" } ?: "Not available", color = Color(0xFFFFB45E), fontSize = 10.sp)
            }
            Text("MONTH-TO-DATE DAILY AVERAGE  ·  ${durationText(monthAverage)}", color = Color.White, fontSize = 10.sp)
            weeklyUsage.forEach { day ->
                val max = (weeklyUsage.maxOfOrNull { it.minutes } ?: 1L).coerceAtLeast(1L)
                Text(day.label, color = soft, fontSize = 9.sp)
                Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color(0xFF303B37))) {
                    Box(Modifier.fillMaxWidth((day.minutes.toFloat() / max).coerceIn(0f, 1f)).height(5.dp).clip(CircleShape).background(accent))
                }
            }
        }

        InsightPanel(panel, accent) {
            Text("DISTRACTION RADAR", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("What pulls your attention", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Ranked from today's recorded app time. High use is a prompt to reflect, not a diagnosis.", color = soft, fontSize = 10.sp)
            appUsage.sortedByDescending { it.minutes }.take(5).forEachIndexed { index, app ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${index + 1}. ${app.label}", color = Color.White, fontSize = 11.sp)
                    Text("${durationText(app.minutes)} · ${app.opens} opens", color = accent, fontSize = 10.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Social", color = soft, fontSize = 10.sp); Text(durationText(social), color = Color(0xFFE779A6), fontSize = 10.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Entertainment", color = soft, fontSize = 10.sp); Text(durationText(entertainment), color = Color(0xFF72AFFF), fontSize = 10.sp)
            }
            if (appUsage.isEmpty()) Text("No activity recorded yet.", color = soft, fontSize = 11.sp)
        }

        InsightPanel(panel, accent) {
            Text("DIGITAL DEBT", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Time above your intention", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(if (debt > 0) "${durationText(debt)} above your daily goal." else "You're within your daily goal so far.", color = if (debt > 0) Color(0xFFFFB45E) else accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("At today's pace: ${durationText(projectedWeeklyMinutes(trackedMinutes))} over seven similar days. This is a simple projection, not a prediction.", color = soft, fontSize = 10.sp)
        }

        InsightPanel(panel, accent) {
            Text("FOCUS DNA", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Your recorded usage rhythm", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(peak?.let { "${focusWindow(it.label.toIntOrNull() ?: -1)} is your busiest window; peak hour ${it.label}:00." } ?: "Not enough hourly data to identify a pattern.", color = Color.White, fontSize = 12.sp)
            Text("This describes phone activity timing, not concentration or personality.", color = soft, fontSize = 10.sp)
        }

        InsightPanel(panel, accent) {
            Text("WHAT IF SIMULATOR", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Imagine reclaiming time", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Try reducing today's usage by ${reduction.toInt()}%.", color = soft, fontSize = 11.sp)
            Slider(value = reduction, onValueChange = { reduction = it }, valueRange = 0f..80f)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column { Text("NEW DAILY TOTAL", color = soft, fontSize = 8.sp); Text(durationText(adjustedDaily), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                Column { Text("TIME RECLAIMED / WEEK", color = soft, fontSize = 8.sp); Text(durationText(savedWeekly), color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
            }
        }

        InsightPanel(panel, accent) {
            Text("SILENT GUARDIAN", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("A quiet check on your intention", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            val remaining = (goalMinutes.toLong() - trackedMinutes).coerceAtLeast(0L)
            Text(when {
                trackedMinutes == 0L -> "No usage recorded today yet."
                debt > 0 -> "Your intention has been exceeded by ${durationText(debt)}."
                remaining <= 30L -> "${durationText(remaining)} left before your daily intention."
                else -> "${durationText(remaining)} remain before your daily intention."
            }, color = if (debt > 0) Color(0xFFFFB45E) else accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("Optional gentle alerts at 80% and 100% of your daily intention. MINDFUL checks when usage data refreshes; it does not continuously monitor in the background.", color = soft, fontSize = 10.sp, lineHeight = 15.sp)
            Button(onClick = {
                if (guardianEnabled) {
                    guardianEnabled = false
                    prefs.edit().putBoolean("guardian_alerts_enabled", false).apply()
                } else {
                    if (Build.VERSION.SDK_INT >= 33 &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        guardianEnabled = true
                        prefs.edit().putBoolean("guardian_alerts_enabled", true).apply()
                    }
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = if (guardianEnabled) Color(0xFF33423C) else accent, contentColor = if (guardianEnabled) Color.White else Color(0xFF062018))) {
                Text(if (guardianEnabled) "Turn off gentle alerts" else "Enable gentle alerts")
            }
            Text(if (guardianEnabled) "Alerts enabled · You can turn them off here." else "Alerts are off until you enable them.", color = soft, fontSize = 10.sp)
        }

        InsightPanel(panel, accent) {
            Text("MEMORY GARDEN", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("A garden of your moments", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Your reflections are saved by date and stay on this phone.", color = soft, fontSize = 10.sp)
            Text("TODAY · $todayKey", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            OutlinedTextField(value = memory, onValueChange = { memory = it; saved = false }, modifier = Modifier.fillMaxWidth(), minLines = 3, placeholder = { Text("What would you like to remember about today?") })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (saved) Text("Saved on this device", color = accent, fontSize = 10.sp)
                Button(onClick = {
                    val note = memory.trim()
                    prefs.edit().putString("memory_$todayKey", note).putString("note_date", todayKey).apply()
                    memoryHistory = prefs.all.entries
                        .filter { it.key.startsWith("memory_") && it.value is String && (it.value as String).isNotBlank() }
                        .map { it.key.removePrefix("memory_") to (it.value as String) }
                        .sortedByDescending { it.first }
                        .take(7)
                    saved = true
                }, enabled = memory.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF062018))) { Text("Save memory") }
            }
            if (memoryHistory.isNotEmpty()) {
                Text("RECENT MEMORIES", color = soft, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                memoryHistory.forEach { (date, note) ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0xFF202B27)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(date, color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(note, color = Color.White, fontSize = 11.sp, lineHeight = 16.sp)
                    }
                }
            }
        }

        InsightPanel(panel, accent) {
            Text("REALITY CHECK", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Your goal versus the record", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("${realityCheckPercent(trackedMinutes, goalMinutes)}% of your daily intention remains", color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Recorded today: ${durationText(trackedMinutes)} · Daily intention: ${durationText(goalMinutes.toLong())}. This compares your data with your own goal, not other people.", color = soft, fontSize = 10.sp)
        }

        InsightPanel(panel, accent) {
            Text("PERSONAL DIGITAL OS", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Your day, in one glance", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Most-used app", color = soft, fontSize = 10.sp); Text(topApp?.label ?: "Not available", color = Color.White, fontSize = 10.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Daily screen time", color = soft, fontSize = 10.sp); Text(durationText(trackedMinutes), color = Color.White, fontSize = 10.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Goal status", color = soft, fontSize = 10.sp); Text(if (debt > 0) "Above intention" else "Within intention", color = if (debt > 0) Color(0xFFFFB45E) else accent, fontSize = 10.sp)
            }
            Text("Digital Twin remains in its existing tab. All insights use Android usage records stored on this device.", color = soft, fontSize = 10.sp)
        }
    }
}

@Composable
private fun InsightPanel(panel: Color, accent: Color = Color(0xFF65DDB5), content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(panel)
            .border(1.dp, Color(0xFF2B3935), RoundedCornerShape(22.dp)).padding(17.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        content = content
    )
}

private fun durationText(minutes: Long): String =
    String.format(Locale.getDefault(), "%dh %02dm", minutes.coerceAtLeast(0L) / 60L, minutes.coerceAtLeast(0L) % 60L)
