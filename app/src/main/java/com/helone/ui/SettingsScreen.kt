package com.helone.ui

import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.Button
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.alpha
import com.helone.actions.SystemControlAction
import com.helone.pipeline.TriggerHistoryStore
import com.helone.speech.AsrBenchmarkRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.helone.data.AccentPalette
import com.helone.data.AppThemeMode
import com.helone.data.HeloneSettings
import com.helone.data.HeloneSettingsStore
import com.helone.speech.ModelDownloadManager
import com.helone.speech.ModelRegistry
import com.helone.ui.components.HeloneCard
import com.helone.ui.components.HeloneChevronRow
import com.helone.ui.components.HeloneFlushCard
import com.helone.ui.components.HeloneMiniSegment
import com.helone.ui.components.MachinedFaderSlider
import com.helone.ui.components.TactileToggle
import com.helone.ui.theme.InterFontFamily
import com.helone.ui.theme.JetBrainsMonoFontFamily
import com.helone.ui.theme.LocalHeloneColors
import com.helone.ui.theme.swatchColor
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsSheet {
    ASR_MODEL_MANAGER,
    ASR_MODEL_INFO,
    CONTACT_NICKNAMES,
    SAVED_PLACES,
    COMMAND_SHORTCUTS,
    VOICE_FEATURES,
    ADVANCED_DIAGNOSTICS
}

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    HeloneSettingsStore.init(context)
    val settings by HeloneSettingsStore.settings.collectAsState()
    val colors = LocalHeloneColors.current

    val modelDownloadManager = remember(context) {
        ModelDownloadManager(context.applicationContext)
    }
    val installedModelIds by modelDownloadManager.installedModelIds.collectAsState()
    val activeModelSpec = remember(settings.activeAsrModelId, installedModelIds) {
        ModelRegistry.getSpec(settings.activeAsrModelId)
            ?.takeIf { it.id in installedModelIds }
            ?: ModelRegistry.pickFallbackModelId(installedModelIds.toList(), excludedId = "")
                ?.let { ModelRegistry.getSpec(it) }
    }

    var activeSheet by remember { mutableStateOf<SettingsSheet?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        // Top bar (56.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = "Settings",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = colors.inkPrimary
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card 1: Appearance + Accent Color
            item {
                HeloneFlushCard {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Appearance",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 15.sp,
                                color = colors.inkPrimary
                            )
                            HeloneMiniSegment(
                                options = listOf(
                                    AppThemeMode.SYSTEM,
                                    AppThemeMode.AMOLED_BLACK,
                                    AppThemeMode.LIGHT_WHITE
                                ),
                                selected = settings.themeMode,
                                onSelect = { mode ->
                                    HeloneSettingsStore.update(context) { it.copy(themeMode = mode) }
                                },
                                label = { mode ->
                                    when (mode) {
                                        AppThemeMode.SYSTEM -> "System"
                                        AppThemeMode.AMOLED_BLACK -> "Dark"
                                        AppThemeMode.LIGHT_WHITE -> "Light"
                                    }
                                }
                            )
                        }

                        HorizontalDivider(thickness = 1.dp, color = colors.border)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Accent Color",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 15.sp,
                                color = colors.inkPrimary
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AccentPalette.entries.forEach { palette ->
                                    val selected = settings.accentPalette == palette
                                    val swatch = palette.swatchColor(colors.isDark)
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .aspectRatio(1f)
                                            .clip(CircleShape)
                                            .then(
                                                if (selected) {
                                                    Modifier
                                                        .border(2.dp, colors.inkPrimary, CircleShape)
                                                        .padding(3.dp)
                                                        .background(colors.surface, CircleShape)
                                                } else {
                                                    Modifier.padding(3.dp)
                                                }
                                            )
                                            .clickable(role = Role.RadioButton) {
                                                HeloneSettingsStore.update(context) {
                                                    it.copy(accentPalette = palette)
                                                }
                                            }
                                            .semantics {
                                                contentDescription = "${palette.name} accent"
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .aspectRatio(1f)
                                                .clip(CircleShape)
                                                .background(swatch, CircleShape)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Card 2: ASR Engine + Auto Control + Denoiser
            item {
                HeloneFlushCard {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .clickable {
                                    modelDownloadManager.refreshInstalledState()
                                    activeSheet = SettingsSheet.ASR_MODEL_MANAGER
                                }
                                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "ASR Speech Models",
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.sp,
                                    color = colors.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (activeModelSpec != null) {
                                        "${activeModelSpec.displayName} · ${activeModelSpec.approxSizeMb} MB"
                                    } else {
                                        "No model installed — tap to download"
                                    },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = if (activeModelSpec != null) colors.inkSecondary else colors.statusWarn,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { activeSheet = SettingsSheet.ASR_MODEL_INFO },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = "Which model should I use?",
                                    tint = colors.inkSecondary
                                )
                            }
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = colors.inkTertiary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        HorizontalDivider(thickness = 1.dp, color = colors.border)

                        ToggleSettingRow(
                            title = "Auto Control",
                            checked = settings.autoControlEnabled,
                            onCheckedChange = { checked ->
                                HeloneSettingsStore.update(context) {
                                    it.copy(autoControlEnabled = checked)
                                }
                            }
                        )

                        HorizontalDivider(thickness = 1.dp, color = colors.border)

                        ToggleSettingRow(
                            title = "RNNoise / GTCRN Denoiser",
                            checked = settings.denoiserEnabled,
                            onCheckedChange = { checked ->
                                HeloneSettingsStore.update(context) {
                                    it.copy(denoiserEnabled = checked)
                                }
                            }
                        )
                    }
                }
            }

            // Card 3: 5 MachinedFaderSlider rows with hairline dividers
            item {
                val fadersEnabled = !settings.autoControlEnabled
                HeloneCard(contentPadding = PaddingValues(0.dp)) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (!fadersEnabled) {
                            Text(
                                text = "Auto Control is managing thresholds",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = colors.inkSecondary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                            HorizontalDivider(thickness = 1.dp, color = colors.border)
                        }
                        FaderSettingRow(
                            title = "Adaptive Speed Threshold",
                            valueText = "${settings.adaptiveSpeedThresholdKmh.roundToInt()} km/h",
                            value = settings.adaptiveSpeedThresholdKmh,
                            valueRange = 15f..80f,
                            enabled = fadersEnabled,
                            onValueChange = { v ->
                                HeloneSettingsStore.update(context) {
                                    it.copy(adaptiveSpeedThresholdKmh = v.roundToInt().toFloat())
                                }
                            }
                        )

                        HorizontalDivider(thickness = 1.dp, color = colors.border)

                        FaderSettingRow(
                            title = "Parked Idle Timeout",
                            valueText = "${settings.adaptiveParkedIdleMinutes} min",
                            value = settings.adaptiveParkedIdleMinutes.toFloat(),
                            valueRange = 1f..15f,
                            steps = 13,
                            enabled = fadersEnabled,
                            onValueChange = { v ->
                                HeloneSettingsStore.update(context) {
                                    it.copy(adaptiveParkedIdleMinutes = v.roundToInt().coerceIn(1, 15))
                                }
                            }
                        )

                        HorizontalDivider(thickness = 1.dp, color = colors.border)

                        FaderSettingRow(
                            title = "TTS Speech Rate",
                            valueText = String.format(Locale.US, "%.1fx", settings.ttsSpeechRate),
                            value = settings.ttsSpeechRate,
                            valueRange = 0.8f..1.4f,
                            enabled = fadersEnabled,
                            onValueChange = { v ->
                                val snapped = (v * 10f).roundToInt() / 10f
                                HeloneSettingsStore.update(context) {
                                    it.copy(ttsSpeechRate = snapped.coerceIn(0.8f, 1.4f))
                                }
                            }
                        )

                        HorizontalDivider(thickness = 1.dp, color = colors.border)

                        FaderSettingRow(
                            title = "Contact Match Sensitivity",
                            valueText = "${(settings.contactMatchThreshold * 100).roundToInt()}%",
                            value = settings.contactMatchThreshold,
                            valueRange = 0.45f..0.85f,
                            enabled = fadersEnabled,
                            onValueChange = { v ->
                                val snapped = (v * 100f).roundToInt() / 100f
                                HeloneSettingsStore.update(context) {
                                    it.copy(contactMatchThreshold = snapped.coerceIn(0.45f, 0.85f))
                                }
                            }
                        )

                        HorizontalDivider(thickness = 1.dp, color = colors.border)

                        FaderSettingRow(
                            title = "Command Window",
                            valueText = "${settings.commandCaptureTimeoutSec} s",
                            value = settings.commandCaptureTimeoutSec.toFloat(),
                            valueRange = 4f..12f,
                            steps = 7,
                            enabled = fadersEnabled,
                            onValueChange = { v ->
                                HeloneSettingsStore.update(context) {
                                    it.copy(commandCaptureTimeoutSec = v.roundToInt().coerceIn(4, 12))
                                }
                            }
                        )
                    }
                }
            }

            // Card 4: 5 HeloneChevronRow items (54.dp)
            item {
                HeloneFlushCard {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HeloneChevronRow(
                            title = "Contact Nicknames",
                            value = settings.customContactAliases.size.toString(),
                            onClick = { activeSheet = SettingsSheet.CONTACT_NICKNAMES },
                            modifier = Modifier.heightIn(min = 54.dp),
                            showDivider = true
                        )
                        HeloneChevronRow(
                            title = "Saved Places",
                            value = settings.savedPlaces.size.toString(),
                            onClick = { activeSheet = SettingsSheet.SAVED_PLACES },
                            modifier = Modifier.heightIn(min = 54.dp),
                            showDivider = true
                        )
                        HeloneChevronRow(
                            title = "Command Shortcuts",
                            value = settings.customCommandAliases.size.toString(),
                            onClick = { activeSheet = SettingsSheet.COMMAND_SHORTCUTS },
                            modifier = Modifier.heightIn(min = 54.dp),
                            showDivider = true
                        )
                        HeloneChevronRow(
                            title = "Voice & Opt-In Features",
                            onClick = { activeSheet = SettingsSheet.VOICE_FEATURES },
                            modifier = Modifier.heightIn(min = 54.dp),
                            showDivider = true
                        )
                        HeloneChevronRow(
                            title = "Advanced & Diagnostics",
                            onClick = { activeSheet = SettingsSheet.ADVANCED_DIAGNOSTICS },
                            modifier = Modifier.heightIn(min = 54.dp),
                            showDivider = false
                        )
                    }
                }
            }

            // Footer
            item {
                Text(
                    text = "by AkshuDevelop",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.sp,
                    color = colors.inkTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                )
            }
        }
    }

    when (activeSheet) {
        SettingsSheet.ASR_MODEL_MANAGER -> {
            AsrModelManagerSheet(
                manager = modelDownloadManager,
                activeModelId = settings.activeAsrModelId,
                onSelectModel = { modelId ->
                    HeloneSettingsStore.update(context) {
                        it.copy(activeAsrModelId = modelId)
                    }
                },
                onDismiss = { activeSheet = null }
            )
        }
        SettingsSheet.ASR_MODEL_INFO -> {
            AsrModelInfoSheet(
                onDismiss = { activeSheet = null }
            )
        }
        SettingsSheet.CONTACT_NICKNAMES -> {
            KeyValueEditorDialog(
                title = "Contact Nicknames",
                keyLabel = "Nickname (e.g. Mom)",
                valueLabel = "Contact Name",
                entries = settings.customContactAliases,
                supportContactPicker = true,
                onAdd = { k, v ->
                    HeloneSettingsStore.update(context) {
                        it.copy(customContactAliases = it.customContactAliases + (k to v))
                    }
                },
                onRemove = { k ->
                    HeloneSettingsStore.update(context) {
                        it.copy(customContactAliases = it.customContactAliases - k)
                    }
                },
                onDismiss = { activeSheet = null }
            )
        }
        SettingsSheet.SAVED_PLACES -> {
            SavedPlacesDialog(
                entries = settings.savedPlaces,
                onSave = { k, v ->
                    HeloneSettingsStore.update(context) {
                        it.copy(savedPlaces = HeloneSettingsStore.putSavedPlace(it.savedPlaces, k, v))
                    }
                },
                onRemove = { k ->
                    HeloneSettingsStore.update(context) {
                        it.copy(savedPlaces = HeloneSettingsStore.removeSavedPlace(it.savedPlaces, k))
                    }
                },
                onDismiss = { activeSheet = null }
            )
        }
        SettingsSheet.COMMAND_SHORTCUTS -> {
            KeyValueEditorDialog(
                title = "Command Shortcuts",
                keyLabel = "Spoken Phrase",
                valueLabel = "Target Command",
                entries = settings.customCommandAliases,
                supportContactPicker = false,
                onAdd = { k, v ->
                    HeloneSettingsStore.update(context) {
                        it.copy(customCommandAliases = it.customCommandAliases + (k to v))
                    }
                },
                onRemove = { k ->
                    HeloneSettingsStore.update(context) {
                        it.copy(customCommandAliases = it.customCommandAliases - k)
                    }
                },
                onDismiss = { activeSheet = null }
            )
        }
        SettingsSheet.VOICE_FEATURES -> {
            VoiceFeaturesDialog(
                settings = settings,
                onUpdate = { transform -> HeloneSettingsStore.update(context, transform) },
                onDismiss = { activeSheet = null }
            )
        }
        SettingsSheet.ADVANCED_DIAGNOSTICS -> {
            AdvancedDiagnosticsDialog(
                onDismiss = { activeSheet = null }
            )
        }
        null -> Unit
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalHeloneColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp,
            color = colors.inkPrimary
        )
        TactileToggle(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun FaderSettingRow(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    steps: Int = 0,
    enabled: Boolean = true
) {
    val colors = LocalHeloneColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .alpha(if (enabled) 1f else 0.42f),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = colors.inkPrimary
            )
            Text(
                text = valueText,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = colors.accent
            )
        }
        MachinedFaderSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled
        )
    }
}

