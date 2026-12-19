package com.helone.ui

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.helone.core.AgentState
import com.helone.core.AgentUiState
import com.helone.core.HeloneServiceActions
import com.helone.core.HeloneStateStore
import com.helone.core.RideMode
import com.helone.data.AppThemeMode
import com.helone.ui.theme.HeloneTheme

/**
 * Main Material 3 control surface for Helone and entry point for earbud VOICE_COMMAND triggers.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null && handleVoiceCommandIntent(intent, fromOnCreate = true)) {
            return
        }

        enableEdgeToEdge()
        setContent {
            com.helone.data.HeloneSettingsStore.init(this)
            val settings by com.helone.data.HeloneSettingsStore.settings.collectAsState()
            HeloneTheme(themeMode = settings.themeMode) {
                if (!settings.onboardingCompleted) {
                    OnboardingScreen(
                        onFinish = {
                            com.helone.data.HeloneSettingsStore.update(this) {
                                it.copy(onboardingCompleted = true)
                            }
                        }
                    )
                } else {
                    val uiState by HeloneStateStore.uiState.collectAsState()
                    HeloneScreen(
                        uiState = uiState,
                        isAmoled = settings.themeMode == AppThemeMode.AMOLED_BLACK,
                        onToggleService = { start ->
                            if (start) {
                                startForegroundServiceAction(HeloneServiceActions.ACTION_START_RIDE) {
                                    putExtra(HeloneServiceActions.EXTRA_RIDE_MODE, uiState.rideMode.name)
                                }
                            } else if (uiState.isServiceRunning) {
                                startService(serviceIntent(HeloneServiceActions.ACTION_STOP_RIDE))
                            }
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
                        },
                        onTestListen = {
                            startForegroundServiceAction(HeloneServiceActions.ACTION_TEST_LISTEN)
                        },
                        onOpenMaps = {
                            val mapsIntent = packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
                            if (mapsIntent != null) {
                                startActivity(mapsIntent)
                            }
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
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HeloneScreen(
    uiState: AgentUiState,
    isAmoled: Boolean,
    onToggleService: (Boolean) -> Unit,
    onSelectRideMode: (RideMode) -> Unit,
    onTestListen: () -> Unit,
    onOpenMaps: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when (selectedTab) {
                            1 -> "Record Data"
                            2 -> "Pipeline Debug"
                            else -> "Helone"
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Mic, contentDescription = null) },
                    label = { Text("Ride") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
                    label = { Text("Record Data") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Bluetooth, contentDescription = null) },
                    label = { Text("Settings") }
                )
            }
        }
    ) { innerPadding ->
        if (selectedTab == 1) {
            RecordDataScreen(modifier = Modifier.padding(innerPadding))
        } else if (selectedTab == 2) {
            DebugPipelineScreen(modifier = Modifier.padding(innerPadding))
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                RideStatusCard(
                    uiState = uiState,
                    isAmoled = isAmoled,
                    onToggleService = onToggleService
                )

                QuickActionsRow(
                    onTestListen = onTestListen,
                    onMusicMode = { onSelectRideMode(RideMode.EARBUD_TAP_HIFI) },
                    onWakeWordMode = { onSelectRideMode(RideMode.WAKE_WORD_SCO) },
                    onOpenMaps = onOpenMaps
                )

                TriggerModeSelector(
                    selectedMode = uiState.rideMode,
                    onSelectMode = onSelectRideMode
                )

                DeskTestingCard(
                    uiState = uiState,
                    isAmoled = isAmoled,
                    onTestListen = onTestListen
                )

                PermissionChecklist()

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun RideStatusCard(
    uiState: AgentUiState,
    isAmoled: Boolean,
    onToggleService: (Boolean) -> Unit
) {
    val cardModifier = Modifier
        .fillMaxWidth()
        .animateContentSize(spring(dampingRatio = Spring.DampingRatioNoBouncy))
    val cardContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (uiState.isServiceRunning) "Ride Service Active" else "Ride Service Stopped",
                        style = MaterialTheme.typography.titleMedium
                    )
                    AgentStateBadge(agentState = uiState.agentState)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = uiState.isServiceRunning,
                    onCheckedChange = onToggleService
                )
            }

            HorizontalDivider()

            val btSummary = buildString {
                append(if (uiState.btHeadsetConnected) "Headset Connected" else "Headset Disconnected")
                append(" • ")
                append(if (uiState.scoActive) "SCO Active" else uiState.activeInputDevice)
                append(" • ")
                append(uiState.adaptiveStatus)
            }

            StatusSummaryRow(
                icon = if (uiState.btHeadsetConnected) {
                    Icons.Rounded.Bluetooth
                } else {
                    Icons.Rounded.BluetoothDisabled
                },
                text = btSummary,
                tint = if (uiState.btHeadsetConnected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )

            StatusSummaryRow(
                icon = Icons.Rounded.GraphicEq,
                text = uiState.modelStatus,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (isAmoled) {
        OutlinedCard(
            modifier = cardModifier,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.outlinedCardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            cardContent()
        }
    } else {
        ElevatedCard(modifier = cardModifier) {
            cardContent()
        }
    }
}

@Composable
private fun QuickActionsRow(
    onTestListen: () -> Unit,
    onMusicMode: () -> Unit,
    onWakeWordMode: () -> Unit,
    onOpenMaps: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilledTonalButton(onClick = onTestListen) {
            Text("Test Listen")
        }
        FilledTonalButton(onClick = onMusicMode) {
            Text("Music Mode")
        }
        FilledTonalButton(onClick = onWakeWordMode) {
            Text("Wake Word")
        }
        FilledTonalButton(onClick = onOpenMaps) {
            Text("Maps")
        }
    }
}

@Composable
private fun AgentStateBadge(agentState: AgentState) {
    val (label, containerColor, contentColor) = agentStateStyle(agentState)
    Surface(
        shape = CircleShape,
        color = containerColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun agentStateStyle(state: AgentState): Triple<String, Color, Color> = when (state) {
    AgentState.IDLE -> Triple(
        "IDLE",
        MaterialTheme.colorScheme.surfaceVariant,
        MaterialTheme.colorScheme.onSurfaceVariant
    )
    AgentState.LISTENING_WAKE -> Triple(
        "LISTENING WAKE",
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.onPrimaryContainer
    )
    AgentState.CAPTURING_CMD -> Triple(
        "CAPTURING CMD",
        MaterialTheme.colorScheme.tertiaryContainer,
        MaterialTheme.colorScheme.onTertiaryContainer
    )
    AgentState.PROCESSING -> Triple(
        "PROCESSING",
        MaterialTheme.colorScheme.secondaryContainer,
        MaterialTheme.colorScheme.onSecondaryContainer
    )
    AgentState.SPEAKING_TTS -> Triple(
        "SPEAKING TTS",
        MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.colorScheme.onPrimaryContainer
    )
    AgentState.COOLDOWN -> Triple(
        "COOLDOWN",
        MaterialTheme.colorScheme.surfaceVariant,
        MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun StatusSummaryRow(
    icon: ImageVector,
    text: String,
    tint: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TriggerModeSelector(
    selectedMode: RideMode,
    onSelectMode: (RideMode) -> Unit
) {
    val options = listOf(
        RideMode.WAKE_WORD_SCO to "Wake Word",
        RideMode.EARBUD_TAP_HIFI to "Earbud Tap"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Trigger Mode",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (mode, label) ->
                val selected = selectedMode == mode
                SegmentedButton(
                    selected = selected,
                    onClick = { onSelectMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = options.size
                    ),
                    icon = { SegmentedButtonDefaults.Icon(active = selected) },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun DeskTestingCard(
    uiState: AgentUiState,
    isAmoled: Boolean,
    onTestListen: () -> Unit
) {
    var hiddenLogHead by remember { mutableStateOf<String?>(null) }
    val visibleLogs = remember(uiState.logs, hiddenLogHead) {
        val head = hiddenLogHead
        if (head == null) uiState.logs else uiState.logs.takeWhile { it != head }
    }
    val cardModifier = Modifier
        .fillMaxWidth()
        .animateContentSize(spring(dampingRatio = Spring.DampingRatioNoBouncy))
    val cardContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Desk Testing & Live Log",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Verify mic capture & command routing",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                FilledTonalButton(
                    onClick = onTestListen,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test Listen (5s)")
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ReadoutLine(
                        label = "Transcript",
                        value = uiState.lastTranscript.ifBlank { "No command captured yet" }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    ReadoutLine(
                        label = "Last Action",
                        value = uiState.lastAction.ifBlank { "Waiting for command" }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Recent Logs",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (visibleLogs.isNotEmpty()) {
                    TextButton(
                        onClick = { hiddenLogHead = uiState.logs.firstOrNull() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ) {
                if (visibleLogs.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "No events logged yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(visibleLogs) { logEntry ->
                            Text(
                                text = logEntry,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    if (isAmoled) {
        OutlinedCard(
            modifier = cardModifier,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.outlinedCardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            cardContent()
        }
    } else {
        ElevatedCard(modifier = cardModifier) {
            cardContent()
        }
    }
}

@Composable
private fun ReadoutLine(
    label: String,
    value: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
