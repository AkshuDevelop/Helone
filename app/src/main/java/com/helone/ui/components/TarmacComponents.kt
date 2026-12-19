package com.helone.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.helone.ui.theme.InterFontFamily
import com.helone.ui.theme.JetBrainsMonoFontFamily
import com.helone.ui.theme.LocalHeloneColors
import kotlin.math.roundToInt

/**
 * Primary machined surface card with subtle top bevel and 1dp hairline border.
 */
@Composable
fun HeloneCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    cornerRadius: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalHeloneColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val baseModifier = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(colors.surface, shape)
        .border(1.dp, colors.border, shape)
        .drawBehind {
            drawLine(
                color = colors.topBevel,
                start = Offset(cornerRadius.toPx() * 0.4f, 0.5.dp.toPx()),
                end = Offset(size.width - cornerRadius.toPx() * 0.4f, 0.5.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
        }
        .let { mod ->
            if (onClick != null) mod.clickable(onClick = onClick) else mod
        }
        .padding(contentPadding)

    Column(modifier = baseModifier, content = content)
}

/**
 * Recessed / flush hardware well card for grouped telemetry, logs, and nested controls.
 */
@Composable
fun HeloneFlushCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    cornerRadius: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalHeloneColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val baseModifier = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(colors.well, shape)
        .border(1.dp, colors.border, shape)
        .let { mod ->
            if (onClick != null) mod.clickable(onClick = onClick) else mod
        }
        .padding(contentPadding)

    Column(modifier = baseModifier, content = content)
}

/**
 * 24-bar horizontal acoustic VU meter housed inside a 12.dp rounded hardware well.
 */
@Composable
fun AcousticHorizonVu(
    level: Float,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    bands: List<Float>? = null,
    barCount: Int = 24,
    accentColor: Color = LocalHeloneColors.current.accent,
    isWindClipped: Boolean = false
) {
    val colors = LocalHeloneColors.current
    val clampedLevel = level.coerceIn(0f, 1f)
    val count = barCount.coerceAtLeast(1)

    val phaseTimeState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    androidx.compose.runtime.LaunchedEffect(active, isWindClipped) {
        if (!active && !isWindClipped) return@LaunchedEffect
        var t = 0f
        while (true) {
            phaseTimeState.floatValue = t
            t += 0.06f
            kotlinx.coroutines.delay(60L)
        }
    }
    val phaseTime = phaseTimeState.floatValue

    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.well, shape)
            .border(1.dp, colors.border, shape)
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            for (i in 0 until count) {
                val targetHeight = when {
                    isWindClipped -> {
                        val spike = (kotlin.math.sin((phaseTime * 14f + i * 1.1f).toDouble()).toFloat() + 1f) * 0.5f
                        (0.55f + spike * 0.45f).coerceIn(0.55f, 1f)
                    }
                    !active -> 0.15f
                    bands != null && bands.isNotEmpty() -> {
                        val idx = ((i.toFloat() / count) * bands.size).toInt().coerceIn(0, bands.lastIndex)
                        bands[idx].coerceIn(0.15f, 1f)
                    }
                    clampedLevel < 0.05f -> {
                        val breathe = (kotlin.math.sin((phaseTime * 2.2f + i * 0.45f).toDouble()).toFloat() + 1f) * 0.5f
                        0.16f + breathe * 0.08f
                    }
                    else -> {
                        val dist = kotlin.math.abs(i - 11.5f) / 11.5f
                        val envelope = 1f - dist * 0.35f
                        val standing = (
                            kotlin.math.abs(kotlin.math.sin((phaseTime * 5.2f + dist * 3.1f).toDouble())).toFloat() * 0.6f +
                            kotlin.math.abs(kotlin.math.sin((phaseTime * 3.7f - i * 1.7f).toDouble())).toFloat() * 0.4f
                        )
                        (0.22f + clampedLevel * envelope * (0.45f + standing * 0.55f) * 0.78f).coerceIn(0.22f, 1f)
                    }
                }

                val barFraction by animateFloatAsState(
                    targetValue = targetHeight,
                    animationSpec = tween(durationMillis = 120, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                    label = "vuBar$i"
                )

                val barColor = when {
                    isWindClipped -> colors.statusWarn
                    !active -> colors.inkTertiary.copy(alpha = 0.35f)
                    clampedLevel >= 0.05f -> accentColor.copy(alpha = (0.45f + barFraction * 0.55f).coerceIn(0.45f, 1f))
                    barFraction > 0.20f -> accentColor.copy(alpha = 0.55f)
                    else -> colors.inkTertiary.copy(alpha = 0.35f)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(barFraction)
                        .clip(RoundedCornerShape(2.dp))
                        .background(barColor, RoundedCornerShape(2.dp))
                )
            }
        }
    }
}