@Composable
private fun TarmacDialogShell(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = LocalHeloneColors.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(16.dp),
            color = colors.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.border)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = colors.inkPrimary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = colors.inkSecondary
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                content()
            }
        }
    }
}

@Composable
private fun KeyValueEditorDialog(
    title: String,
    keyLabel: String,
    valueLabel: String,
    entries: Map<String, String>,
    supportContactPicker: Boolean,
    onAdd: (String, String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalHeloneColors.current
    var keyInput by remember { mutableStateOf("") }
    var valueInput by remember { mutableStateOf("") }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        context.contentResolver.query(
            uri,
            arrayOf(ContactsContract.Contacts.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0)
                if (!name.isNullOrBlank()) {
                    valueInput = name
                }
            }
        }
    }

    TarmacDialogShell(title = title, onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                label = { Text(keyLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = valueInput,
                onValueChange = { valueInput = it },
                label = { Text(valueLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (supportContactPicker) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(
                                Intent.ACTION_PICK,
                                ContactsContract.Contacts.CONTENT_URI
                            )
                            contactPickerLauncher.launch(intent)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Pick Contact")
                    }
                }
                OutlinedButton(
                    onClick = {
                        val k = keyInput.trim()
                        val v = valueInput.trim()
                        if (k.isNotEmpty() && v.isNotEmpty()) {
                            onAdd(k, v)
                            keyInput = ""
                            valueInput = ""
                        }
                    },
                    enabled = keyInput.isNotBlank() && valueInput.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Add")
                }
            }

            if (entries.isEmpty()) {
                Text(
                    text = "No entries saved yet.",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                entries.forEach { (k, v) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = k,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = colors.inkPrimary
                            )
                            Text(
                                text = v,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = colors.inkSecondary
                            )
                        }
                        IconButton(onClick = { onRemove(k) }) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Remove $k",
                                tint = colors.inkSecondary
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Done")
                }
            }
        }
    }
}

