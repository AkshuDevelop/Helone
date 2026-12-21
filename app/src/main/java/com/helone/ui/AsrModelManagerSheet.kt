package com.helone.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.helone.speech.AsrModelSpec
import com.helone.speech.ModelDownloadManager
import com.helone.speech.ModelDownloadState
import com.helone.speech.ModelRegistry
import com.helone.ui.components.HeloneCard
import com.helone.ui.components.SegmentedCalibrationBar
import com.helone.ui.theme.InterFontFamily
import com.helone.ui.theme.JetBrainsMonoFontFamily
import com.helone.ui.theme.LocalHeloneColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SheetTopShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AsrModelInfoSheet(
    onDismiss: () -> Unit
) {
    val colors = LocalHeloneColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = colors.canvas,
        contentColor = colors.inkPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.borderStrong)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Which Model Should I Use?",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = colors.inkPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = colors.inkSecondary
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ModelRegistry.models.forEach { spec ->
                    ModelInfoGuideCard(spec = spec)
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun ModelInfoGuideCard(spec: AsrModelSpec) {
    val colors = LocalHeloneColors.current
    HeloneCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = spec.displayName,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = colors.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.well)
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${spec.approxSizeMb} MB",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = colors.inkSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = spec.guideTitle,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = colors.accent
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = spec.guideSummary,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = colors.inkSecondary
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AsrModelManagerSheet(
    manager: ModelDownloadManager,
    activeModelId: String,
    onSelectModel: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalHeloneColors.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val downloadStates by manager.downloadStates.collectAsState()
    val installedIds by manager.installedModelIds.collectAsState()
    val totalUsedBytes by manager.totalUsedBytes.collectAsState()
    val usedMb = (totalUsedBytes / (1024L * 1024L)).coerceAtLeast(0L)

    var pendingDeleteSpec by remember { mutableStateOf<AsrModelSpec?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = colors.canvas,
        contentColor = colors.inkPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.borderStrong)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ASR Speech Models",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = colors.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$usedMb MB used",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = colors.inkSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = colors.inkSecondary
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ModelRegistry.models.forEach { spec ->
                    val state = downloadStates[spec.id] ?: ModelDownloadState.Idle
                    val isInstalled = spec.id in installedIds
                    val isActive = isInstalled && spec.id == activeModelId
                    val isDownloadedOnDisk = remember(installedIds, spec.id) {
                        ModelRegistry.hasRequiredFilesInDir(
                            ModelRegistry.getModelDir(context, spec.id),
                            spec
                        )
                    }
                    val isBundledOnly = remember(installedIds, spec.id, isDownloadedOnDisk) {
                        !isDownloadedOnDisk && ModelRegistry.isBundled(context, spec.id)
                    }

                    AsrModelManagerCard(
                        spec = spec,
                        downloadState = state,
                        isInstalled = isInstalled,
                        isActive = isActive,
                        isBundledOnly = isBundledOnly,
                        onDownload = { manager.startDownload(spec.id) },
                        onCancel = { manager.cancelDownload(spec.id) },
                        onUse = { onSelectModel(spec.id) },
                        onDeleteClick = { pendingDeleteSpec = spec }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    pendingDeleteSpec?.let { spec ->
        val isDownloadedOnDisk = ModelRegistry.hasRequiredFilesInDir(
            ModelRegistry.getModelDir(context, spec.id),
            spec
        )
        val isBundledOnly = !isDownloadedOnDisk && ModelRegistry.isBundled(context, spec.id)

        AlertDialog(
            onDismissRequest = { pendingDeleteSpec = null },
            containerColor = colors.surface,
            titleContentColor = colors.inkPrimary,
            textContentColor = colors.inkSecondary,
            title = {
                Text(
                    text = if (isBundledOnly) "Bundled Model" else "Delete ${spec.displayName}?",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.inkPrimary
                )
            },
            text = {
                Text(
                    text = if (isBundledOnly) {
                        "This model is bundled inside the app and cannot be removed."
                    } else {
                        "Removes ~${spec.approxSizeMb} MB from device storage. You can re-download it anytime."
                    },
                    fontFamily = InterFontFamily,
                    fontSize = 14.sp,
                    color = colors.inkSecondary
                )
            },
            confirmButton = {
                if (isBundledOnly) {
                    TextButton(onClick = { pendingDeleteSpec = null }) {
                        Text("OK", color = colors.accent, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    TextButton(
                        onClick = {
                            val targetId = spec.id
                            pendingDeleteSpec = null
                            scope.launch(Dispatchers.IO) {
                                manager.deleteModel(targetId)
                            }
                        }
                    ) {
                        Text(
                            text = "Delete",
                            color = colors.statusDanger,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            dismissButton = {
                if (!isBundledOnly) {
                    TextButton(onClick = { pendingDeleteSpec = null }) {
                        Text("Cancel", color = colors.inkSecondary)
                    }
                }
            }
        )
    }
}

@Composable
private fun AsrModelManagerCard(
    spec: AsrModelSpec,
    downloadState: ModelDownloadState,
    isInstalled: Boolean,
    isActive: Boolean,
    isBundledOnly: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onUse: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val colors = LocalHeloneColors.current

    HeloneCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = spec.displayName,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = spec.specialtyTag,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.well)
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "${spec.approxSizeMb} MB",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = colors.inkSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        when (downloadState) {
            is ModelDownloadState.Downloading -> {
                val pct = (downloadState.progress * 100f).roundToInt().coerceIn(0, 100)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SegmentedCalibrationBar(
                        value = downloadState.progress,
                        activeColor = colors.accent
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "$pct%",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = colors.accent
                        )
                        ActionPillButton(
                            label = "Cancel",
                            backgroundColor = colors.well,
                            contentColor = colors.inkPrimary,
                            borderColor = colors.borderStrong,
                            onClick = onCancel
                        )
                    }
                }
            }

            is ModelDownloadState.Extracting -> {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SegmentedCalibrationBar(
                        value = 1f,
                        activeColor = colors.accent
                    )
                    Text(
                        text = "Extracting...",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = colors.accent
                    )
                }
            }

            is ModelDownloadState.Failed -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = downloadState.message,
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = colors.statusDanger,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    ActionPillButton(
                        label = "Retry",
                        backgroundColor = colors.accent,
                        contentColor = colors.accentInk,
                        onClick = onDownload
                    )
                }
            }

            is ModelDownloadState.Idle -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        isActive -> {
                            StatusPillBadge(
                                label = "Active",
                                backgroundColor = colors.statusOk.copy(alpha = 0.16f),
                                contentColor = colors.statusOk,
                                borderColor = colors.statusOk.copy(alpha = 0.4f)
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            if (isBundledOnly) {
                                BundledNoteBadge()
                            } else {
                                DeleteModelButton(
                                    modelName = spec.displayName,
                                    onClick = onDeleteClick
                                )
                            }
                        }

                        isInstalled -> {
                            ActionPillButton(
                                label = "Use",
                                backgroundColor = colors.invertedBg,
                                contentColor = colors.invertedInk,
                                onClick = onUse
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            if (isBundledOnly) {
                                BundledNoteBadge()
                            } else {
                                DeleteModelButton(
                                    modelName = spec.displayName,
                                    onClick = onDeleteClick
                                )
                            }
                        }

                        else -> {
                            Spacer(modifier = Modifier.weight(1f))
                            ActionPillButton(
                                label = "Download",
                                backgroundColor = colors.accent,
                                contentColor = colors.accentInk,
                                onClick = onDownload
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionPillButton(
    label: String,
    backgroundColor: Color,
    contentColor: Color,
    borderColor: Color? = null,
    onClick: () -> Unit
) {
    val shape = CircleShape
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(backgroundColor, shape)
            .then(
                if (borderColor != null) Modifier.border(BorderStroke(1.dp, borderColor), shape)
                else Modifier
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = contentColor,
            maxLines = 1
        )
    }
}

@Composable
private fun StatusPillBadge(
    label: String,
    backgroundColor: Color,
    contentColor: Color,
    borderColor: Color
) {
    val shape = CircleShape
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(shape)
            .background(backgroundColor, shape)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = contentColor,
            maxLines = 1
        )
    }
}

@Composable
private fun BundledNoteBadge() {
    val colors = LocalHeloneColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.well)
            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Bundled",
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            color = colors.inkTertiary
        )
    }
}

@Composable
private fun DeleteModelButton(
    modelName: String,
    onClick: () -> Unit
) {
    val colors = LocalHeloneColors.current
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = "Delete $modelName",
            tint = colors.statusDanger
        )
    }
}
