package com.helone.ui

import android.content.Intent
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.helone.data.AsrBackendType
import com.helone.data.HeloneSettingsStore
import com.helone.pipeline.TriggerHistoryStore
import com.helone.speech.AsrBenchmarkRunner
import com.helone.speech.BenchmarkSummary
import kotlinx.coroutines.launch

@Composable
fun DebugPipelineScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    HeloneSettingsStore.init(context)
    val settings by HeloneSettingsStore.settings.collectAsState()
    val events by TriggerHistoryStore.events.collectAsState()
    val scope = rememberCoroutineScope()
    var benchRunning by remember { mutableStateOf(false) }
    var benchStatus by remember { mutableStateOf("") }
    var benchSummary by remember { mutableStateOf<BenchmarkSummary?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Theme", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        com.helone.data.AppThemeMode.SYSTEM to "System",
                        com.helone.data.AppThemeMode.AMOLED_BLACK to "AMOLED Black",
                        com.helone.data.AppThemeMode.LIGHT_WHITE to "White"
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = {
                                HeloneSettingsStore.update(context) { it.copy(themeMode = mode) }
                            },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Pipeline Settings", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Optional Denoiser (GTCRN/RNNoise)", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.denoiserEnabled,
                        onCheckedChange = { enabled ->
                            HeloneSettingsStore.update(context) { it.copy(denoiserEnabled = enabled) }
                        }
                    )
                }
                Text(
                    text = "HPF: ${settings.hpfCutoffHz.toInt()} Hz • Stage 1 thresh: ${settings.stage1Threshold} • Stage 2 thresh: ${settings.stage2AcceptThreshold}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsrBackendType.entries.forEach { backend ->
                        FilterChip(
                            selected = settings.asrBackend == backend,
                            onClick = {
                                HeloneSettingsStore.update(context) { it.copy(asrBackend = backend) }
                            },
                            label = { Text(backend.name) }
                        )
                    }
                }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Adaptive & Voice Controls", style = MaterialTheme.typography.titleMedium)

                Text(
                    text = "Adaptive Speed Threshold: ${settings.adaptiveSpeedThresholdKmh.toInt()} km/h",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.adaptiveSpeedThresholdKmh.coerceIn(15f, 80f),
                    onValueChange = { value ->
                        HeloneSettingsStore.update(context) {
                            it.copy(adaptiveSpeedThresholdKmh = value)
                        }
                    },
                    valueRange = 15f..80f
                )

                Text(
                    text = "Parked Idle Timeout: ${settings.adaptiveParkedIdleMinutes} min",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.adaptiveParkedIdleMinutes.toFloat().coerceIn(1f, 15f),
                    onValueChange = { value ->
                        HeloneSettingsStore.update(context) {
                            it.copy(adaptiveParkedIdleMinutes = value.toInt())
                        }
                    },
                    valueRange = 1f..15f,
                    steps = 13
                )

                Text(
                    text = "TTS Speech Rate: ${"%.2f".format(settings.ttsSpeechRate)}x",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.ttsSpeechRate.coerceIn(0.8f, 1.4f),
                    onValueChange = { value ->
                        HeloneSettingsStore.update(context) {
                            it.copy(ttsSpeechRate = value)
                        }
                    },
                    valueRange = 0.8f..1.4f
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Spoken Confirmations", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.spokenConfirmations,
                        onCheckedChange = { enabled ->
                            HeloneSettingsStore.update(context) {
                                it.copy(spokenConfirmations = enabled)
                            }
                        }
                    )
                }

                Text(
                    text = "Contact Name Match Sensitivity: ${"%.2f".format(settings.contactMatchThreshold)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.contactMatchThreshold.coerceIn(0.45f, 0.85f),
                    onValueChange = { value ->
                        HeloneSettingsStore.update(context) {
                            it.copy(contactMatchThreshold = value)
                        }
                    },
                    valueRange = 0.45f..0.85f
                )

                Text(
                    text = "Command Timeout: ${settings.commandCaptureTimeoutSec} s",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.commandCaptureTimeoutSec.toFloat().coerceIn(4f, 12f),
                    onValueChange = { value ->
                        HeloneSettingsStore.update(context) {
                            it.copy(commandCaptureTimeoutSec = value.toInt())
                        }
                    },
                    valueRange = 4f..12f,
                    steps = 7
                )

                FilledTonalButton(
                    onClick = {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Exception) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    }
                ) {
                    Text("Open Default Assistant Settings")
                }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Opt-In Features", style = MaterialTheme.typography.titleMedium)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Auto-Read Notifications", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.autoReadNotifications,
                        onCheckedChange = { enabled ->
                            HeloneSettingsStore.update(context) {
                                it.copy(autoReadNotifications = enabled)
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Auto-Start on BT Connect", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.autoStartOnBtConnect,
                        onCheckedChange = { enabled ->
                            HeloneSettingsStore.update(context) {
                                it.copy(autoStartOnBtConnect = enabled)
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Highway Volume Boost", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.highwayVolumeBoost,
                        onCheckedChange = { enabled ->
                            HeloneSettingsStore.update(context) {
                                it.copy(highwayVolumeBoost = enabled)
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Disambiguation Prompts", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.disambiguationPrompts,
                        onCheckedChange = { enabled ->
                            HeloneSettingsStore.update(context) {
                                it.copy(disambiguationPrompts = enabled)
                            }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Spoken Voice (TTS)", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.ttsEnabled,
                        onCheckedChange = { enabled ->
                            HeloneSettingsStore.update(context) {
                                it.copy(ttsEnabled = enabled)
                            }
                        }
                    )
                }
            }
        }

        var pickedContactName by remember { mutableStateOf("") }
        var contactNicknameInput by remember { mutableStateOf("") }
        var shortcutPhraseInput by remember { mutableStateOf("") }
        var shortcutCommandInput by remember { mutableStateOf("") }
        val contactPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickContact()
        ) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.query(
                        uri,
                        arrayOf(ContactsContract.Contacts.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val idx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
                            if (idx >= 0) {
                                pickedContactName = cursor.getString(idx).orEmpty()
                            }
                        }
                    }
                }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Custom Aliases & Saved Places", style = MaterialTheme.typography.titleMedium)

                // 1. Contact Nicknames
                Text("Contact Nicknames", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(onClick = { contactPickerLauncher.launch(null) }) {
                        Text("Pick Contact")
                    }
                    if (pickedContactName.isNotBlank()) {
                        Text(
                            text = pickedContactName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                OutlinedTextField(
                    value = contactNicknameInput,
                    onValueChange = { contactNicknameInput = it },
                    label = { Text("Nickname (e.g. mom, dad, bestie)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FilledTonalButton(
                    onClick = {
                        val nick = contactNicknameInput.trim().lowercase()
                        val target = pickedContactName.trim()
                        if (nick.isNotEmpty() && target.isNotEmpty()) {
                            HeloneSettingsStore.update(context) {
                                it.copy(customContactAliases = it.customContactAliases + (nick to target))
                            }
                            contactNicknameInput = ""
                            pickedContactName = ""
                        }
                    },
                    enabled = pickedContactName.isNotBlank() && contactNicknameInput.isNotBlank()
                ) {
                    Text("Add")
                }
                settings.customContactAliases.forEach { (nick, target) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("\"$nick\" → $target", style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            onClick = {
                                HeloneSettingsStore.update(context) {
                                    it.copy(customContactAliases = it.customContactAliases - nick)
                                }
                            }
                        ) {
                            Text("Remove")
                        }
                    }
                }

                HorizontalDivider()

                // 2. Saved Places (Google Maps)
                Text("Saved Places (Google Maps)", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Google Maps does not share saved addresses with other apps, so saying \"take me to home\" or \"navigate to work\" routes directly through Google Maps' own saved labels.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Home", "Work", "College", "Gym").forEach { label ->
                        val key = label.lowercase()
                        val isSelected = settings.savedPlaces.containsKey(key)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                HeloneSettingsStore.update(context) {
                                    val next = if (isSelected) {
                                        it.savedPlaces - key
                                    } else {
                                        it.savedPlaces + (key to label)
                                    }
                                    it.copy(savedPlaces = next)
                                }
                            },
                            label = { Text(label) }
                        )
                    }
                }

                HorizontalDivider()

                // 3. Command Shortcuts
                Text("Command Shortcuts", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = shortcutPhraseInput,
                    onValueChange = { shortcutPhraseInput = it },
                    label = { Text("When I say") },
                    placeholder = { Text("go home") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = shortcutCommandInput,
                    onValueChange = { shortcutCommandInput = it },
                    label = { Text("Run command") },
                    placeholder = { Text("navigate to home") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FilledTonalButton(
                    onClick = {
                        val phrase = shortcutPhraseInput.trim().lowercase()
                        val cmd = shortcutCommandInput.trim()
                        if (phrase.isNotEmpty() && cmd.isNotEmpty()) {
                            HeloneSettingsStore.update(context) {
                                it.copy(customCommandAliases = it.customCommandAliases + (phrase to cmd))
                            }
                            shortcutPhraseInput = ""
                            shortcutCommandInput = ""
                        }
                    },
                    enabled = shortcutPhraseInput.isNotBlank() && shortcutCommandInput.isNotBlank()
                ) {
                    Text("Add Shortcut")
                }
                settings.customCommandAliases.forEach { (phrase, cmd) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("\"$phrase\" → \"$cmd\"", style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            onClick = {
                                HeloneSettingsStore.update(context) {
                                    it.copy(customCommandAliases = it.customCommandAliases - phrase)
                                }
                            }
                        ) {
                            Text("Remove")
                        }
                    }
                }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("ASR Benchmark (Whisper vs Parakeet)", style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(
                    onClick = {
                        benchRunning = true
                        scope.launch {
                            val runner = AsrBenchmarkRunner(context)
                            val sum = runner.runAll { msg -> benchStatus = msg }
                            benchSummary = sum
                            benchStatus = "CSV: ${sum.csvFile.absolutePath}"
                            benchRunning = false
                        }
                    },
                    enabled = !benchRunning
                ) {
                    Text(if (benchRunning) "Running..." else "Run ASR Benchmark & Export CSV")
                }
                if (benchStatus.isNotEmpty()) {
                    Text(benchStatus, style = MaterialTheme.typography.bodySmall)
                }
                benchSummary?.let { sum ->
                    Text(
                        text = "Files: ${sum.rows.size} | Avg Whisper: ${sum.avgWhisperMs} ms | Avg Parakeet: ${sum.avgParakeetMs} ms",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Last 20 Triggers", style = MaterialTheme.typography.titleMedium)
                if (events.isEmpty()) {
                    Text(
                        text = "No wake triggers recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    events.forEach { ev ->
                        HorizontalDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${ev.timestamp} • ${ev.stage1Phrase}",
                                    fontWeight = FontWeight.Medium,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = if (ev.accepted) "ACCEPTED" else "REJECTED",
                                    color = if (ev.accepted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            Text(
                                text = "S1=${"%.2f".format(ev.stage1Score)} | S2=${"%.2f".format(ev.stage2Score)} | Noise=${"%.4f".format(ev.noiseRms)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (ev.stage2Transcript.isNotBlank()) {
                                Text(
                                    text = "ASR: \"${ev.stage2Transcript}\"",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                text = ev.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Centered app version & developer footer
        val appVersion = remember(context) {
            runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.1.0"
            }.getOrDefault("1.1.0")
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Helone",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Version $appVersion",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "by Akshat Develop",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