@Composable
private fun VoiceFeaturesDialog(
    settings: HeloneSettings,
    onUpdate: ((HeloneSettings) -> HeloneSettings) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalHeloneColors.current
    TarmacDialogShell(title = "Voice & Opt-In Features", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
        ) {
            ToggleSettingRow(
                title = "TTS Voice Feedback",
                checked = settings.ttsEnabled,
                onCheckedChange = { v -> onUpdate { it.copy(ttsEnabled = v) } }
            )
            HorizontalDivider(thickness = 1.dp, color = colors.border)
            ToggleSettingRow(
                title = "Spoken Confirmations",
                checked = settings.spokenConfirmations,
                onCheckedChange = { v -> onUpdate { it.copy(spokenConfirmations = v) } }
            )
            HorizontalDivider(thickness = 1.dp, color = colors.border)
            ToggleSettingRow(
                title = "Highway Volume Boost",
                checked = settings.highwayVolumeBoost,
                onCheckedChange = { v -> onUpdate { it.copy(highwayVolumeBoost = v) } }
            )
            HorizontalDivider(thickness = 1.dp, color = colors.border)
            ToggleSettingRow(
                title = "Disambiguation Prompts",
                checked = settings.disambiguationPrompts,
                onCheckedChange = { v -> onUpdate { it.copy(disambiguationPrompts = v) } }
            )
            HorizontalDivider(thickness = 1.dp, color = colors.border)
            ToggleSettingRow(
                title = "Auto-Read Notifications",
                checked = settings.autoReadNotifications,
                onCheckedChange = { v -> onUpdate { it.copy(autoReadNotifications = v) } }
            )
            HorizontalDivider(thickness = 1.dp, color = colors.border)
            ToggleSettingRow(
                title = "Auto-Start on Bluetooth",
                checked = settings.autoStartOnBtConnect,
                onCheckedChange = { v -> onUpdate { it.copy(autoStartOnBtConnect = v) } }
            )
            HorizontalDivider(thickness = 1.dp, color = colors.border)
            ToggleSettingRow(
                title = "Always Keep Bluetooth SCO",
                checked = settings.voiceAlwaysSco,
                onCheckedChange = { v -> onUpdate { it.copy(voiceAlwaysSco = v) } }
            )
            HorizontalDivider(thickness = 1.dp, color = colors.border)
            ToggleSettingRow(
                title = "Save Ride Audio Clips",
                checked = settings.saveRideAudioClips,
                onCheckedChange = { v -> onUpdate { it.copy(saveRideAudioClips = v) } }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Done")
                }
            }
        }
    }
}

