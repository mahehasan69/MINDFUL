package com.mindful.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONArray
import org.json.JSONObject

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class GardenEntry(
    val date: String,
    val note: String,
    val mood: String,
    val productivity: Int,
    val distraction: Int,
    val habit: String
)


private fun isGardenBackupKey(key: String): Boolean =
    key == "daily_note" || key == "note_date" ||
        key.matches(Regex("(memory|mood|productivity|distraction|habit)_\\\\d{4}-\\\\d{2}-\\\\d{2}")) ||
        key.matches(Regex("month_reflection_\\\\d{4}-\\\\d{2}"))

private fun exportGardenJson(prefs: android.content.SharedPreferences): String {
    val records = JSONArray()
    prefs.all.filterKeys(::isGardenBackupKey).toSortedMap().forEach { (key, value) ->
        val record = JSONObject().put("key", key)
        when (value) {
            is String -> record.put("type", "string").put("value", value)
            is Int -> record.put("type", "int").put("value", value)
            is Long -> record.put("type", "long").put("value", value)
            is Float -> record.put("type", "float").put("value", value.toDouble())
            is Boolean -> record.put("type", "boolean").put("value", value)
            is Set<*> -> record.put("type", "string_set").put(
                "value", JSONArray(value.filterIsInstance<String>())
            )
        }
        if (record.has("type")) records.put(record)
    }
    return JSONObject()
        .put("schemaVersion", 1)
        .put("app", "MINDFUL")
        .put("exportedAt", System.currentTimeMillis())
        .put("entries", records)
        .toString(2)
}

private fun importGardenJson(
    json: String,
    prefs: android.content.SharedPreferences
): Pair<Int, Int> {
    val root = JSONObject(json)
    require(root.optInt("schemaVersion", -1) == 1) { "Unsupported backup version." }
    val records = root.optJSONArray("entries") ?: JSONArray()
    val editor = prefs.edit()
    var imported = 0
    var skipped = 0
    for (index in 0 until records.length()) {
        val record = records.optJSONObject(index) ?: continue
        val key = record.optString("key")
        if (!isGardenBackupKey(key)) { skipped++; continue }
        if (prefs.contains(key)) { skipped++; continue }
        val value = record.opt("value")
        when (record.optString("type")) {
            "string" -> if (value is String) editor.putString(key, value) else skipped++
            "int" -> if (value is Number) editor.putInt(key, value.toInt()) else skipped++
            "long" -> if (value is Number) editor.putLong(key, value.toLong()) else skipped++
            "float" -> if (value is Number) editor.putFloat(key, value.toFloat()) else skipped++
            "boolean" -> if (value is Boolean) editor.putBoolean(key, value) else skipped++
            "string_set" -> {
                val array = record.optJSONArray("value")
                if (array != null) {
                    editor.putStringSet(key, (0 until array.length()).mapNotNull { array.optString(it) }.toSet())
                } else skipped++
            }
            else -> skipped++
        }
        if (record.optString("type") in setOf("string", "int", "long", "float", "boolean", "string_set") &&
            (value is String || value is Number || value is Boolean || value is JSONArray)) imported++
    }
    editor.apply()
    return imported to skipped
}

private val gardenAccent = Color(0xFF65DDB5)
private val gardenMuted = Color(0xFF9BA6A2)
private val gardenPanel = Color(0xFF171F1D)

private fun loadGardenEntries(prefs: android.content.SharedPreferences): List<GardenEntry> {
    val datePattern = Regex("\\d{4}-\\d{2}-\\d{2}")
    return prefs.all.entries
        .filter { it.key.startsWith("memory_") && datePattern.matches(it.key.removePrefix("memory_")) && it.value is String && (it.value as String).isNotBlank() }
        .map { entry ->
            val date = entry.key.removePrefix("memory_")
            GardenEntry(
                date = date,
                note = entry.value as String,
                mood = prefs.getString("mood_$date", "Not recorded").orEmpty(),
                productivity = prefs.getInt("productivity_$date", 0),
                distraction = prefs.getInt("distraction_$date", 0),
                habit = prefs.getString("habit_$date", "").orEmpty()
            )
        }
        .sortedByDescending { it.date }
}

