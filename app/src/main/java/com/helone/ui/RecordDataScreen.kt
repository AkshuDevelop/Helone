package com.helone.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.helone.data.CandidatePhraseResult
import com.helone.data.DatasetStorage
import com.helone.data.HeloneSettingsStore
import com.helone.data.RecordingProgress
import com.helone.data.WakeDataRecorder
import com.helone.ui.components.HeloneCard
import com.helone.ui.components.HeloneChevronRow
import com.helone.ui.components.HeloneFlushCard
import com.helone.ui.components.SegmentedCalibrationBar
import com.helone.ui.components.TactileToggle
import com.helone.ui.theme.InterFontFamily
import com.helone.ui.theme.JetBrainsMonoFontFamily
import com.helone.ui.theme.heloneColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class RecordToolSheet {
    CANDIDATE_TEST,
    PROMPTED_RECORDING,
    EXPORT_ZIP
}

private data class ConditionOption(
    val label: String,
    val value: String
)

private val CONDITION_OPTIONS = listOf(
    ConditionOption("Visor Down", "visor_down"),
    ConditionOption("Visor Up", "visor_up"),
    ConditionOption("Engine Idle", "engine_idle"),
    ConditionOption("Fan On", "fan_on"),
    ConditionOption("Slow Ride", "slow_ride"),
    ConditionOption("Room Quiet", "room_quiet")
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RecordDataScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    HeloneSettingsStore.init(context)
    val settings by HeloneSettingsStore.settings.collectAsState()
    val colors = MaterialTheme.heloneColors

    val scope = rememberCoroutineScope()
    val storage = remember(context) { DatasetStorage(context) }
    val recorder = remember(context) { WakeDataRecorder(context, storage) }

    var phrase by remember { mutableStateOf("Hey Helone") }
    var takesCount by remember(settings.recordingTakesCount) {
        mutableIntStateOf(settings.recordingTakesCount)
    }
    var selectedCondition by remember { mutableStateOf("visor_down") }

    var isRecording by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<RecordingProgress?>(null) }
    var candidateResults by remember { mutableStateOf<List<CandidatePhraseResult>>(emptyList()) }
    var candidateStatus by remember { mutableStateOf("") }
    var exportStatus by remember { mutableStateOf("") }
    var usedMb by remember { mutableStateOf(storage.totalUsedBytes() / (1024.0 * 1024.0)) }
    var activeSheet by remember { mutableStateOf<RecordToolSheet?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            usedMb = withContext(Dispatchers.IO) {
                storage.totalUsedBytes() / (1024.0 * 1024.0)
            }
            kotlinx.coroutines.delay(2000)
        }
    }

    LaunchedEffect(activeSheet, isRecording) {
        usedMb = withContext(Dispatchers.IO) {
            storage.totalUsedBytes() / (1024.0 * 1024.0)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Bar (56.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = "Record",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = colors.inkPrimary
            )
        }

        // 1. Clip Storage Card
        val cardModifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(dampingRatio = Spring.DampingRatioNoBouncy))

        HeloneCard(modifier = cardModifier) {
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
                            text = "Save ride audio clips",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${"%.2f".format(usedMb)} / ${settings.dailyStorageCapMb} MB",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.sp,
                            color = colors.inkSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    TactileToggle(
                        checked = settings.saveRideAudioClips,
                        onCheckedChange = { enabled ->
                            HeloneSettingsStore.update(context) {
                                it.copy(saveRideAudioClips = enabled)
                            }
                        }
                    )
                }

                val storageCapMb = settings.dailyStorageCapMb.coerceAtLeast(1).toFloat()
                val storageFraction = (usedMb.toFloat() / storageCapMb).coerceIn(0f, 1f)
                SegmentedCalibrationBar(
                    value = storageFraction,
                    modifier = Modifier.fillMaxWidth(),
                    segmentCount = 20
                )
            }
        }

        // 2. Guided Wake-Phrase Recording Card
        HeloneCard(modifier = cardModifier) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Guided Wake-Phrase Recording",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )

                // 12.dp recessed 48.dp text field (16.sp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.well)
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (phrase.isEmpty()) {
                        Text(
                            text = "Wake phrase",
                            fontFamily = InterFontFamily,
                            fontSize = 16.sp,
                            color = colors.inkTertiary
                        )
                    }
                    BasicTextField(
                        value = phrase,
                        onValueChange = { if (!isRecording) phrase = it },
                        singleLine = true,
                        enabled = !isRecording,
                        textStyle = TextStyle(
                            fontFamily = InterFontFamily,
                            fontSize = 16.sp,
                            color = colors.inkPrimary
                        ),
                        cursorBrush = SolidColor(colors.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Inverted monochrome takes chips (10, 20, 30, 50)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "TAKES",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkSecondary
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(10, 20, 30, 50).forEach { count ->
                            val selected = takesCount == count
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.invertedBg else colors.well)
                                    .border(
                                        1.dp,
                                        if (selected) colors.invertedBg else colors.border,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable(enabled = !isRecording) {
                                        takesCount = count
                                        HeloneSettingsStore.update(context) {
                                            it.copy(recordingTakesCount = count)
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$count",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = if (selected) colors.invertedInk else colors.inkSecondary
                                )
                            }
                        }
                    }
                }

                // Human-readable condition chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "CONDITION",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CONDITION_OPTIONS.forEach { option ->
                            val selected = selectedCondition == option.value
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.invertedBg else colors.well)
                                    .border(
                                        1.dp,
                                        if (selected) colors.invertedBg else colors.border,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable(enabled = !isRecording) {
                                        selectedCondition = option.value
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = option.label,
                                    fontFamily = InterFontFamily,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = if (selected) colors.invertedInk else colors.inkSecondary
                                )
                            }
                        }
                    }
                }

                progress?.let { p ->
                    val frac = if (p.totalTakes > 0) p.currentTake.toFloat() / p.totalTakes else 0f
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(
                            progress = { frac.coerceIn(0f, 1f) },
                            color = colors.accent,
                            trackColor = colors.well,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            text = "${p.statusMessage} • ${p.inputDevice}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = colors.inkSecondary
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            isRecording = true
                            scope.launch {
                                recorder.recordGuidedTakes(
                                    phrase = phrase.trim().ifEmpty { "Hey Helone" },
                                    condition = selectedCondition,
                                    totalTakes = takesCount
                                ) { p ->
                                    progress = p
                                }
                                usedMb = storage.totalUsedBytes() / (1024.0 * 1024.0)
                                isRecording = false
                            }
                        },
                        enabled = !isRecording,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.accentInk,
                            disabledContainerColor = colors.accent.copy(alpha = 0.4f),
                            disabledContentColor = colors.accentInk.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                    ) {
                        Text(
                            text = "Start $takesCount Takes",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    }

                    if (isRecording) {
                        OutlinedButton(
                            onClick = { recorder.cancel() },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, colors.statusDanger),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = colors.statusDanger
                            ),
                            modifier = Modifier.height(52.dp)
                        ) {
                            Text(
                                text = "Stop",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }

        // 3. Tools Disclosure Group
        HeloneFlushCard(modifier = Modifier.fillMaxWidth()) {
            HeloneChevronRow(
                title = "Candidate Phrase Test",
                subtitle = "Test wake phrases against live detector",
                onClick = { activeSheet = RecordToolSheet.CANDIDATE_TEST },
                modifier = Modifier.height(54.dp),
                showDivider = true
            )
            HeloneChevronRow(
                title = "Prompted Recording",
                subtitle = "Quick single-take calibration capture",
                onClick = { activeSheet = RecordToolSheet.PROMPTED_RECORDING },
                modifier = Modifier.height(54.dp),
                showDivider = true
            )
            HeloneChevronRow(
                title = "Export Dataset ZIP",
                subtitle = "Bundle .wav recordings and .json metadata",
                onClick = { activeSheet = RecordToolSheet.EXPORT_ZIP },
                modifier = Modifier.height(54.dp),
                showDivider = false
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    // Modal Bottom Sheets for Tools
    activeSheet?.let { sheet ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { if (!isRecording) activeSheet = null },
            sheetState = sheetState,
            containerColor = colors.surface,
            contentColor = colors.inkPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (sheet) {
                    RecordToolSheet.CANDIDATE_TEST -> {
                        Text(
                            text = "Candidate Phrase Test",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = "Tests 'Okay Helone', 'Okay Rider', 'Hey Helone', and 'Hey Rider' against the live detector.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary
                        )

                        Button(
                            onClick = {
                                isRecording = true
                                candidateResults = emptyList()
                                scope.launch {
                                    val res = recorder.testCandidatePhrases(
                                        listOf("Okay Helone", "Okay Rider", "Hey Helone", "Hey Rider")
                                    ) { status ->
                                        candidateStatus = status
                                    }
                                    candidateResults = res
                                    val passedCount = res.count { it.passed }
                                    candidateStatus = if (passedCount == 0) {
                                        "Done — 0/${res.size} detected (check mic level / RMS)"
                                    } else {
                                        "Done — $passedCount/${res.size} detected"
                                    }
                                    isRecording = false
                                }
                            },
                            enabled = !isRecording,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.accentInk
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(
                                text = "Run Candidate Test",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (candidateStatus.isNotEmpty()) {
                            Text(
                                text = candidateStatus,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = colors.inkSecondary
                            )
                        }

                        candidateResults.forEach { r ->
                            HorizontalDivider(color = colors.border)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = r.phrase,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.inkPrimary
                                )
                                Text(
                                    text = "${r.detectedKeyword} (th=${r.thresholdUsed}, RMS=${"%.4f".format(r.rms)}, Pk=${"%.2f".format(r.peak)})",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    color = if (r.passed) colors.statusOk else colors.statusDanger
                                )
                            }
                        }
                    }

                    RecordToolSheet.PROMPTED_RECORDING -> {
                        Text(
                            text = "Prompted Recording",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = "Record a quick prompted take for '${phrase.trim().ifEmpty { "Hey Helone" }}' under '${selectedCondition}'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary
                        )

                        progress?.let { p ->
                            val frac = if (p.totalTakes > 0) p.currentTake.toFloat() / p.totalTakes else 0f
                            LinearProgressIndicator(
                                progress = { frac.coerceIn(0f, 1f) },
                                color = colors.accent,
                                trackColor = colors.well,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                            Text(
                                text = "${p.statusMessage} • ${p.inputDevice}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = colors.inkSecondary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = {
                                    isRecording = true
                                    scope.launch {
                                        recorder.recordGuidedTakes(
                                            phrase = phrase.trim().ifEmpty { "Hey Helone" },
                                            condition = selectedCondition,
                                            totalTakes = 1
                                        ) { p ->
                                            progress = p
                                        }
                                        usedMb = storage.totalUsedBytes() / (1024.0 * 1024.0)
                                        isRecording = false
                                    }
                                },
                                enabled = !isRecording,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = colors.accentInk
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text(
                                    text = "Record 1 Prompted Take",
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            if (isRecording) {
                                OutlinedButton(
                                    onClick = { recorder.cancel() },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, colors.statusDanger),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = colors.statusDanger
                                    ),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Stop")
                                }
                            }
                        }
                    }

                    RecordToolSheet.EXPORT_ZIP -> {
                        Text(
                            text = "Export Dataset ZIP",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = "Your dataset is the collection of raw .wav audio recordings and .json metadata used for calibrating and tuning Helone to your helmet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary
                        )

                        Button(
                            onClick = {
                                scope.launch {
                                    exportStatus = "Exporting dataset ZIP..."
                                    val zip = withContext(Dispatchers.IO) { storage.exportZip() }
                                    exportStatus = "Exported: ${zip.absolutePath}"
                                }
                            },
                            enabled = !isRecording,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.accentInk
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(
                                text = "Export Dataset",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (exportStatus.isNotEmpty()) {
                            Text(
                                text = exportStatus,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 12.sp,
                                color = colors.statusOk
                            )
                        }
                    }
                }
            }
        }
    }
}