@Composable
private fun AdvancedDiagnosticsDialog(
    onDismiss: () -> Unit
) {
    val colors = LocalHeloneColors.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(16.dp),
            color = colors.canvas,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.border)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Advanced & Diagnostics",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = colors.inkPrimary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = colors.inkSecondary
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val triggerEvents by TriggerHistoryStore.events.collectAsState()
                var benchRunning by remember { mutableStateOf(false) }
                var benchStatus by remember { mutableStateOf("") }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                benchRunning = true
                                scope.launch {
                                    val runner = AsrBenchmarkRunner(context)
                                    val sum = runner.runAll { msg -> benchStatus = msg }
                                    benchStatus = "CSV: ${sum.csvFile.absolutePath} (${sum.rows.size} files)"
                                    benchRunning = false
                                }
                            },
                            enabled = !benchRunning,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (benchRunning) "Running Benchmark..." else "Run ASR Benchmark & Export CSV")
                        }
                        Text(
                            text = "Scores TinyASR, Zipformer Indian-EN, and Whisper on your saved clips and exports a CSV of accuracy and latency.",
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            color = colors.inkSecondary
                        )
                        if (benchStatus.isNotEmpty()) {
                            Text(
                                text = benchStatus,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = colors.accent
                            )
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = colors.border)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Last 20 Triggers",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = colors.inkPrimary
                        )
                        val recent = triggerEvents.take(20)
                        if (recent.isEmpty()) {
                            Text(
                                text = "No trigger events recorded yet.",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = colors.inkSecondary
                            )
                        } else {
                            recent.forEach { ev ->
                                Text(
                                    text = ev.toString(),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = colors.inkSecondary
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = colors.border)

                    OutlinedButton(
                        onClick = {
                            HeloneSettingsStore.update(context) {
                                it.copy(onboardingCompleted = false)
                            }
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Replay Intro & Setup")
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedPlacesDialog(
    entries: Map<String, String>,
    onSave: (String, String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalHeloneColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var label by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("") }

    TarmacDialogShell(title = "Saved Places", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                label = { Text("Label (e.g. Home)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = destination,
                onValueChange = { destination = it },
                label = { Text("Address, lat,lng, or https://maps... URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val k = label.trim()
                    val v = destination.trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) {
                        onSave(k, v)
                        label = ""
                        destination = ""
                    }
                },
                enabled = label.isNotBlank() && destination.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (HeloneSettingsStore.findSavedPlace(entries, label) != null) "Update Place" else "Add Place"
                )
            }

            if (entries.isEmpty()) {
                Text(
                    text = "No saved places yet.",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = colors.inkSecondary
                )
            } else {
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                entries.forEach { (k, v) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                label = k
                                destination = v
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = k,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = colors.inkPrimary
                            )
                            Text(
                                text = v,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = colors.inkSecondary
                            )
                        }
                        TextButton(
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    SystemControlAction(context).navigateTo(k)
                                }
                            }
                        ) {
                            Text("Open in Maps")
                        }
                        IconButton(onClick = { onRemove(k) }) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Remove $k",
                                tint = colors.inkSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