@Composable
internal fun MemoryGardenCard() {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.getSharedPreferences("mindful_memory_garden", android.content.Context.MODE_PRIVATE)
    }
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val month = remember { SimpleDateFormat("yyyy-MM", Locale.US).format(Date()) }

    var note by remember { mutableStateOf(prefs.getString("memory_$today", prefs.getString("daily_note", "")).orEmpty()) }
    var mood by remember { mutableStateOf(prefs.getString("mood_$today", "Calm").orEmpty()) }
    var productivity by remember { mutableStateOf(prefs.getInt("productivity_$today", 3).toFloat()) }
    var distraction by remember { mutableStateOf(prefs.getInt("distraction_$today", 3).toFloat()) }
    var habit by remember { mutableStateOf(prefs.getString("habit_$today", "").orEmpty()) }
    var monthlyReflection by remember { mutableStateOf(prefs.getString("month_reflection_$month", "").orEmpty()) }
    var search by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf(loadGardenEntries(prefs)) }
    var saved by remember { mutableStateOf(false) }
    var monthSaved by remember { mutableStateOf(false) }

    var backupStatus by remember { mutableStateOf("") }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            backupStatus = runCatching {
                val json = exportGardenJson(prefs)
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(json) }
                    ?: error("Could not open the selected file.")
                "Backup exported successfully."
            }.getOrElse { "Export failed: ${it.message ?: "unknown error"}" }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            backupStatus = runCatching {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Could not read the selected file.")
                val result = importGardenJson(json, prefs)
                entries = loadGardenEntries(prefs)
                "Imported ${result.first} values; kept ${result.second} existing or unsupported values unchanged."
            }.getOrElse { "Import failed: ${it.message ?: "invalid backup"}" }
        }
    }

    val filteredEntries = entries.filter {
        search.isBlank() || it.date.contains(search.trim(), ignoreCase = true) ||
            it.note.contains(search.trim(), ignoreCase = true) ||
            it.mood.contains(search.trim(), ignoreCase = true) ||
            it.habit.contains(search.trim(), ignoreCase = true)
    }
    val growth = when {
        entries.size >= 30 -> "🌳"; entries.size >= 14 -> "🪴"; entries.size >= 5 -> "🌿"; entries.isNotEmpty() -> "🌱"; else -> "🌰"
    }
    val growthMessage = when {
        entries.size >= 30 -> "A thriving garden. You've made space for a month of reflection."
        entries.size >= 14 -> "Your habits are taking root. Keep noticing your progress."
        entries.size >= 5 -> "Your garden is growing. Every honest entry counts."
        entries.isNotEmpty() -> "Your first seed is planted. Come back when you have something to remember."
        else -> "Plant your first seed with a short reflection about today."
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(gardenPanel)
            .border(1.dp, Color(0xFF2B3935), RoundedCornerShape(22.dp)).padding(17.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("MEMORY GARDEN", color = gardenAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Text("A quiet place to remember your progress", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Your journal stays on this phone. Entries are saved by date, so a new day never overwrites an older memory.", color = gardenMuted, fontSize = 10.sp, lineHeight = 15.sp)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { exportLauncher.launch("MINDFUL-Memory-Garden-$today.json") },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF24483C), contentColor = gardenAccent)
            ) { Text("Export backup") }
            Button(
                onClick = { importLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C3833), contentColor = gardenAccent)
            ) { Text("Import backup") }
        }
        if (backupStatus.isNotBlank()) {
            Text(backupStatus, color = gardenAccent, fontSize = 10.sp, lineHeight = 15.sp)
        }
        Text("Import merges missing values only. Existing memories are never overwritten.", color = gardenMuted, fontSize = 9.sp)

        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF202B27)).padding(13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(growth, fontSize = 35.sp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${entries.size} memories planted", color = gardenAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(growthMessage, color = gardenMuted, fontSize = 10.sp, lineHeight = 15.sp)
            }
        }

        Text("TODAY · $today", color = gardenAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        OutlinedTextField(
            value = note,
            onValueChange = { note = it; saved = false },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            placeholder = { Text("What do you want to remember about today?") },
            label = { Text("Today's reflection") }
        )

        Text("HOW ARE YOU FEELING?", color = gardenMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("Calm", "Good", "Okay", "Low", "Stressed").forEach { option ->
                val selected = mood == option
                Text(
                    option,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                        .background(if (selected) Color(0xFF24483C) else Color(0xFF252A28))
                        .clickable { mood = option; saved = false }.padding(vertical = 9.dp),
                    color = if (selected) gardenAccent else gardenMuted,
                    fontSize = 9.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }

        Text("PRODUCTIVITY · ${productivity.toInt()}/5", color = gardenMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Slider(value = productivity, onValueChange = { productivity = it; saved = false }, valueRange = 1f..5f, steps = 3)
        Text("DISTRACTION · ${distraction.toInt()}/5", color = gardenMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Slider(value = distraction, onValueChange = { distraction = it; saved = false }, valueRange = 1f..5f, steps = 3)
        OutlinedTextField(
            value = habit,
            onValueChange = { habit = it; saved = false },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Habit change (optional)") },
            placeholder = { Text("e.g. Read instead of scrolling") }
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (saved) Text("Saved privately on this device", color = gardenAccent, fontSize = 9.sp)
            Button(
                onClick = {
                    val cleanNote = note.trim()
                    if (cleanNote.isNotEmpty()) {
                        prefs.edit()
                            .putString("memory_$today", cleanNote)
                            .putString("mood_$today", mood)
                            .putInt("productivity_$today", productivity.toInt())
                            .putInt("distraction_$today", distraction.toInt())
                            .putString("habit_$today", habit.trim())
                            .putString("note_date", today)
                            .apply()
                        entries = loadGardenEntries(prefs)
                        saved = true
                    }
                },
                enabled = note.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = gardenAccent, contentColor = Color(0xFF062018))
            ) { Text("Save today's memory", fontWeight = FontWeight.Bold) }
        }

        Spacer(Modifier.height(3.dp))
        Text("MONTHLY REFLECTION · $month", color = gardenAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        OutlinedTextField(
            value = monthlyReflection,
            onValueChange = { monthlyReflection = it; monthSaved = false },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            label = { Text("What changed this month?") },
            placeholder = { Text("A win, a lesson, or a habit you want to keep…") }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (monthSaved) Text("Monthly reflection saved", color = gardenAccent, fontSize = 9.sp)
            Button(
                onClick = {
                    prefs.edit().putString("month_reflection_$month", monthlyReflection.trim()).apply()
                    monthSaved = true
                },
                enabled = monthlyReflection.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2C3833), contentColor = gardenAccent)
            ) { Text("Save month") }
        }

        Text("SEARCH YOUR MEMORIES", color = gardenMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search date, feeling, note or habit") }
        )
        if (filteredEntries.isEmpty()) {
            Text(if (entries.isEmpty()) "Your timeline will appear here after your first saved memory." else "No memories match that search.", color = gardenMuted, fontSize = 10.sp)
        } else {
            Text("YOUR TIMELINE · ${filteredEntries.size} ENTRIES", color = gardenAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            filteredEntries.take(10).forEach { entry ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Color(0xFF202B27)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(entry.date, color = gardenAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(entry.mood, color = gardenMuted, fontSize = 9.sp)
                    }
                    Text(entry.note, color = Color.White, fontSize = 11.sp, lineHeight = 16.sp)
                    if (entry.productivity > 0 || entry.distraction > 0) {
                        Text("Productivity ${entry.productivity}/5  ·  Distraction ${entry.distraction}/5", color = gardenMuted, fontSize = 9.sp)
                    }
                    if (entry.habit.isNotBlank()) Text("Habit: ${entry.habit}", color = gardenAccent, fontSize = 10.sp)
                }
            }
            if (filteredEntries.size > 10) Text("Showing the latest 10 matches.", color = gardenMuted, fontSize = 9.sp)
        }
    }
}
