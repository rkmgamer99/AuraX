package com.minx.aurax

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.minx.aurax.data.AuraPreferences
import com.minx.aurax.data.BackgroundTheme
import com.minx.aurax.data.VoicePreset
import com.minx.aurax.engine.ChunkedTtsEngine
import com.minx.aurax.security.GmailOtpSender
import com.minx.aurax.security.VoiceLockManager
import com.minx.aurax.service.AuraVoiceService
import com.minx.aurax.service.FloatingMicService
import com.minx.aurax.ui.AuraAnimatedBackground
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var prefs: AuraPreferences
    private lateinit var ttsEngine: ChunkedTtsEngine
    private lateinit var voiceLockManager: VoiceLockManager

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        Toast.makeText(this, "Permissions updated", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = AuraPreferences(this)
        ttsEngine = ChunkedTtsEngine(this)
        voiceLockManager = VoiceLockManager(prefs)

        requestCorePermissions()

        setContent {
            val auraColorScheme = darkColorScheme(
                primary = Color(0xFF00E5FF),
                secondary = Color(0xFF7C4DFF),
                background = Color(0xFF05070E),
                surface = Color(0xFF0E1322),
                onPrimary = Color(0xFF04060E),
                onBackground = Color.White,
                onSurface = Color.White
            )

            MaterialTheme(colorScheme = auraColorScheme) {
                AuraXRootScreen(
                    prefs = prefs,
                    ttsEngine = ttsEngine,
                    voiceLockManager = voiceLockManager,
                    onRequestPermissions = { requestCorePermissions() },
                    onStartVoiceService = { startVoiceService() },
                    onStopVoiceService = { stopVoiceService() },
                    onToggleFloatingMic = { enabled -> toggleFloatingMic(enabled) },
                    onOpenNotificationAccess = { openNotificationAccessSettings() }
                )
            }
        }
    }

    private fun requestCorePermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_PHONE_STATE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    private fun startVoiceService() {
        val intent = Intent(this, AuraVoiceService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        Toast.makeText(this, "AuraX Voice Service started", Toast.LENGTH_SHORT).show()
    }

    private fun stopVoiceService() {
        val intent = Intent(this, AuraVoiceService::class.java).apply {
            action = AuraVoiceService.ACTION_STOP_SERVICE
        }
        startService(intent)
        Toast.makeText(this, "AuraX Voice Service stopped", Toast.LENGTH_SHORT).show()
    }

    private fun toggleFloatingMic(enabled: Boolean) {
        if (enabled && !Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            Toast.makeText(this, "Floating mic ke liye Overlay permission allow karein", Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(this, FloatingMicService::class.java)
        if (enabled) {
            startService(intent)
        } else {
            stopService(intent)
        }
    }

    private fun openNotificationAccessSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "Settings mein Notification Access kholein", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        ttsEngine.shutdown()
        super.onDestroy()
    }
}

@Composable
private fun AuraXRootScreen(
    prefs: AuraPreferences,
    ttsEngine: ChunkedTtsEngine,
    voiceLockManager: VoiceLockManager,
    onRequestPermissions: () -> Unit,
    onStartVoiceService: () -> Unit,
    onStopVoiceService: () -> Unit,
    onToggleFloatingMic: (Boolean) -> Unit,
    onOpenNotificationAccess: () -> Unit
) {
    var currentTheme by remember { mutableStateOf(prefs.backgroundTheme) }
    var currentVoice by remember { mutableStateOf(prefs.voicePreset) }
    var isUnlocked by remember { mutableStateOf(!prefs.isPinLockEnabled) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("Ready — boliye \"Hey Madam\" ya \"Hey Siri\"") }

    val context = LocalContext.current

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val msg = intent?.getStringExtra(AuraVoiceService.EXTRA_STATUS_MESSAGE)
                if (!msg.isNullOrBlank()) {
                    statusText = msg
                }
            }
        }
        val filter = IntentFilter(AuraVoiceService.ACTION_STATUS_UPDATE)
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AuraAnimatedBackground(theme = currentTheme)

        if (!isUnlocked) {
            PinLockOverlayScreen(
                prefs = prefs,
                voiceLockManager = voiceLockManager,
                onUnlocked = { isUnlocked = true }
            )
        } else {
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    NavigationBar(
                        containerColor = Color(0xCC0A0F1D),
                        contentColor = Color.White
                    ) {
                        val items = listOf(
                            Triple(0, "Home", Icons.Default.Home),
                            Triple(1, "Style", Icons.Default.Palette),
                            Triple(2, "Security", Icons.Default.Lock),
                            Triple(3, "Settings", Icons.Default.Settings)
                        )
                        items.forEach { (index, label, icon) ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color(0xFF00E5FF),
                                    selectedTextColor = Color(0xFF00E5FF),
                                    indicatorColor = Color(0x3300E5FF),
                                    unselectedIconColor = Color(0xFF94A3B8),
                                    unselectedTextColor = Color(0xFF94A3B8)
                                )
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp)
                ) {
                    when (selectedTab) {
                        0 -> HomeTab(
                            prefs = prefs,
                            statusText = statusText,
                            currentVoice = currentVoice,
                            ttsEngine = ttsEngine,
                            onStartVoiceService = onStartVoiceService,
                            onStopVoiceService = onStopVoiceService
                        )
                        1 -> StyleAndVoicesTab(
                            currentTheme = currentTheme,
                            currentVoice = currentVoice,
                            onThemeSelected = { theme ->
                                currentTheme = theme
                                prefs.backgroundTheme = theme
                            },
                            onVoiceSelected = { preset ->
                                currentVoice = preset
                                prefs.voicePreset = preset
                                ttsEngine.applyVoicePreset(preset)
                                ttsEngine.speak("Namaste ${prefs.ownerName}, main ${preset.displayName} hoon.", preset)
                            }
                        )
                        2 -> SecurityTab(
                            prefs = prefs,
                            voiceLockManager = voiceLockManager
                        )
                        3 -> SettingsTab(
                            prefs = prefs,
                            onRequestPermissions = onRequestPermissions,
                            onToggleFloatingMic = onToggleFloatingMic,
                            onOpenNotificationAccess = onOpenNotificationAccess
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTab(
    prefs: AuraPreferences,
    statusText: String,
    currentVoice: VoicePreset,
    ttsEngine: ChunkedTtsEngine,
    onStartVoiceService: () -> Unit,
    onStopVoiceService: () -> Unit
) {
    val context = LocalContext.current
    var commandInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "AuraX",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF00E5FF)
            )
            Text(
                text = "Welcome, ${prefs.ownerName} • Voice: ${currentVoice.displayName}",
                fontSize = 13.sp,
                color = Color(0xFFCBD5E1)
            )
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(132.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF00E5FF), Color(0xFF7C4DFF))
                            )
                        )
                        .border(2.dp, Color(0xFFE0F7FA), CircleShape)
                        .clickable {
                            onStartVoiceService()
                            val trigger = Intent(context, AuraVoiceService::class.java).apply {
                                action = AuraVoiceService.ACTION_TRIGGER_LISTEN
                            }
                            context.startService(trigger)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Listen",
                        tint = Color.White,
                        modifier = Modifier.size(56.dp)
                    )
                }
            }
        }

        item {
            GlassCard {
                Text("Live Status", color = Color(0xFF00E5FF), fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                Text(statusText, color = Color.White, fontSize = 14.sp)
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onStartVoiceService,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF))
                ) {
                    Text("Start Wake-Word", color = Color(0xFF04060E), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onStopVoiceService,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Stop", color = Color.White)
                }
            }
        }

        item {
            GlassCard {
                Text("Type a Command", color = Color(0xFF00E5FF), fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = commandInput,
                        onValueChange = { commandInput = it },
                        placeholder = { Text("e.g. YouTube kholo, Papa ko call karo...") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        colors = darkTextFieldColors()
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            if (commandInput.isNotBlank()) {
                                val intent = Intent(context, AuraVoiceService::class.java).apply {
                                    action = AuraVoiceService.ACTION_PROCESS_TEXT
                                    putExtra(AuraVoiceService.EXTRA_COMMAND_TEXT, commandInput)
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    context.startForegroundService(intent)
                                } else {
                                    context.startService(intent)
                                }
                                commandInput = ""
                            }
                        }
                    ) {
                        Icon(Icons.Default.Send, contentDescription = "Send", tint = Color(0xFF00E5FF))
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = {
                    ttsEngine.speak(
                        "Namaste ${prefs.ownerName}, AuraX bilkul taiyaar hai. Hey Madam ya Hey Siri bol kar command dein.",
                        currentVoice
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Test Voice Output", color = Color(0xFF00E5FF))
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StyleAndVoicesTab(
    currentTheme: BackgroundTheme,
    currentVoice: VoicePreset,
    onThemeSelected: (BackgroundTheme) -> Unit,
    onVoiceSelected: (VoicePreset) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(14.dp))
            Text("3D Animated Backgrounds", color = Color(0xFF00E5FF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        item {
            GlassCard {
                BackgroundTheme.entries.forEach { theme ->
                    val selected = theme == currentTheme
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) Color(0x3300E5FF) else Color.Transparent)
                            .clickable { onThemeSelected(theme) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(theme.displayName, color = Color.White, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        if (selected) {
                            Text("ACTIVE", color = Color(0xFF00E5FF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text("8 Neural-Style Voices", color = Color(0xFF00E5FF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        item {
            GlassCard {
                VoicePreset.entries.forEach { preset ->
                    val selected = preset == currentVoice
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) Color(0x337C4DFF) else Color.Transparent)
                            .clickable { onVoiceSelected(preset) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(preset.displayName, color = Color.White, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        if (selected) {
                            Text("SELECTED", color = Color(0xFF00E5FF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SecurityTab(
    prefs: AuraPreferences,
    voiceLockManager: VoiceLockManager
) {
    val scope = rememberCoroutineScope()
    var pinInput by remember { mutableStateOf(prefs.appPin) }
    var pinEnabled by remember { mutableStateOf(prefs.isPinLockEnabled) }
    var recoveryGmail by remember { mutableStateOf(prefs.recoveryGmail) }
    var senderGmail by remember { mutableStateOf(prefs.senderGmail) }
    var senderAppPassword by remember { mutableStateOf(prefs.senderAppPassword) }
    var voiceStatus by remember {
        mutableStateOf(
            if (prefs.voiceLockEnabled) "Voice lock enrolled & active" else "Voice lock not enrolled yet"
        )
    }
    var otpStatus by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(14.dp))
            Text("Security & Recovery", color = Color(0xFF00E5FF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        item {
            GlassCard {
                Text("6-Digit PIN Lock", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 6 && it.all { ch -> ch.isDigit() }) pinInput = it },
                    label = { Text("Enter 6-digit PIN") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = darkTextFieldColors()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable PIN Lock", color = Color(0xFFCBD5E1))
                    Switch(
                        checked = pinEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && pinInput.length != 6) {
                                otpStatus = "Pehle 6-digit PIN daalein."
                            } else {
                                prefs.appPin = pinInput
                                prefs.isPinLockEnabled = enabled
                                pinEnabled = enabled
                                otpStatus = if (enabled) "6-digit PIN saved & enabled!" else "PIN lock disabled."
                            }
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF00E5FF))
                    )
                }
            }
        }

        item {
            GlassCard {
                Text("5-Second Voice Lock", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(voiceStatus, color = Color(0xFFCBD5E1), fontSize = 13.sp)
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            voiceStatus = "5 second tak apni awaaz bolein..."
                            scope.launch {
                                val res = voiceLockManager.recordAndEnrollVoice(5)
                                voiceStatus = res.message
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C4DFF)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Enroll (5s)", color = Color.White)
                    }
                    OutlinedButton(
                        onClick = {
                            voiceStatus = "3 second tak bol kar verify karein..."
                            scope.launch {
                                val res = voiceLockManager.verifyVoice(3)
                                voiceStatus = res.message
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Verify", color = Color(0xFF00E5FF))
                    }
                }
            }
        }

        item {
            GlassCard {
                Text("Real Gmail OTP Recovery", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = recoveryGmail,
                    onValueChange = {
                        recoveryGmail = it
                        prefs.recoveryGmail = it
                    },
                    label = { Text("Recovery Gmail") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = darkTextFieldColors()
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = senderGmail,
                    onValueChange = {
                        senderGmail = it
                        prefs.senderGmail = it
                    },
                    label = { Text("Sender Gmail (SMTP)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = darkTextFieldColors()
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = senderAppPassword,
                    onValueChange = {
                        senderAppPassword = it
                        prefs.senderAppPassword = it
                    },
                    label = { Text("16-Digit Gmail App Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = darkTextFieldColors()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        otpStatus = "OTP bheja ja raha hai..."
                        scope.launch {
                            val res = GmailOtpSender.sendOtpEmail(prefs, recoveryGmail)
                            otpStatus = res.message
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF))
                ) {
                    Text("Send Test OTP", color = Color(0xFF04060E), fontWeight = FontWeight.Bold)
                }
                if (otpStatus.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(otpStatus, color = Color(0xFF00E5FF), fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsTab(
    prefs: AuraPreferences,
    onRequestPermissions: () -> Unit,
    onToggleFloatingMic: (Boolean) -> Unit,
    onOpenNotificationAccess: () -> Unit
) {
    var ownerName by remember { mutableStateOf(prefs.ownerName) }
    var wakeWordEnabled by remember { mutableStateOf(prefs.wakeWordEnabled) }
    var floatingMicEnabled by remember { mutableStateOf(prefs.floatingMicEnabled) }
    var autoReplyEnabled by remember { mutableStateOf(prefs.autoReplyEnabled) }
    var autoReplyMessage by remember { mutableStateOf(prefs.autoReplyMessage) }
    var silenceBeeps by remember { mutableStateOf(prefs.silenceBeepSounds) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Spacer(modifier = Modifier.height(14.dp))
            Text("AuraX Settings", color = Color(0xFF00E5FF), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        item {
            GlassCard {
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = {
                        ownerName = it
                        prefs.ownerName = it
                    },
                    label = { Text("Owner Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = darkTextFieldColors()
                )
                Spacer(modifier = Modifier.height(10.dp))
                ToggleRow("Wake-Word (Hey Madam / Siri)", wakeWordEnabled) {
                    wakeWordEnabled = it
                    prefs.wakeWordEnabled = it
                }
                ToggleRow("Floating Edge-Snap Mic", floatingMicEnabled) {
                    floatingMicEnabled = it
                    prefs.floatingMicEnabled = it
                    onToggleFloatingMic(it)
                }
                ToggleRow("Silence Beep Sounds", silenceBeeps) {
                    silenceBeeps = it
                    prefs.silenceBeepSounds = it
                }
            }
        }

        item {
            GlassCard {
                ToggleRow("AI Auto-Reply (WA / IG / Discord)", autoReplyEnabled) {
                    autoReplyEnabled = it
                    prefs.autoReplyEnabled = it
                }
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = autoReplyMessage,
                    onValueChange = {
                        autoReplyMessage = it
                        prefs.autoReplyMessage = it
                    },
                    label = { Text("Auto-Reply Message") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = darkTextFieldColors()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenNotificationAccess,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Enable Notification Access", color = Color(0xFF00E5FF))
                }
            }
        }

        item {
            Button(
                onClick = onRequestPermissions,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C4DFF))
            ) {
                Text("Check / Grant All Permissions", color = Color.White)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PinLockOverlayScreen(
    prefs: AuraPreferences,
    voiceLockManager: VoiceLockManager,
    onUnlocked: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var enteredPin by remember { mutableStateOf("") }
    var otpInput by remember { mutableStateOf("") }
    var showOtpMode by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("AuraX locked hai. 6-digit PIN ya Voice se unlock karein.") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassCard {
            Text("AuraX Security Lock", color = Color(0xFF00E5FF), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Text(message, color = Color(0xFFCBD5E1), fontSize = 13.sp)
            Spacer(modifier = Modifier.height(12.dp))

            if (!showOtpMode) {
                OutlinedTextField(
                    value = enteredPin,
                    onValueChange = { if (it.length <= 6 && it.all { ch -> ch.isDigit() }) enteredPin = it },
                    label = { Text("6-Digit PIN") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = darkTextFieldColors()
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (enteredPin == prefs.appPin) {
                            onUnlocked()
                        } else {
                            message = "Galat PIN! Dobara koshish karein."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF))
                ) {
                    Text("Unlock", color = Color(0xFF04060E), fontWeight = FontWeight.Bold)
                }
                if (prefs.voiceLockEnabled) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            message = "3 second tak apni awaaz bolein..."
                            scope.launch {
                                val res = voiceLockManager.verifyVoice(3)
                                if (res.success) {
                                    onUnlocked()
                                } else {
                                    message = res.message
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Unlock with Voice", color = Color(0xFF00E5FF))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        showOtpMode = true
                        message = "Apne Gmail par OTP bhej kar verify karein."
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Forgot PIN? (Gmail OTP)", color = Color.White)
                }
            } else {
                OutlinedTextField(
                    value = otpInput,
                    onValueChange = { if (it.length <= 6 && it.all { ch -> ch.isDigit() }) otpInput = it },
                    label = { Text("Enter Gmail OTP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = darkTextFieldColors()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        scope.launch {
                            val res = GmailOtpSender.sendOtpEmail(prefs)
                            message = res.message
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7C4DFF))
                ) {
                    Text("Send OTP to Gmail", color = Color.White)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (prefs.verifyOtp(otpInput)) {
                            onUnlocked()
                        } else {
                            message = "OTP galat ya expire ho gaya hai."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF))
                ) {
                    Text("Verify OTP & Unlock", color = Color(0xFF04060E), fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showOtpMode = false },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Back to PIN", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun GlassCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0x3300E5FF), RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xBB0C1222))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 14.sp)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF00E5FF))
        )
    }
}

@Composable
private fun darkTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Color(0xFF00E5FF),
    unfocusedBorderColor = Color(0xFF334155),
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    cursorColor = Color(0xFF00E5FF),
    focusedLabelColor = Color(0xFF00E5FF),
    unfocusedLabelColor = Color(0xFF94A3B8)
)