/**
 * Tactile precision fader slider with a 10x22dp vertical machined thumb.
 */
@Composable
fun MachinedFaderSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    accentColor: Color = LocalHeloneColors.current.accent,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val colors = LocalHeloneColors.current
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val normalized = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    fun snapValue(fraction: Float): Float {
        val clamped = fraction.coerceIn(0f, 1f)
        val stepped = if (steps > 0) {
            val totalSteps = steps + 1
            (clamped * totalSteps).roundToInt().toFloat() / totalSteps
        } else {
            clamped
        }
        return valueRange.start + stepped * span
    }

    val thumbWidth = 10.dp
    val thumbHeight = 22.dp
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerInput(enabled, valueRange, steps) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val usable = (size.width - with(density) { thumbWidth.toPx() }).coerceAtLeast(1f)
                    val halfThumb = with(density) { (thumbWidth / 2).toPx() }
                    val fraction = ((offset.x - halfThumb) / usable).coerceIn(0f, 1f)
                    onValueChange(snapValue(fraction))
                    onValueChangeFinished?.invoke()
                }
            }
            .pointerInput(enabled, valueRange, steps) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = { onValueChangeFinished?.invoke() },
                    onDragCancel = { onValueChangeFinished?.invoke() }
                ) { change, _ ->
                    change.consume()
                    val usable = (size.width - with(density) { thumbWidth.toPx() }).coerceAtLeast(1f)
                    val halfThumb = with(density) { (thumbWidth / 2).toPx() }
                    val fraction = ((change.position.x - halfThumb) / usable).coerceIn(0f, 1f)
                    onValueChange(snapValue(fraction))
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val trackHeight = 6.dp
        val trackShape = RoundedCornerShape(3.dp)
        val usableWidth = (maxWidth - thumbWidth).coerceAtLeast(0.dp)
        val thumbOffsetX = usableWidth * normalized

        // Track well
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(trackShape)
                .background(colors.well, trackShape)
                .border(1.dp, colors.border, trackShape)
        ) {
            // Active fill
            Box(
                modifier = Modifier
                    .fillMaxWidth(normalized)
                    .fillMaxHeight()
                    .background(
                        if (enabled) accentColor else colors.inkTertiary,
                        trackShape
                    )
            )
        }

        // 10x22dp vertical machined fader thumb
        Box(
            modifier = Modifier
                .offset(x = thumbOffsetX)
                .size(width = thumbWidth, height = thumbHeight)
                .clip(RoundedCornerShape(3.dp))
                .background(if (enabled) colors.invertedBg else colors.inkTertiary)
                .border(1.dp, colors.borderStrong, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center
        ) {
            // Center machined notch
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(10.dp)
                    .background(
                        if (enabled) colors.invertedInk.copy(alpha = 0.7f) else colors.canvas,
                        RoundedCornerShape(1.dp)
                    )
            )
        }
    }
}

/**
 * 20-segment calibration / telemetry bar.
 */
