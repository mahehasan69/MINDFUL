package com.mindful.app

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindful.app.ui.theme.MINDFULTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Ink = Color(0xFF10251E)
private val Forest = Color(0xFF17392D)
private val Leaf = Color(0xFF28785D)
private val Mint = Color(0xFF9BE0BC)
private val CanvasColor = Color(0xFFF5F7F3)
private val Muted = Color(0xFF84918A)
private val Line = Color(0xFFE7ECE7)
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
        return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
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
    var selectedTab by remember { mutableStateOf("Today") }
    Column(Modifier.fillMaxSize().background(CanvasColor)) {
        Box(Modifier.weight(1f)) {
            when (selectedTab) {
                "Today" -> HomeScreen(hasUsageAccess, trackedMinutes, goalMinutes, onEnableAccess, onRefresh, onGoalChange)
                "Trends" -> InsightsScreen(hasUsageAccess, trackedMinutes, goalMinutes, onEnableAccess)
                "Focus" -> FocusScreen(goalMinutes, onGoalChange)
                else -> AccountScreen(hasUsageAccess, onEnableAccess, onRefresh)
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
    onGoalChange: (Int) -> Unit
) {
    val progress = (trackedMinutes.toFloat() / goalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)
    val date = SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(Date())
    val remaining = (goalMinutes - trackedMinutes).coerceAtLeast(0)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("MINDFUL  /  YOUR SPACE", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.8.sp)
                Text("Make room for life.", color = Ink, fontSize = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.7).sp)
                Text(date, color = Muted, fontSize = 13.sp)
            }
            Box(Modifier.size(48.dp).clip(CircleShape).background(Color(0xFFE2F1E8)), contentAlignment = Alignment.Center) {
                Text("M", color = Leaf, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF214B3A), Ink)))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("YOUR DIGITAL BALANCE", color = Color(0xFFB9D9C7), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text(if (hasUsageAccess) "A little more present." else "Start with awareness.", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.clip(CircleShape).background(Color(0xFF315B49)).padding(horizontal = 11.dp, vertical = 7.dp)) {
                    Text(if (hasUsageAccess) "LIVE" else "SETUP", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(Modifier.size(148.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 10.dp.toPx()
                        drawArc(Color(0xFF3A5A4D), -90f, 360f, false, style = Stroke(stroke, cap = StrokeCap.Round))
                        if (hasUsageAccess) drawArc(Mint, -90f, 360f * progress, false, style = Stroke(stroke, cap = StrokeCap.Round))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(if (hasUsageAccess) formatDuration(trackedMinutes) else "—:—", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                        Text("HOURS : MIN", color = Color(0xFFB9D9C7), fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (hasUsageAccess) "${(progress * 100).toInt()}%" else "Your day", color = Mint, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    Text(if (hasUsageAccess) "of your daily social-time goal" else "Connect screen time to see your real usage.", color = Color(0xFFC2D7CB), fontSize = 12.sp, lineHeight = 18.sp)
                    Text("${formatGoal(goalMinutes)} daily goal", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (!hasUsageAccess) {
                Button(
                    onClick = onEnableAccess,
                    Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(17.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)
                ) { Text("Connect screen time  →", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                Text("Private by design · Your data stays on this phone", color = Color(0xFFB9D9C7), fontSize = 10.sp)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (remaining > 0) "${formatDuration(remaining)} left today" else "Daily intention reached", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("↻ Refresh", color = Color.White, fontSize = 11.sp, modifier = Modifier.clickable { onRefresh() })
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Set your intention", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Choose a daily social-time goal", color = Muted, fontSize = 12.sp)
                }
                Text(formatGoal(goalMinutes), color = Leaf, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                listOf(120, 150, 180, 240).forEach { value ->
                    val selected = goalMinutes == value
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                            .background(if (selected) Leaf else Color.White)
                            .border(1.dp, if (selected) Leaf else Line, RoundedCornerShape(18.dp))
                            .clickable { onGoalChange(value) }.padding(vertical = 13.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(formatGoal(value), color = if (selected) Color.White else Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(when (value) { 120 -> "LIGHT"; 150 -> "BALANCED"; 180 -> "FLEX"; else -> "OPEN" }, color = if (selected) Color(0xFFD9F1E3) else Muted, fontSize = 7.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White).padding(18.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFFE2F1E8)), contentAlignment = Alignment.Center) {
                Text("✳", color = Leaf, fontSize = 22.sp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("A little more present", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Your attention is worth protecting. Take one intentional pause before your next scroll.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        Text("MINDFUL  ·  Your attention is valuable", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 8.dp))
    }
}

@androidx.compose.runtime.Composable
private fun InsightsScreen(hasUsageAccess: Boolean, trackedMinutes: Long, goalMinutes: Int, onEnableAccess: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
        ScreenHeading("Your patterns", "Clarity over judgement. Understand where your time goes.")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(27.dp)).background(Brush.linearGradient(listOf(Color(0xFF214B3A), Ink))).padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("TODAY'S SOCIAL TIME", color = Color(0xFFB9D9C7), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Text(if (hasUsageAccess) formatDuration(trackedMinutes) else "Not connected", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Bold)
            Text(if (hasUsageAccess) "Combined time across supported social apps." else "Connect usage access to begin seeing your daily total.", color = Color(0xFFC2D7CB), fontSize = 12.sp, lineHeight = 18.sp)
            if (!hasUsageAccess) Button(onClick = onEnableAccess, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) { Text("Connect screen time", fontWeight = FontWeight.Bold) }
        }
        InfoTile("Your daily intention", formatGoal(goalMinutes), "A personal boundary you can change at any time.")
        InfoTile("Privacy", "On this device", "Usage totals are read locally. MINDFUL does not upload your screen-time data.")
        InfoTile("Coming into focus", "App-by-app insights", "Detailed app rankings and weekly trends are planned for a future update.")
    }
}

@androidx.compose.runtime.Composable
private fun FocusScreen(goalMinutes: Int, onGoalChange: (Int) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
        ScreenHeading("Find your focus", "Protect a little space for what matters to you.")
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(27.dp)).background(Brush.linearGradient(listOf(Color(0xFF214B3A), Ink))).padding(23.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("YOUR DAILY INTENTION", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text(formatGoal(goalMinutes), color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            Text("A gentle boundary for social apps. Make it fit your life, not the other way around.", color = Color(0xFFC2D7CB), fontSize = 13.sp, lineHeight = 19.sp)
        }
        Text("Choose your rhythm", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        listOf(120, 150, 180, 240).forEach { value ->
            val selected = value == goalMinutes
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(if (selected) Color(0xFFE5F2E9) else Color.White)
                    .border(1.dp, if (selected) Leaf else Line, RoundedCornerShape(17.dp)).clickable { onGoalChange(value) }.padding(17.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(formatGoal(value), color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(when (value) { 120 -> "Light and intentional"; 150 -> "A balanced routine"; 180 -> "Room to be flexible"; else -> "An open approach" }, color = Muted, fontSize = 11.sp)
                }
                Text(if (selected) "✓" else "○", color = Leaf, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        InfoTile("On the way", "Focus sessions", "A focus timer and app-blocking controls are not active in this version yet.")
    }
}

@androidx.compose.runtime.Composable
private fun AccountScreen(hasUsageAccess: Boolean, onEnableAccess: () -> Unit, onRefresh: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("mindful_session", Context.MODE_PRIVATE) }
    var token by remember { mutableStateOf(SessionVault.read(context)) }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var identifier by remember { mutableStateOf("") }
    var isRegister by remember { mutableStateOf(false) }
    var accountName by remember { mutableStateOf("") }
    var accountEmail by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var checkedSession by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(token) {
        if (token.isNotBlank() && !checkedSession) {
            busy = true
            Thread {
                val result = mindfulRequest("GET", "/api/me", null, token)
                Handler(Looper.getMainLooper()).post {
                    busy = false
                    checkedSession = true
                    if (result.first in 200..299) {
                        val user = JSONObject(result.second).optJSONObject("user")
                        accountName = user?.optString("username").orEmpty()
                        accountEmail = user?.optString("email").orEmpty()
                    } else {
                        SessionVault.clear(context)
                        token = ""
                        message = "Your session expired. Please sign in again."
                    }
                }
            }.start()
        } else if (token.isBlank()) checkedSession = true
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
        ScreenHeading("Your MINDFUL account", "Your space, synced securely across your devices.")
        if (token.isNotBlank() && accountName.isNotBlank()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(0xFF214B3A), Ink))).padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("SIGNED IN", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Text(accountName, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Text(accountEmail, color = Color(0xFFC2D7CB), fontSize = 13.sp)
                Text("Your account is connected to MINDFUL Cloud.", color = Color(0xFFC2D7CB), fontSize = 12.sp)
                Button(onClick = {
                    busy = true
                    Thread {
                        mindfulRequest("POST", "/api/logout", "{}", token)
                        Handler(Looper.getMainLooper()).post {
                            prefs.edit().remove("token").apply()
                            token = ""; accountName = ""; accountEmail = ""
                            busy = false; message = "You have been signed out."
                        }
                    }.start()
                }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) { Text("Sign out", fontWeight = FontWeight.Bold) }
            }
            InfoTile("Screen-time permission", if (hasUsageAccess) "Connected" else "Not connected", if (hasUsageAccess) "MINDFUL can read supported app usage on this phone." else "Connect usage access to calculate your daily totals.")
            Button(onClick = if (hasUsageAccess) onRefresh else onEnableAccess, colors = ButtonDefaults.buttonColors(containerColor = Leaf)) {
                Text(if (hasUsageAccess) "Refresh screen-time data" else "Connect screen time")
            }
            InfoTile("Data sync", "Account ready", "Account login is connected. Automatic screen-time uploads will be enabled separately after the sync controls are added.")
        } else {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp)).background(Color.White).padding(19.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (isRegister) "CREATE YOUR ACCOUNT" else "WELCOME BACK", color = Leaf, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.3.sp)
                Text(if (isRegister) "A calmer space starts here." else "Your space is waiting.", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(if (isRegister) "Create an account to keep your MINDFUL settings and activity data connected." else "Sign in to access your MINDFUL account.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                if (isRegister) {
                    OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                } else {
                    OutlinedTextField(value = identifier, onValueChange = { identifier = it }, label = { Text("Username or email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    busy = true; message = ""
                    val payload = JSONObject()
                    if (isRegister) {
                        payload.put("username", username.trim())
                        payload.put("email", email.trim())
                    } else payload.put("identifier", identifier.trim())
                    payload.put("password", password)
                    Thread {
                        val result = mindfulRequest("POST", if (isRegister) "/api/register" else "/api/login", payload.toString())
                        Handler(Looper.getMainLooper()).post {
                            busy = false
                            if (result.first in 200..299) {
                                val data = JSONObject(result.second)
                                val newToken = data.optString("token")
                                val user = data.optJSONObject("user")
                                SessionVault.write(context, newToken)
                                token = newToken
                                accountName = user?.optString("username").orEmpty()
                                accountEmail = user?.optString("email").orEmpty()
                                checkedSession = true
                                password = ""
                                message = if (isRegister) "Account created successfully." else "Welcome back."
                            } else {
                                message = try { JSONObject(result.second).optString("error", "Something went wrong.") } catch (_: Exception) { "Could not connect. Please try again." }
                            }
                        }
                    }.start()
                }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(15.dp), colors = ButtonDefaults.buttonColors(containerColor = Leaf)) {
                    Text(if (busy) "Please wait…" else if (isRegister) "Create account" else "Sign in", fontWeight = FontWeight.Bold)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Text(if (isRegister) "Already have an account?  " else "New to MINDFUL?  ", color = Muted, fontSize = 12.sp)
                    Text(if (isRegister) "Sign in" else "Create account", color = Leaf, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { isRegister = !isRegister; message = "" })
                }
            }
            if (message.isNotBlank()) Text(message, color = if (message.contains("success") || message.contains("Welcome")) Leaf else Muted, fontSize = 12.sp)
            InfoTile("Your privacy matters", "Separate accounts", "Each account has its own private records. Never share your password with anyone.")
            Text("Password recovery by email is not active yet. We will add verified email recovery before relying on it.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
        }
        if (busy && token.isNotBlank() && accountName.isBlank()) Text("Checking your secure session…", color = Muted, fontSize = 12.sp)
        Text("MINDFUL CLOUD  ·  Secure connection", color = Muted, fontSize = 10.sp)
    }
}

private fun mindfulRequest(method: String, path: String, payload: String? = null, token: String? = null): Pair<Int, String> {
    if (path !in setOf("/api/me", "/api/logout", "/api/register", "/api/login") || method !in setOf("GET", "POST")) {
        return 0 to """{"error":"Request not allowed."}"""
    }
    if (payload != null && payload.toByteArray(Charsets.UTF_8).size > 65536) {
        return 413 to """{"error":"Request too large."}"""
    }
    var connection: HttpURLConnection? = null
    return try {
        connection = (URL("https://mindful-api.mahehassan69.workers.dev$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10000
            readTimeout = 10000
            useCaches = false
            setRequestProperty("Accept", "application/json")
            if (payload != null) {
                doOutput = true
                setFixedLengthStreamingMode(payload.toByteArray(Charsets.UTF_8).size)
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            if (!token.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $token")
        }
        if (payload != null) connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val response = stream?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > 65536) throw java.io.IOException("Response too large")
                output.write(buffer, 0, count)
            }
            output.toString("UTF-8")
        } ?: ""
        code to response
    } catch (_: Exception) {
        0 to """{"error":"Could not connect. Check your connection and try again."}"""
    } finally {
        connection?.disconnect()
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
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(Color.White).padding(18.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title.uppercase(Locale.getDefault()), color = Leaf, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(value, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
    }
}

@androidx.compose.runtime.Composable
private fun BottomNavigation(selectedTab: String, onSelect: (String) -> Unit) {
    val tabs = listOf("Today" to "⌂", "Trends" to "◷", "Focus" to "◎", "You" to "◌")
    Row(
        Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (label, symbol) ->
            val selected = selectedTab == label
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (selected) Color(0xFFE5F2E9) else Color.Transparent)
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


private object SessionVault {
    private const val KEY_ALIAS = "mindful_session_key"
    private const val PREFS = "mindful_session"

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    fun write(context: Context, value: String) {
        require(value.isNotBlank())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val stored = Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("token", stored).apply()
    }

    fun read(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString("token", null) ?: return ""
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            require(bytes.size > 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
        } catch (_: Exception) {
            clear(context)
            ""
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("token").apply()
    }
}
