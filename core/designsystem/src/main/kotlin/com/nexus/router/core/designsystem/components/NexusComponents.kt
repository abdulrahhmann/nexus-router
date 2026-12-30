package com.nexus.router.core.designsystem.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexus.router.core.designsystem.theme.NexusRadius
import com.nexus.router.core.designsystem.theme.NexusSpacing
import com.nexus.router.core.designsystem.theme.NexusTheme
import com.nexus.router.core.designsystem.theme.NexusTypography
import kotlin.math.max

/**
 * Architectural hairline-bordered panel. Never nests cards inside cards — use [NexusHairlineDivider]
 * to separate rows cleanly inside a single structural surface.
 */
@Composable
fun NexusPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = NexusTheme.colors.hairline,
    backgroundColor: Color = NexusTheme.colors.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(NexusRadius.md),
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp
    ) {
        Column(content = content)
    }
}

@Composable
fun NexusHairlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = NexusTheme.colors.hairline
    )
}

@Composable
fun NexusSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = NexusSpacing.lg, bottom = NexusSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title.uppercase(),
            style = NexusTypography.sectionLabel,
            color = NexusTheme.colors.textMuted
        )
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun StatusPulseDot(
    color: Color,
    pulsing: Boolean = true,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val ringAlpha by transition.animateFloat(
        initialValue = if (pulsing) 0.55f else 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600),
            repeatMode = RepeatMode.Restart
        ),
        label = "alpha"
    )
    val ringScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (pulsing) 2.4f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600),
            repeatMode = RepeatMode.Restart
        ),
        label = "scale"
    )

    Box(
        modifier = modifier.size(size * 2.4f),
        contentAlignment = Alignment.Center
    ) {
        if (pulsing) {
            Box(
                modifier = Modifier
                    .size(size * ringScale)
                    .clip(CircleShape)
                    .background(color.copy(alpha = ringAlpha))
            )
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
fun NexusStatusTag(
    label: String,
    color: Color,
    backgroundColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(NexusRadius.xs))
            .background(backgroundColor)
            .border(1.dp, color.copy(alpha = 0.28f), RoundedCornerShape(NexusRadius.xs))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun NexusTelemetryRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    monoValue: Boolean = true,
    valueColor: Color = NexusTheme.colors.textPrimary
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = NexusSpacing.lg, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = NexusTheme.colors.textSecondary
        )
        Spacer(Modifier.width(NexusSpacing.md))
        Text(
            text = value,
            style = if (monoValue) NexusTypography.monoValue else MaterialTheme.typography.bodyMedium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Precision 4-bar wireless RSSI meter.
 */
@Composable
fun SignalStrengthBars(
    rssiDbm: Int?,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val bars = when {
        rssiDbm == null -> 0
        rssiDbm >= -55 -> 4
        rssiDbm >= -67 -> 3
        rssiDbm >= -78 -> 2
        else -> 1
    }
    val activeColor = when (bars) {
        4 -> colors.signalEmerald
        3 -> colors.accentCyan
        2 -> colors.telemetryAmber
        1 -> colors.alertCrimson
        else -> colors.textMuted
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        val heights = listOf(5.dp, 8.dp, 11.dp, 14.dp)
        heights.forEachIndexed { idx, h ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(h)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (idx < bars) activeColor else colors.hairlineStrong)
            )
        }
    }
}

/**
 * Sharp, flat architectural segmented mode switcher (e.g. Disabled / Blocklist / Allowlist).
 */
@Composable
fun <T> NexusSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    accentForOption: @Composable (T) -> Color = { NexusTheme.colors.accentCyan }
) {
    val colors = NexusTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NexusRadius.sm))
            .background(colors.canvas)
            .border(1.dp, colors.hairline, RoundedCornerShape(NexusRadius.sm))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (value, label) ->
            val isSelected = value == selected
            val accent = accentForOption(value)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(NexusRadius.xs))
                    .background(if (isSelected) accent.copy(alpha = 0.16f) else Color.Transparent)
                    .then(
                        if (isSelected) {
                            Modifier.border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(NexusRadius.xs))
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSelect(value) }
                    .padding(vertical = 9.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) accent else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Real-time dual-series network throughput waveform rendered on Compose Canvas.
 * Displays Download (Phosphor Cyan) and Upload (Signal Emerald) with horizontal telemetry gridlines.
 */