@Composable
fun SegmentedCalibrationBar(
    value: Float,
    modifier: Modifier = Modifier,
    segmentCount: Int = 20,
    activeColor: Color = LocalHeloneColors.current.accent,
    inactiveColor: Color = LocalHeloneColors.current.well
) {
    val colors = LocalHeloneColors.current
    val clamped = value.coerceIn(0f, 1f)
    val litSegments = (clamped * segmentCount).roundToInt().coerceIn(0, segmentCount)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until segmentCount) {
            val isLit = i < litSegments
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isLit) activeColor else inactiveColor)
                    .border(
                        width = 0.5.dp,
                        color = if (isLit) activeColor.copy(alpha = 0.4f) else colors.border,
                        shape = RoundedCornerShape(2.dp)
                    )
            )
        }
    }
}

/**
 * 50x30dp tactile pill switch.
 */
@Composable
fun TactileToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = LocalHeloneColors.current.accent
) {
    val colors = LocalHeloneColors.current
    val trackColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.well
            checked -> accentColor
            else -> colors.well
        },
        animationSpec = tween(160),
        label = "toggleTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.inkTertiary
            checked -> colors.accentInk
            else -> colors.inkSecondary
        },
        animationSpec = tween(160),
        label = "toggleThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 23.dp else 4.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "toggleThumbOffset"
    )

    Box(
        modifier = modifier
            .size(width = 50.dp, height = 30.dp)
            .clip(CircleShape)
            .background(trackColor, CircleShape)
            .border(
                width = 1.dp,
                color = if (checked && enabled) accentColor.copy(alpha = 0.6f) else colors.borderStrong,
                shape = CircleShape
            )
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(thumbColor, CircleShape)
        )
    }
}

/**
 * Full-width machined segmented control.
 */
@Composable
fun <T> HeloneSegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier
) {
    val colors = LocalHeloneColors.current
    val containerShape = RoundedCornerShape(10.dp)
    val itemShape = RoundedCornerShape(8.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(colors.well, containerShape)
            .border(1.dp, colors.border, containerShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(itemShape)
                    .background(if (isSelected) colors.surface else Color.Transparent, itemShape)
                    .then(
                        if (isSelected) Modifier.border(1.dp, colors.borderStrong, itemShape)
                        else Modifier
                    )
                    .clickable { onSelect(option) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(option),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = InterFontFamily,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 12.sp
                    ),
                    color = if (isSelected) colors.inkPrimary else colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Compact inline segmented selector for tight headers and parameter rows.
 */
@Composable
fun <T> HeloneMiniSegment(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier
) {
    val colors = LocalHeloneColors.current
    val containerShape = RoundedCornerShape(8.dp)
    val itemShape = RoundedCornerShape(6.dp)

    Row(
        modifier = modifier
            .clip(containerShape)
            .background(colors.well, containerShape)
            .border(1.dp, colors.border, containerShape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .height(26.dp)
                    .clip(itemShape)
                    .background(if (isSelected) colors.surface else Color.Transparent, itemShape)
                    .then(
                        if (isSelected) Modifier.border(1.dp, colors.borderStrong, itemShape)
                        else Modifier
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(option),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp
                    ),
                    color = if (isSelected) colors.accent else colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Settings / navigation row with optional leading icon, value readout, and rounded chevron.
 */
@Composable
fun HeloneChevronRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    leadingIcon: ImageVector? = null,
    showDivider: Boolean = false
) {
    val colors = LocalHeloneColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.inkSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp
                    ),
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!value.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.inkTertiary,
                modifier = Modifier.size(20.dp)
            )
        }

        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = colors.border,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

enum class HeloneTab(val label: String, val icon: ImageVector) {
    RIDE("RIDE", Icons.Rounded.GraphicEq),
    RECORD("RECORD", Icons.Rounded.Mic),
    SETTINGS("SETTINGS", Icons.Rounded.Tune)
}

/**
 * Bottom navigation bar (68.dp + navigation bar insets) with 3 tabs (RIDE, RECORD, SETTINGS)
 * and a 22x3dp accent top indicator bar.
 */
@Composable
fun HeloneBottomNavBar(
    selectedTab: HeloneTab,
    onSelectTab: (HeloneTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalHeloneColors.current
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
            HeloneTab.entries.forEach { tab ->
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
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
