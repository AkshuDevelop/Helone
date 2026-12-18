package com.helone.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.helone.data.CandidatePhraseResult
import com.helone.data.DatasetStorage
import com.helone.data.HeloneSettingsStore
import com.helone.data.RecordingProgress
import com.helone.data.WakeDataRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordDataScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    HeloneSettingsStore.init(context)
    val settings by HeloneSettingsStore.settings.collectAsState()

    val scope = rememberCoroutineScope()
    val storage = remember(context) { DatasetStorage(context) }
    val recorder = remember(context) { WakeDataRecorder(context, storage) }

    var phrase by remember { mutableStateOf("Hey Helone") }
    var takesCount by remember(settings.recordingTakesCount) {
        mutableIntStateOf(settings.recordingTakesCount)
    }
    val conditions = listOf("visor_up", "visor_down", "engine_idle", "fan_on", "slow_ride", "room_quiet")
    var selectedCondition by remember { mutableStateOf("visor_down") }

    var isRecording by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<RecordingProgress?>(null) }
    var candidateResults by remember { mutableStateOf<List<CandidatePhraseResult>>(emptyList()) }
    var candidateStatus by remember { mutableStateOf("") }
    var exportStatus by remember { mutableStateOf("") }
    var usedMb by remember { mutableStateOf(storage.totalUsedBytes() / (1024.0 * 1024.0)) }

    var promptListText by remember {
        mutableStateOf(
            listOf(
                "Hey Helone open Google Maps",
                "Hey Helone open Mochy",
                "Hey Helone open BitChord",
                "Hey Helone call Gunjan",
                "Hey Helone next song",
                "Hey Helone pause music",
                "Hey Helone answer call",
                "Hey Helone end call"
            ).joinToString("\n")
        )
    }
    var promptIndex by remember { mutableIntStateOf(0) }
    var promptStatus by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Passive Ride Clips Setting
        val cardModifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(dampingRatio = Spring.DampingRatioNoBouncy))

        ElevatedCard(modifier = cardModifier) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Save ride audio clips",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Saves max 6s speech clips (2s pre-roll), cap ${settings.dailyStorageCapMb} MB. Used: ${"%.2f".format(usedMb)} MB",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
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
                LinearProgressIndicator(
                    progress = { storageFraction },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 2. Guided Wake-Phrase Recording
        ElevatedCard(modifier = cardModifier) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Guided Wake-Phrase Recording",
                    style = MaterialTheme.typography.titleMedium
                )

                OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    label = { Text("Wake phrase") },
                    singleLine = true,
                    enabled = !isRecording,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Takes:", style = MaterialTheme.typography.labelLarge)
                    listOf(10, 30, 50).forEach { count ->
                        FilterChip(
                            selected = takesCount == count,
                            onClick = {
                                if (!isRecording) {
                                    takesCount = count
                                    HeloneSettingsStore.update(context) {
                                        it.copy(recordingTakesCount = count)
                                    }
                                }
                            },
                            label = { Text("$count") }
                        )
                    }
                }

                Text("Condition label", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    conditions.forEach { cond ->
                        FilterChip(
                            selected = selectedCondition == cond,
                            onClick = { if (!isRecording) selectedCondition = cond },
                            label = { Text(cond) }
                        )
                    }
                }

                progress?.let { p ->
                    val frac = if (p.totalTakes > 0) p.currentTake.toFloat() / p.totalTakes else 0f
                    LinearProgressIndicator(
                        progress = { frac.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "${p.statusMessage} • ${p.inputDevice}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        enabled = !isRecording
                    ) {
                        Text("Start ($takesCount takes)")
                    }
                    if (isRecording) {
                        OutlinedButton(onClick = { recorder.cancel() }) {
                            Text("Stop")
                        }
                    }
                }
            }
        }

        // 3. Candidate Phrase Test
        ElevatedCard(modifier = cardModifier) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Candidate Phrase Test",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Tests 'Okay Helone', 'Okay Rider', 'Hey Helone', and 'Hey Rider' against the live detector.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FilledTonalButton(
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
                            candidateStatus = "Done"
                            isRecording = false
                        }
                    },
                    enabled = !isRecording
                ) {
                    Text("Run Candidate Test")
                }

                if (candidateStatus.isNotEmpty()) {
                    Text(candidateStatus, style = MaterialTheme.typography.bodySmall)
                }

                candidateResults.forEach { r ->
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(r.phrase, fontWeight = FontWeight.Medium)
                        Text(
                            text = "${r.detectedKeyword} (th=${r.thresholdUsed}, RMS=${"%.4f".format(r.rms)}, Pk=${"%.2f".format(r.peak)})",
                            color = if (r.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        // 3b. Prompted Recording (manifest.jsonl)
        val prompts = remember(promptListText) {
            promptListText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        }
        val currentPrompt = prompts.getOrNull(promptIndex % maxOf(1, prompts.size)) ?: "Hey Helone open Maps"
        ElevatedCard(modifier = cardModifier) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Prompted Recording (manifest.jsonl)",
                    style = MaterialTheme.typography.titleMedium
                )
                OutlinedTextField(
                    value = promptListText,
                    onValueChange = { promptListText = it },
                    label = { Text("Sentences (one per line)") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Prompt ${if (prompts.isEmpty()) 0 else (promptIndex % prompts.size) + 1}/${prompts.size}: \"$currentPrompt\"",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            isRecording = true
                            scope.launch {
                                recorder.recordPromptedTake(currentPrompt, selectedCondition) { status ->
                                    promptStatus = status
                                }
                                usedMb = storage.totalUsedBytes() / (1024.0 * 1024.0)
                                isRecording = false
                            }
                        },
                        enabled = !isRecording && prompts.isNotEmpty()
                    ) {
                        Text("Record Prompt")
                    }
                    OutlinedButton(
                        onClick = { promptIndex++ },
                        enabled = !isRecording && prompts.isNotEmpty()
                    ) {
                        Text("Next Prompt")
                    }
                }
                if (promptStatus.isNotEmpty()) {
                    Text(promptStatus, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // 4. Export Dataset ZIP
        ElevatedCard(modifier = cardModifier) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Export Dataset",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Folder: ${storage.datasetRoot.absolutePath}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = {
                        scope.launch {
                            exportStatus = "Exporting ZIP..."
                            val zip = withContext(Dispatchers.IO) { storage.exportZip() }
                            exportStatus = "Exported: ${zip.absolutePath}"
                        }
                    },
                    enabled = !isRecording
                ) {
                    Text("Export ZIP")
                }
                if (exportStatus.isNotEmpty()) {
                    Text(
                        text = exportStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}
