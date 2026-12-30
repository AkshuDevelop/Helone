package com.helone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.helone.ui.components.AcousticHorizonVu
import com.helone.ui.components.HeloneCard
import com.helone.ui.components.HeloneSegmentedControl
import com.helone.ui.theme.InterFontFamily
import com.helone.ui.theme.JetBrainsMonoFontFamily
import com.helone.ui.theme.heloneColors

enum class RideTriggerMode(val label: String) {
    WAKE_WORD("Wake Word"),
    EARBUD_TAP("Earbud Tap")
}

data class RideCommandLog(
    val command: String,
    val timestamp: String,
    val matched: Boolean
)

@Composable
fun RideScreen(
    isRideActive: Boolean,
    onToggleRide: () -> Unit,
    modifier: Modifier = Modifier,
    speedKmh: Int = 0,
    speedCapKmh: Int = 45,
    isWindClipGuard: Boolean = false,
    audioLevel: Float = 0f,
    statusLabel: String = "STANDBY",
    audioRouteLabel: String = "PHONE MIC",
    isAudioRouteConnected: Boolean = true,
    audioRouteDetail: String = "Bluetooth A2DP",
    asrEngineLabel: String = "ON-DEVICE",
    asrEngineDetail: String = "Whisper Tiny",
    triggerMode: RideTriggerMode = RideTriggerMode.WAKE_WORD,
    onSelectTriggerMode: (RideTriggerMode) -> Unit = {},
    onManualWake: () -> Unit = {},
    recentCommands: List<RideCommandLog> = emptyList(),
    liveTranscript: String = "",
    isCapturing: Boolean = false
) {
    val colors = MaterialTheme.heloneColors
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top bar (56.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Helone",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                letterSpacing = (-0.5).sp,
                color = colors.inkPrimary
            )

            val pillShape = RoundedCornerShape(16.dp)
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(pillShape)
                    .background(colors.surface, pillShape)
                    .border(1.dp, colors.border, pillShape)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isAudioRouteConnected) colors.statusOk else colors.statusWarn)
                )
                Text(
                    text = audioRouteLabel,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Hero Cockpit HeloneCard (18.dp padding)
        HeloneCard(contentPadding = PaddingValues(18.dp)) {
            val stateLabel = when {
                !isRideActive -> "STANDBY"
                isWindClipGuard -> "WIND CLIP GUARD"
                else -> statusLabel
            }
            val stateColor = when {
                !isRideActive -> colors.inkTertiary
                isWindClipGuard -> colors.statusWarn
                else -> colors.statusOk
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(stateColor)
                    )
                    Text(
                        text = stateLabel,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.8.sp,
                        color = stateColor
                    )
                }

                Text(
                    text = "ADAPTIVE · $speedCapKmh KM/H CAP",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    letterSpacing = 0.7.sp,
                    color = colors.inkTertiary
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = speedKmh.coerceAtLeast(0).toString(),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 58.sp,
                        lineHeight = 58.sp,
                        letterSpacing = (-2).sp,
                        color = colors.inkPrimary
                    )
                    Text(
                        text = "KM/H",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        letterSpacing = 0.8.sp,
                        color = colors.inkTertiary,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    val wakeCue = if (triggerMode == RideTriggerMode.WAKE_WORD) {
                        "\"Hey Helone\""
                    } else {
                        "Tap Earbud"
                    }
                    val wakeSub = when {
                        !isRideActive -> "Ride mode paused"
                        isWindClipGuard -> "Wind filter active"
                        triggerMode == RideTriggerMode.WAKE_WORD -> "Voice trigger armed"
                        else -> "Single tap armed"
                    }
                    Text(
                        text = wakeCue,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = colors.inkPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = wakeSub,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        color = colors.inkSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            AcousticHorizonVu(
                level = audioLevel,
                active = isRideActive
            )

            Spacer(modifier = Modifier.height(12.dp))

            val transcriptText = when {
                isCapturing && liveTranscript.isBlank() -> "Listening…"
                liveTranscript.isNotBlank() -> liveTranscript
                else -> "Ready"
            }
            val transcriptColor = when {
                isCapturing && liveTranscript.isBlank() -> colors.accent
                liveTranscript.isNotBlank() -> colors.inkPrimary
                else -> colors.inkTertiary
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.canvas.copy(alpha = 0.55f))
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "LIVE",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                        color = if (isCapturing) colors.accent else colors.inkTertiary
                    )
                    Text(
                        text = transcriptText,
                        fontFamily = InterFontFamily,
                        fontWeight = if (liveTranscript.isNotBlank()) FontWeight.Medium else FontWeight.Normal,
                        fontSize = 13.sp,
                        color = transcriptColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 2-column Telemetry Bento (12.dp gap)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HeloneCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp)
            ) {
                Text(
                    text = "AUDIO ROUTE",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp,
                    color = colors.inkTertiary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isAudioRouteConnected) "CONNECTED" else "DISCONNECTED",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = if (isAudioRouteConnected) colors.inkPrimary else colors.statusWarn,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = audioRouteDetail,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HeloneCard(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp)
            ) {
                Text(
                    text = "ASR ENGINE",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp,
                    color = colors.inkTertiary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = asrEngineLabel,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = asrEngineDetail,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Full-width HeloneSegmentedControl (Wake Word | Earbud Tap)
        HeloneSegmentedControl(
            options = RideTriggerMode.entries,
            selected = triggerMode,
            onSelect = onSelectTriggerMode,
            label = { it.label }
        )

        // Primary 52.dp pill button Stop Ride Mode / Start Ride Mode with accent dot
        val ctaShape = RoundedCornerShape(26.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(ctaShape)
                .background(colors.invertedBg, ctaShape)
                .clickable(onClick = onToggleRide),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                )
                Text(
                    text = if (isRideActive) "Stop Ride Mode" else "Start Ride Mode",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = colors.invertedInk
                )
            }
        }

        // Secondary Tarmac & Brass pill button for Manual Wake
        val manualShape = RoundedCornerShape(22.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(manualShape)
                .background(colors.surface, manualShape)
                .border(1.dp, colors.border, manualShape)
                .clickable(onClick = onManualWake),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Manual Wake",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = colors.inkPrimary
            )
        }

        // RECENT COMMANDS card
        HeloneCard(contentPadding = PaddingValues(16.dp)) {
            Text(
                text = "RECENT COMMANDS",
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 10.sp,
                letterSpacing = 0.8.sp,
                color = colors.inkTertiary
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (recentCommands.isEmpty()) {
                Text(
                    text = "No voice commands yet",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    color = colors.inkTertiary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                recentCommands.forEachIndexed { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(
                            color = colors.border,
                            thickness = 1.dp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val badgeColor = if (entry.matched) colors.statusOk else colors.statusWarn
                            val badgeShape = RoundedCornerShape(4.dp)
                            Box(
                                modifier = Modifier
                                    .clip(badgeShape)
                                    .background(badgeColor.copy(alpha = 0.14f), badgeShape)
                                    .border(1.dp, badgeColor.copy(alpha = 0.4f), badgeShape)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (entry.matched) "OK" else "MISS",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 10.sp,
                                    color = badgeColor
                                )
                            }

                            Text(
                                text = entry.command,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = 12.sp,
                                color = colors.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = entry.timestamp,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.sp,
                            color = colors.inkTertiary
                        )
                    }
                }
            }
        }
    }
}
