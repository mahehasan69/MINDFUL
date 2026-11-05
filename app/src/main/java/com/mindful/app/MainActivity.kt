package com.mindful.app

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
    private var overlayAllowed by mutableStateOf(false)
    private var overlayEnabled by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshUsage()
        refreshOverlayState()
        setContent {
            MINDFULTheme {
                Surface(Modifier.fillMaxSize(), color = CanvasColor) {
                    MindfulApp(
                        hasUsageAccess = hasUsageAccess,
                        trackedMinutes = trackedMinutes,
                        goalMinutes = goalMinutes,
                        onEnableAccess = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                        onRefresh = { refreshUsage() },
                        onGoalChange = { goalMinutes = it },
                        overlayAllowed = overlayAllowed,
                        overlayEnabled = overlayEnabled,
                        onEnableOverlay = { enableOverlay() },
                        onDisableOverlay = { disableOverlay() }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshUsage()
        refreshOverlayState()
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
    onGoalChange: (Int) -> Unit,
    overlayAllowed: Boolean,
    overlayEnabled: Boolean,
    onEnableOverlay: () -> Unit,
    onDisableOverlay: () -> Unit
) {
    var selectedTab by remember { mutableStateOf("Today") }
    Column(Modifier.fillMaxSize().background(CanvasColor)) {
        Box(Modifier.weight(1f)) {
            when (selectedTab) {
                "Today" -> HomeScreen(hasUsageAccess, trackedMinutes, goalMinutes, onEnableAccess, onRefresh, onGoalChange, overlayAllowed, overlayEnabled, onEnableOverlay, onDisableOverlay)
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
    onGoalChange: (Int) -> Unit,
    overlayAllowed: Boolean,
    overlayEnabled: Boolean,
    onEnableOverlay: () -> Unit,
    onDisableOverlay: () -> Unit
) {
    val progress = (trackedMinutes.toFloat() / goalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)
    val date = SimpleDateFormat("EEEE, d MMM", Locale.getDefault()).format(Date())
    val remaining = (goalMinutes - trackedMinutes).coerceAtLeast(0)
    val dark = Color(0xFF061712)
    val panel = Color(0xFF102820)
    val soft = Color(0xFF9BB9AA)
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0D2921), dark))).verticalScroll(rememberScrollState()).padding(horizontal = 21.dp, vertical = 17.dp),
        verticalArrangement = Arrangement.spacedBy(19.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("MINDFUL", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(date.uppercase(Locale.getDefault()), color = soft, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            }
            Box(Modifier.size(39.dp).clip(CircleShape).border(1.dp, Color(0xFF42695A), CircleShape).background(Color(0xFF17372C)), contentAlignment = Alignment.Center) {
                Text("M", color = Mint, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(30.dp))
                .background(Brush.radialGradient(listOf(Color(0xFF245747), Color(0xFF102B22), Color(0xFF081A15))))
                .border(1.dp, Color(0xFF315849), RoundedCornerShape(30.dp))
                .padding(horizontal = 18.dp, vertical = 17.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("YOUR ATTENTION, IN BALANCE", color = Color(0xFFA5CDB8), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            Canvas(Modifier.fillMaxWidth().height(174.dp)) {
                val cx = size.width / 2f
                val cy = size.height * 0.51f
                drawCircle(Brush.radialGradient(listOf(Color(0x6648D6A0), Color.Transparent), center = androidx.compose.ui.geometry.Offset(cx, cy), radius = 118f), radius = 118f, center = androidx.compose.ui.geometry.Offset(cx, cy))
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
            Text("SOCIAL SCREEN TIME TODAY", color = Color(0xFF9FC8B5), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp)
            if (!hasUsageAccess) {
                Button(onClick = onEnableAccess, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(48.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = dark)) { Text("Connect screen time  →", fontWeight = FontWeight.Bold) }
            } else {
                Text("↻ Refresh usage", color = Mint, fontSize = 11.sp, modifier = Modifier.clickable { onRefresh() }.padding(top = 5.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(panel).border(1.dp, Color(0xFF25483B), RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("DAILY GOAL", color = soft, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(formatGoal(goalMinutes), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Your intention", color = soft, fontSize = 10.sp)
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(panel).border(1.dp, Color(0xFF25483B), RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("FOCUS METER", color = soft, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(if (hasUsageAccess) "${(progress * 100).toInt()}%" else "—", color = Mint, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(if (hasUsageAccess) "of daily limit used" else "Connect to calculate", color = soft, fontSize = 10.sp)
            }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(panel).border(1.dp, Color(0xFF25483B), RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("TIME LEFT", color = soft, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(if (hasUsageAccess) formatDuration(remaining) else "—", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text("until your goal", color = soft, fontSize = 10.sp)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(Color(0xFF102820)).border(1.dp, Color(0xFF315849), RoundedCornerShape(23.dp)).padding(17.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("FLOATING MINDFUL ASSISTANT", color = Mint, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
            Text("See your screen-time counter while using other apps.", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(if (overlayEnabled) "Assistant is enabled. You can turn it off anytime." else if (overlayAllowed) "Overlay permission is ready." else "Allow display over other apps to show the floating counter.", color = Color(0xFF9BB9AA), fontSize = 11.sp)
            Button(onClick = if (overlayEnabled) onDisableOverlay else onEnableOverlay, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF061712))) {
                Text(if (overlayEnabled) "Turn off floating assistant" else if (overlayAllowed) "Start floating assistant" else "Allow floating assistant", fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp)).background(panel).border(1.dp, Color(0xFF25483B), RoundedCornerShape(23.dp)).padding(17.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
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
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (selected) Color(0xFFB5F2D2) else Color(0xFF1B3A2F)).clickable { onGoalChange(value) }.padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                        Text(formatGoal(value), color = if (selected) dark else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Text("A little less scrolling. A little more living.", color = Color(0xFF78998A), fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 7.dp))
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
        Modifier.fillMaxWidth().background(Color(0xFF061712)).border(1.dp, Color(0xFF1D3A2E)).padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (label, symbol) ->
            val selected = selectedTab == label
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (selected) Color(0xFF1C4032) else Color.Transparent)
                    .clickable { onSelect(label) }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(symbol, color = if (selected) Mint else Color(0xFF78998A), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(label, color = if (selected) Mint else Color(0xFF78998A), fontSize = 9.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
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