@Composable
fun LiveTrafficWaveform(
    downloadSeriesKbps: List<Float>,
    uploadSeriesKbps: List<Float>,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val maxVal = max(
        100f,
        max(
            downloadSeriesKbps.maxOrNull() ?: 0f,
            uploadSeriesKbps.maxOrNull() ?: 0f
        ) * 1.18f
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val topPad = 10f
                val bottomPad = 6f
                val plotH = h - topPad - bottomPad

                // Subtle telemetry gridlines (3 horizontal rails)
                for (i in 0..3) {
                    val y = topPad + plotH * (i / 3f)
                    drawLine(
                        color = colors.hairline,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f
                    )
                }

                fun drawSeries(values: List<Float>, lineColor: Color, fillTop: Color) {
                    if (values.size < 2) {
                        val y = topPad + plotH - ((values.firstOrNull() ?: 0f) / maxVal) * plotH
                        drawLine(
                            color = lineColor.copy(alpha = 0.7f),
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = 2.5f
                        )
                        return
                    }
                    val stepX = w / (values.size - 1).coerceAtLeast(1)
                    val linePath = Path()
                    val fillPath = Path()

                    values.forEachIndexed { index, v ->
                        val x = index * stepX
                        val y = topPad + plotH - ((v.coerceAtLeast(0f) / maxVal) * plotH)
                        if (index == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, topPad + plotH)
                            fillPath.lineTo(x, y)
                        } else {
                            val prevX = (index - 1) * stepX
                            val prevY = topPad + plotH - ((values[index - 1].coerceAtLeast(0f) / maxVal) * plotH)
                            val cx = (prevX + x) / 2f
                            linePath.cubicTo(cx, prevY, cx, y, x, y)
                            fillPath.cubicTo(cx, prevY, cx, y, x, y)
                        }
                    }

                    fillPath.lineTo(w, topPad + plotH)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(fillTop, Color.Transparent),
                            startY = topPad,
                            endY = topPad + plotH
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = lineColor,
                        style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    val lastY = topPad + plotH - ((values.last().coerceAtLeast(0f) / maxVal) * plotH)
                    drawCircle(color = lineColor.copy(alpha = 0.28f), radius = 9f, center = Offset(w - 2f, lastY))
                    drawCircle(color = lineColor, radius = 4f, center = Offset(w - 2f, lastY))
                }

                drawSeries(uploadSeriesKbps, colors.signalEmerald, colors.signalEmerald.copy(alpha = 0.14f))
                drawSeries(downloadSeriesKbps, colors.accentCyan, colors.accentCyan.copy(alpha = 0.18f))
            }

            // Peak scale annotation
            Text(
                text = formatThroughput(maxVal),
                style = NexusTypography.monoSmall,
                color = colors.textMuted,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 4.dp)
            )
        }
    }
}

/**
 * Optical Rx power range bar showing GPON health (-32 dBm to 0 dBm, optimal -25 to -8 dBm).
 */
@Composable
fun OpticalSignalGauge(
    rxPowerDbm: Double,
    modifier: Modifier = Modifier
) {
    val colors = NexusTheme.colors
    val clamped = rxPowerDbm.coerceIn(-32.0, 0.0)
    val fraction = ((clamped + 32.0) / 32.0).toFloat()
    val statusColor = when {
        rxPowerDbm in -25.0..-8.0 -> colors.signalEmerald
        rxPowerDbm in -28.0..-25.0 || rxPowerDbm in -8.0..-4.0 -> colors.telemetryAmber
        else -> colors.alertCrimson
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
        ) {
            val h = 6.dp.toPx()
            val y = (size.height - h) / 2f
            drawLine(
                color = colors.hairlineStrong,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = h,
                cap = StrokeCap.Round
            )
            // Optimal GPON window (-25 dBm to -8 dBm)
            val optStart = ((32.0 - 25.0) / 32.0).toFloat() * size.width
            val optEnd = ((32.0 - 8.0) / 32.0).toFloat() * size.width
            drawLine(
                color = colors.signalEmerald.copy(alpha = 0.28f),
                start = Offset(optStart, size.height / 2f),
                end = Offset(optEnd, size.height / 2f),
                strokeWidth = h
            )
            // Marker dot
            val x = (fraction * size.width).coerceIn(6f, size.width - 6f)
            drawCircle(color = statusColor, radius = 6.dp.toPx(), center = Offset(x, size.height / 2f))
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("-32 dBm", style = NexusTypography.monoSmall, color = colors.textMuted)
            Text("Optimal -25..-8 dBm", style = NexusTypography.monoSmall, color = colors.signalEmerald)
            Text("0 dBm", style = NexusTypography.monoSmall, color = colors.textMuted)
        }
    }
}

fun formatThroughput(kbps: Float): String = when {
    kbps >= 1000f -> "%.1f Mbps".format(kbps / 1000f)
    else -> "%.0f Kbps".format(kbps.coerceAtLeast(0f))
}

fun formatBytes(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L).toDouble()
    return when {
        b >= 1_073_741_824.0 -> "%.2f GB".format(b / 1_073_741_824.0)
        b >= 1_048_576.0 -> "%.1f MB".format(b / 1_048_576.0)
        b >= 1024.0 -> "%.0f KB".format(b / 1024.0)
        else -> "${bytes.coerceAtLeast(0L)} B"
    }
}

fun formatUptime(seconds: Long): String {
    if (seconds <= 0L) return "—"
    val d = seconds / 86400
    val h = (seconds % 86400) / 3600
    val m = (seconds % 3600) / 60
    return when {
        d > 0 -> "${d}d ${h}h ${m}m"
        h > 0 -> "${h}h ${m}m"
        else -> "${m}m ${seconds % 60}s"
    }
}
