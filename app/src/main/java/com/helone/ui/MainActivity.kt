package com.helone.ui

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.helone.core.AgentUiState
import com.helone.core.AgentState
import com.helone.core.HeloneServiceActions
import com.helone.core.HeloneStateStore
import com.helone.core.RideMode
import com.helone.data.HeloneSettingsStore
import com.helone.speech.ModelRegistry
import com.helone.ui.components.HeloneTab
import com.helone.ui.theme.HeloneTheme
import com.helone.ui.theme.JetBrainsMonoFontFamily
import com.helone.ui.theme.LocalHeloneColors

/**
 * Main Tarmac & Brass control surface for Helone and entry point for earbud VOICE_COMMAND triggers.
 */
class MainActivity : ComponentActivity() {

    private var pendingSharedPlace by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null && handleVoiceCommandIntent(intent, fromOnCreate = true)) {
            return
        }
        if (savedInstanceState == null) {
            handleShareIntent(intent)
        }

        enableEdgeToEdge()
        setContent {
            HeloneSettingsStore.init(this)
            val settings by HeloneSettingsStore.settings.collectAsState()
            HeloneTheme(
                themeMode = settings.themeMode,
                accentPalette = settings.accentPalette
            ) {
                if (!settings.onboardingCompleted) {
                    OnboardingScreen(
                        onFinish = {
                            HeloneSettingsStore.update(this) {
                                it.copy(onboardingCompleted = true)
                            }
                        }
                    )
                } else {
                    val uiState by HeloneStateStore.uiState.collectAsState()
                    HeloneScreen(
                        uiState = uiState,
                        onToggleService = { start ->
                            if (start) {
                                startForegroundServiceAction(HeloneServiceActions.ACTION_START_RIDE) {
                                    putExtra(HeloneServiceActions.EXTRA_RIDE_MODE, uiState.rideMode.name)
                                }
                            } else if (uiState.isServiceRunning) {
                                startService(serviceIntent(HeloneServiceActions.ACTION_STOP_RIDE))
                            }
                        },
                        onManualWake = {
                            startForegroundServiceAction(HeloneServiceActions.ACTION_TEST_LISTEN)
                        },
                        onSelectRideMode = { mode ->
                            HeloneStateStore.update { it.copy(rideMode = mode) }
                            if (HeloneStateStore.uiState.value.isServiceRunning) {
                                startService(
                                    serviceIntent(HeloneServiceActions.ACTION_SET_MODE).apply {
                                        putExtra(HeloneServiceActions.EXTRA_RIDE_MODE, mode.name)
                                    }
                                )
                            }
                        }
                    )
                }

                pendingSharedPlace?.let { sharedPlace ->
                    SaveSharedPlaceDialog(
                        sharedPlace = sharedPlace,
                        onDismiss = { pendingSharedPlace = null },
                        onSave = { placeName ->
                            HeloneSettingsStore.update(this@MainActivity) {
                                it.copy(
                                    savedPlaces = HeloneSettingsStore.putSavedPlace(
                                        it.savedPlaces,
                                        placeName,
                                        sharedPlace
                                    )
                                )
                            }
                            pendingSharedPlace = null
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleVoiceCommandIntent(intent, fromOnCreate = false)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type?.startsWith("text/plain") != true) return
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        if (!sharedText.isNullOrBlank()) {
            pendingSharedPlace = extractSharedPlace(sharedText)
        }
    }

    private fun extractSharedPlace(raw: String): String {
        val trimmed = raw.trim()
        val urlMatch = SHARED_URL_REGEX.find(trimmed)
        if (urlMatch != null) {
            val cleaned = urlMatch.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '>', '"', '\'')
            if (cleaned.isNotEmpty()) return cleaned
        }
        return trimmed
    }

    private fun handleVoiceCommandIntent(intent: Intent?, fromOnCreate: Boolean): Boolean {
        if (intent?.action != Intent.ACTION_VOICE_COMMAND) return false

        val wasServiceRunning = HeloneStateStore.uiState.value.isServiceRunning
        startForegroundServiceAction(HeloneServiceActions.ACTION_EARBUD_TRIGGER)

        if (wasServiceRunning) {
            if (fromOnCreate) {
                finish()
                return true
            } else {
                moveTaskToBack(true)
            }
        }
        return false
    }

    private fun startForegroundServiceAction(
        action: String,
        configure: Intent.() -> Unit = {}
    ) {
        val intent = serviceIntent(action).apply(configure)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun serviceIntent(action: String): Intent = Intent(action).apply {
        component = ComponentName(packageName, SERVICE_CLASS_NAME)
    }

    companion object {
        private const val SERVICE_CLASS_NAME = "com.helone.service.VoiceAgentForegroundService"
        private val SHARED_URL_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    }
}

@Composable
private fun HeloneScreen(
    uiState: AgentUiState,
    onToggleService: (Boolean) -> Unit,
    onManualWake: () -> Unit,
    onSelectRideMode: (RideMode) -> Unit
) {
    var selectedTab by remember { mutableStateOf(HeloneTab.RIDE) }
    val settings by HeloneSettingsStore.settings.collectAsState()

    Scaffold(
        containerColor = LocalHeloneColors.current.canvas,
        bottomBar = {
            HeloneTwoTabNavBar(
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it }
            )
        }
    ) { innerPadding ->
        when (selectedTab) {
            HeloneTab.RIDE -> {
                val triggerMode = if (uiState.rideMode == RideMode.EARBUD_TAP_HIFI) {
                    RideTriggerMode.EARBUD_TAP
                } else {
                    RideTriggerMode.WAKE_WORD
                }
                val deviceName = uiState.activeInputDevice.uppercase()
                val routeBadge = when {
                    uiState.btHeadsetConnected && uiState.scoActive -> "$deviceName · SCO"
                    uiState.btHeadsetConnected -> "$deviceName · A2DP"
                    else -> deviceName
                }
                val statusLabel = when (uiState.agentState) {
                    AgentState.LISTENING_WAKE -> "LISTENING"
                    AgentState.CAPTURING_CMD -> "WOKEN · CAPTURING"
                    AgentState.PROCESSING -> "TRANSCRIBING"
                    AgentState.SPEAKING_TTS -> "SPEAKING"
                    AgentState.COOLDOWN -> "COOLDOWN"
                    AgentState.IDLE -> "STANDBY"
                }
                val recent = uiState.logs.take(3).map { entry ->
                    RideCommandLog(
                        command = entry.take(42),
                        timestamp = "",
                        matched = !entry.contains("miss", ignoreCase = true) && !entry.contains("error", ignoreCase = true)
                    )
                }
                var vuLevel by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
                androidx.compose.runtime.LaunchedEffect(uiState.isServiceRunning, uiState.agentState) {
                    if (!uiState.isServiceRunning || uiState.agentState == AgentState.IDLE || uiState.agentState == AgentState.COOLDOWN) {
                        vuLevel = 0f
                        return@LaunchedEffect
                    }
                    var tick = 0f
                    while (true) {
                        val wave = (kotlin.math.sin(tick.toDouble()).toFloat() + 1f) * 0.5f
                        val harmonic = (kotlin.math.sin((tick * 2.3f).toDouble()).toFloat() + 1f) * 0.5f
                        vuLevel = when (uiState.agentState) {
                            AgentState.CAPTURING_CMD, AgentState.SPEAKING_TTS -> 0.40f + 0.55f * (0.6f * wave + 0.4f * harmonic)
                            AgentState.PROCESSING -> 0.28f + 0.34f * wave
                            else -> 0.18f + 0.30f * (0.5f * wave + 0.5f * harmonic)
                        }
                        tick += 0.45f
                        kotlinx.coroutines.delay(65L)
                    }
                }
                val context = androidx.compose.ui.platform.LocalContext.current
                val installedModelIds = remember(settings.activeAsrModelId) {
                    ModelRegistry.getInstalledModelIds(context)
                }
                val resolvedModelId = remember(settings.activeAsrModelId, installedModelIds) {
                    when {
                        settings.activeAsrModelId in installedModelIds -> settings.activeAsrModelId
                        else -> ModelRegistry.pickFallbackModelId(installedModelIds.toList(), excludedId = "")
                    }
                }
                val activeSpec = resolvedModelId?.let { ModelRegistry.getSpec(it) }
                val asrEngineLabel = activeSpec?.shortName ?: "No Model"
                val asrEngineDetail = if (activeSpec == null) {
                    "Tap Settings to download"
                } else {
                    "${settings.wakeMode.name} · ${settings.commandCaptureTimeoutSec}s"
                }

                RideScreen(
                    isRideActive = uiState.isServiceRunning,
                    onToggleRide = { onToggleService(!uiState.isServiceRunning) },
                    modifier = Modifier.padding(innerPadding),
                    speedKmh = 0,
                    speedCapKmh = settings.adaptiveSpeedThresholdKmh.toInt(),
                    audioLevel = vuLevel,
                    statusLabel = statusLabel,
                    audioRouteLabel = routeBadge,
                    isAudioRouteConnected = uiState.btHeadsetConnected,
                    audioRouteDetail = if (uiState.scoActive) "BT SCO 16kHz" else "Hi-Fi A2DP",
                    asrEngineLabel = asrEngineLabel,
                    asrEngineDetail = asrEngineDetail,
                    triggerMode = triggerMode,
                    onSelectTriggerMode = { mode ->
                        onSelectRideMode(
                            if (mode == RideTriggerMode.EARBUD_TAP) RideMode.EARBUD_TAP_HIFI else RideMode.WAKE_WORD_SCO
                        )
                    },
                    onManualWake = onManualWake,
                    recentCommands = recent,
                    liveTranscript = uiState.lastTranscript,
                    isCapturing = uiState.agentState == AgentState.CAPTURING_CMD
                )
            }
            else -> {
                SettingsScreen(modifier = Modifier.padding(innerPadding))
            }
        }
    }
}

@Composable
private fun HeloneTwoTabNavBar(
    selectedTab: HeloneTab,
    onSelectTab: (HeloneTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalHeloneColors.current
    val tabs = remember { listOf(HeloneTab.RIDE, HeloneTab.SETTINGS) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.navBg)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(thickness = 1.dp, color = colors.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val isSelected = tab == selectedTab
                val contentColor = if (isSelected) colors.inkPrimary else colors.inkTertiary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(tab) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top
                ) {
                    Box(
                        modifier = Modifier
                            .width(22.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp))
                            .background(if (isSelected) colors.accent else Color.Transparent)
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (isSelected) colors.accent else colors.inkTertiary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp
                        ),
                        color = contentColor,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun SaveSharedPlaceDialog(
    sharedPlace: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val colors = LocalHeloneColors.current
    var placeName by remember(sharedPlace) { mutableStateOf("") }
    val presets = listOf("Home", "Work", "College")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.inkPrimary,
        textContentColor = colors.inkSecondary,
        title = {
            Text(
                text = "Save Place to HELONE",
                fontWeight = FontWeight.SemiBold,
                color = colors.inkPrimary
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = sharedPlace,
                    fontSize = 12.sp,
                    color = colors.inkSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { preset ->
                        val selected = placeName.equals(preset, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = { placeName = preset },
                            label = { Text(preset, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.accent.copy(alpha = 0.2f),
                                selectedLabelColor = colors.accent,
                                labelColor = colors.inkSecondary
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = placeName,
                    onValueChange = { placeName = it },
                    label = { Text("Place name (e.g. Home, Work)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedLabelColor = colors.accent,
                        unfocusedLabelColor = colors.inkSecondary,
                        focusedTextColor = colors.inkPrimary,
                        unfocusedTextColor = colors.inkPrimary,
                        cursorColor = colors.accent
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = placeName.trim()
                    if (trimmed.isNotEmpty()) {
                        onSave(trimmed)
                    }
                },
                enabled = placeName.isNotBlank()
            ) {
                Text(
                    text = "Save",
                    color = if (placeName.isNotBlank()) colors.accent else colors.inkSecondary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.inkSecondary)
            }
        }
    )
}
