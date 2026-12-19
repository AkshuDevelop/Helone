package com.helone.ui

import android.content.Intent
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.helone.data.AppThemeMode
import com.helone.data.AsrBackendType
import com.helone.data.HeloneSettingsStore
import com.helone.pipeline.TriggerHistoryStore
import com.helone.speech.AsrBenchmarkRunner
import com.helone.speech.BenchmarkSummary
import kotlinx.coroutines.launch

@Composable
private fun AccordionCard(
    title: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    isAmoled: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    val border = if (isAmoled) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            ),
        border = border,
        colors = CardDefaults.elevatedCardColors(),
        elevation = CardDefaults.elevatedCardElevation()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content
                )
            }
        }
    }
}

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

    val isAmoled = settings.themeMode == AppThemeMode.AMOLED_BLACK

    var expandAppearance by remember { mutableStateOf(true) }
    var expandAdaptive by remember { mutableStateOf(true) }
    var expandPipeline by remember { mutableStateOf(false) }
    var expandContacts by remember { mutableStateOf(false) }
    var expandDiagnostics by remember { mutableStateOf(false) }

    var pickedContactName by remember { mutableStateOf("") }
    var contactNicknameInput by remember { mutableStateOf("") }
    var shortcutPhraseInput by remember { mutableStateOf("") }
    var shortcutCommandInput by remember { mutableStateOf("") }
    var homeAddressInput by remember(settings.savedPlaces) {
        mutableStateOf(
            HeloneSettingsStore.findSavedPlace(settings.savedPlaces, "home")
                ?.takeUnless { it.equals("home", ignoreCase = true) }
                .orEmpty()
        )
    }
    var collegeAddressInput by remember(settings.savedPlaces) {
        mutableStateOf(
            HeloneSettingsStore.findSavedPlace(settings.savedPlaces, "college")
                ?.takeUnless { it.equals("college", ignoreCase = true) }
                .orEmpty()
        )
    }
    var placeChipHint by remember { mutableStateOf<String?>(null) }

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

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // a) Appearance
        AccordionCard(
            title = "Appearance",
            icon = Icons.Rounded.Palette,
            expanded = expandAppearance,
            onToggle = { expandAppearance = !expandAppearance },
            isAmoled = isAmoled
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    AppThemeMode.SYSTEM to "System",
                    AppThemeMode.AMOLED_BLACK to "AMOLED Black",
                    AppThemeMode.LIGHT_WHITE to "White"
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

        // b) Adaptive & Voice Controls
        AccordionCard(
            title = "Adaptive & Voice Controls",
            icon = Icons.Rounded.Tune,
            expanded = expandAdaptive,
            onToggle = { expandAdaptive = !expandAdaptive },
            isAmoled = isAmoled
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto Control", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        text = if (settings.autoControlEnabled) "Helone manages thresholds automatically." else "Manual tuning enabled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.autoControlEnabled,
                    onCheckedChange = { enabled ->
                        HeloneSettingsStore.update(context) { it.copy(autoControlEnabled = enabled) }
                    }
                )
            }

            val manualEnabled = !settings.autoControlEnabled
            val sliderLabelColor = if (manualEnabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            }

            Text(
                text = "Adaptive Speed Threshold: ${settings.adaptiveSpeedThresholdKmh.toInt()} km/h",
                style = MaterialTheme.typography.bodyMedium,
                color = sliderLabelColor
            )
            Slider(
                value = settings.adaptiveSpeedThresholdKmh.coerceIn(15f, 80f),
                enabled = manualEnabled,
                onValueChange = { value ->
                    HeloneSettingsStore.update(context) { it.copy(adaptiveSpeedThresholdKmh = value) }
                },
                valueRange = 15f..80f
            )

            Text(
                text = "Parked Idle Timeout: ${settings.adaptiveParkedIdleMinutes} min",
                style = MaterialTheme.typography.bodyMedium,
                color = sliderLabelColor
            )
            Slider(
                value = settings.adaptiveParkedIdleMinutes.toFloat().coerceIn(1f, 15f),
                enabled = manualEnabled,
                onValueChange = { value ->
                    HeloneSettingsStore.update(context) { it.copy(adaptiveParkedIdleMinutes = value.toInt()) }
                },
                valueRange = 1f..15f,
                steps = 13
            )

            Text(
                text = "TTS Speech Rate: ${"%.2f".format(settings.ttsSpeechRate)}x",
                style = MaterialTheme.typography.bodyMedium,
                color = sliderLabelColor
            )
            Slider(
                value = settings.ttsSpeechRate.coerceIn(0.8f, 1.4f),
                enabled = manualEnabled,
                onValueChange = { value ->
                    HeloneSettingsStore.update(context) { it.copy(ttsSpeechRate = value) }
                },
                valueRange = 0.8f..1.4f
            )

            Text(
                text = "Contact Name Match Sensitivity: ${"%.2f".format(settings.contactMatchThreshold)}",
                style = MaterialTheme.typography.bodyMedium,
                color = sliderLabelColor
            )
            Slider(
                value = settings.contactMatchThreshold.coerceIn(0.45f, 0.85f),
                enabled = manualEnabled,
                onValueChange = { value ->
                    HeloneSettingsStore.update(context) { it.copy(contactMatchThreshold = value) }
                },
                valueRange = 0.45f..0.85f
            )

            Text(
                text = "Command Timeout: ${settings.commandCaptureTimeoutSec} s",
                style = MaterialTheme.typography.bodyMedium,
                color = sliderLabelColor
            )
            Slider(
                value = settings.commandCaptureTimeoutSec.toFloat().coerceIn(4f, 12f),
                enabled = manualEnabled,
                onValueChange = { value ->
                    HeloneSettingsStore.update(context) { it.copy(commandCaptureTimeoutSec = value.toInt()) }
                },
                valueRange = 4f..12f,
                steps = 7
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
                        HeloneSettingsStore.update(context) { it.copy(spokenConfirmations = enabled) }
                    }
                )
            }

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

        // c) Voice & Audio Pipeline
        AccordionCard(
            title = "Voice & Audio Pipeline",
            icon = Icons.Rounded.GraphicEq,
            expanded = expandPipeline,
            onToggle = { expandPipeline = !expandPipeline },
            isAmoled = isAmoled
        ) {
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

            HorizontalDivider()
            Text("Opt-In Features", style = MaterialTheme.typography.titleSmall)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Auto-Read Notifications", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = settings.autoReadNotifications,
                    onCheckedChange = { enabled ->
                        HeloneSettingsStore.update(context) { it.copy(autoReadNotifications = enabled) }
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
                        HeloneSettingsStore.update(context) { it.copy(autoStartOnBtConnect = enabled) }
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
                        HeloneSettingsStore.update(context) { it.copy(highwayVolumeBoost = enabled) }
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
                        HeloneSettingsStore.update(context) { it.copy(disambiguationPrompts = enabled) }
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
                        HeloneSettingsStore.update(context) { it.copy(ttsEnabled = enabled) }
                    }
                )
            }
        }

        // d) Contacts, Places & Shortcuts
        AccordionCard(
            title = "Contacts, Places & Shortcuts",
            icon = Icons.Rounded.Contacts,
            expanded = expandContacts,
            onToggle = { expandContacts = !expandContacts },
            isAmoled = isAmoled
        ) {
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

            Text("Saved Places (Google Maps)", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "Google Maps does not share saved addresses with other apps. Add an address or Maps link below, or share a place from Google Maps to Helone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Home", "Work", "College", "Gym").forEach { label ->
                    val key = label.lowercase()
                    val existingValue = HeloneSettingsStore.findSavedPlace(settings.savedPlaces, key)
                    val hasRealPlace = existingValue != null && !existingValue.equals(label, ignoreCase = true)
                    FilterChip(
                        selected = hasRealPlace,
                        onClick = {
                            if (hasRealPlace) {
                                HeloneSettingsStore.update(context) {
                                    it.copy(
                                        savedPlaces = HeloneSettingsStore.removeSavedPlace(
                                            it.savedPlaces,
                                            key
                                        )
                                    )
                                }
                                placeChipHint = "$label removed."
                            } else {
                                placeChipHint = if (existingValue != null) {
                                    "\"$label\" has no address yet. Enter an address/URL below or share from Google Maps."
                                } else {
                                    "To save $label, share a location from Google Maps or add its address/URL in Settings → Saved Places."
                                }
                            }
                        },
                        label = { Text(label) }
                    )
                }
            }
            placeChipHint?.let { hint ->
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            OutlinedTextField(
                value = homeAddressInput,
                onValueChange = { homeAddressInput = it },
                label = { Text("Home Address (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = collegeAddressInput,
                onValueChange = { collegeAddressInput = it },
                label = { Text("College/Work Address (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            FilledTonalButton(
                onClick = {
                    HeloneSettingsStore.update(context) {
                        var updated = it.savedPlaces
                        val home = homeAddressInput.trim()
                        val college = collegeAddressInput.trim()
                        updated = if (home.isNotEmpty()) {
                            HeloneSettingsStore.putSavedPlace(updated, "home", home)
                        } else {
                            HeloneSettingsStore.removeSavedPlace(updated, "home")
                        }
                        updated = if (college.isNotEmpty()) {
                            HeloneSettingsStore.putSavedPlace(updated, "college", college)
                        } else {
                            HeloneSettingsStore.removeSavedPlace(updated, "college")
                        }
                        it.copy(savedPlaces = updated)
                    }
                    placeChipHint = null
                }
            ) {
                Text("Save Addresses")
            }

            HorizontalDivider()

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

        // e) Advanced & Diagnostics
        AccordionCard(
            title = "Advanced & Diagnostics",
            icon = Icons.Rounded.Build,
            expanded = expandDiagnostics,
            onToggle = { expandDiagnostics = !expandDiagnostics },
            isAmoled = isAmoled
        ) {
            Text("ASR Benchmark (Whisper vs Parakeet)", style = MaterialTheme.typography.titleSmall)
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
            Text(
                text = "Scores Whisper and Parakeet on your saved clips and exports a CSV of accuracy and latency (different from Export Dataset, which exports raw audio).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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

            HorizontalDivider()

            Text("KWS Model", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "KWS (Keyword Spotting) is a tiny ~3 MB always-on trigger listener so large Whisper/Parakeet models only run after wake. It is optional in VAD_ASR and Earbud Tap modes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            Text("Last 20 Triggers", style = MaterialTheme.typography.titleSmall)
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
            HorizontalDivider()

            OutlinedButton(
                onClick = {
                    HeloneSettingsStore.update(context) { it.copy(onboardingCompleted = false) }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Replay Intro & Setup")
            }
        }

        Text(
            text = "by AkshuDevelop",
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
