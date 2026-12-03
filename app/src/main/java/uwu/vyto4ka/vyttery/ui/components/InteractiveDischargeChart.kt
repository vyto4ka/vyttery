package uwu.vyto4ka.vyttery.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import uwu.vyto4ka.vyttery.R
import uwu.vyto4ka.vyttery.domain.engine.DischargeCurveGeometry
import uwu.vyto4ka.vyttery.domain.engine.SlotAndDrainCalculator
import uwu.vyto4ka.vyttery.domain.model.BatteryPoint
import uwu.vyto4ka.vyttery.domain.model.ChargeSegment
import uwu.vyto4ka.vyttery.domain.model.TimeSlotSummary
import uwu.vyto4ka.vyttery.ui.theme.LocalVytteryColors
import uwu.vyto4ka.vyttery.ui.util.DurationFormatters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/**
 * Pixel-Battery-inspired interactive discharge chart:
 * - Divided into clickable 2-hour slots; tapping a slot filters Apps & System below, tapping again clears.
 * - Daytime short top-ups rendered with muted green diagonal hatching and dashed curve segments.
 */
@Composable
fun InteractiveDischargeChartCard(
    cycleStartEpochMs: Long,
    cycleEndOrNowEpochMs: Long,
    startLevel: Int,
    currentLevel: Int,
    points: List<BatteryPoint>,
    chargeSegments: List<ChargeSegment>,
    slots: List<TimeSlotSummary>,
    selectedSlotIndex: Int?,
    onSelectSlot: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val ext = LocalVytteryColors.current
    val accentColor = MaterialTheme.colorScheme.primary
    val gridColor = ext.hairlineBorder
    val selectedBandColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    val selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val topUpColor = ext.chargingAccent

    val selectedSlot = selectedSlotIndex?.let { idx -> slots.firstOrNull { it.slotIndex == idx } }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        // Header row: title or selected 2h window chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (selectedSlot != null) {
                val rangeStr = DurationFormatters.formatSlotRange(
                    selectedSlot.startEpochMs,
                    selectedSlot.endEpochMs
                )
                val slotSot = DurationFormatters.formatCompactDuration(selectedSlot.screenOnMs, context)
                Text(
                    text = stringResource(R.string.chart_slot_selected, rangeStr, slotSot),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .clickable { onSelectSlot(null) }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.chart_clear_slot),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.chart_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (chargeSegments.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(topUpColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.chart_top_up_legend),
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.textMuted
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Plot + Y-axis labels
        val slotCount = slots.size.coerceAtLeast(1)
        val totalSpanMs = max(
            SlotAndDrainCalculator.SLOT_DURATION_MS,
            slotCount * SlotAndDrainCalculator.SLOT_DURATION_MS
        )
        val plotMaxTimeMs = minOf(
            cycleStartEpochMs + totalSpanMs,
            max(cycleStartEpochMs + 15 * 60_000L, cycleEndOrNowEpochMs)
        )
        val effectiveAxisSpanMs = max(60_000L, plotMaxTimeMs - cycleStartEpochMs).toFloat()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(slots.size, selectedSlotIndex, effectiveAxisSpanMs) {
                        detectTapGestures { tapOffset ->
                            if (slots.isEmpty() || size.width <= 0) return@detectTapGestures
                            val ratio = (tapOffset.x / size.width.toFloat()).coerceIn(0f, 0.9999f)
                            val tappedEpoch = cycleStartEpochMs + (ratio * effectiveAxisSpanMs).toLong()
                            val idx = SlotAndDrainCalculator
                                .slotIndexForTimestamp(cycleStartEpochMs, tappedEpoch)
                                .coerceIn(0, slots.lastIndex)
                            if (selectedSlotIndex == idx) {
                                onSelectSlot(null)
                            } else {
                                onSelectSlot(idx)
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val padTop = 6.dp.toPx()
                    val padBottom = 6.dp.toPx()
                    val plotH = (h - padTop - padBottom).coerceAtLeast(10f)

                    fun xFor(epochMs: Long): Float {
                        val r = ((epochMs - cycleStartEpochMs).toFloat() / effectiveAxisSpanMs).coerceIn(0f, 1f)
                        return r * w
                    }

                    fun yFor(level: Int): Float {
                        return padTop + (1f - level.coerceIn(0, 100) / 100f) * plotH
                    }

                    // 1) Horizontal reference lines (100%, 50%, 0%)
                    val strokeThin = 1.dp.toPx()
                    listOf(100, 50, 0).forEach { pct ->
                        val y = yFor(pct)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(w, y),
                            strokeWidth = strokeThin
                        )
                    }

                    // 2) 2-hour vertical slot dividers & active slot highlight
                    val dashGrid = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f)
                    slots.forEach { slot ->
                        val xStart = xFor(slot.startEpochMs)
                        val xEnd = xFor(minOf(slot.endEpochMs, plotMaxTimeMs))
                        if (slot.slotIndex > 0 && xStart > 1f && xStart < w - 1f) {
                            drawLine(
                                color = gridColor,
                                start = Offset(xStart, padTop),
                                end = Offset(xStart, padTop + plotH),
                                strokeWidth = strokeThin,
                                pathEffect = dashGrid
                            )
                        }
                        if (selectedSlotIndex == slot.slotIndex) {
                            val boxW = max(8.dp.toPx(), xEnd - xStart)
                            drawRoundRect(
                                color = selectedBandColor,
                                topLeft = Offset(xStart, padTop),
                                size = Size(boxW, plotH),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            )
                            drawRoundRect(
                                color = selectedBorderColor,
                                topLeft = Offset(xStart, padTop),
                                size = Size(boxW, plotH),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                    }

                    // 3) Daytime top-up hatched regions
                    chargeSegments.forEach { seg ->
                        val segEnd = minOf(seg.endEpochMs ?: plotMaxTimeMs, plotMaxTimeMs)
                        val x1 = xFor(seg.startEpochMs)
                        val x2 = max(x1 + 4.dp.toPx(), xFor(segEnd))
                        clipRect(left = x1, top = padTop, right = x2, bottom = padTop + plotH) {
                            drawRect(
                                color = topUpColor.copy(alpha = 0.12f),
                                topLeft = Offset(x1, padTop),
                                size = Size(x2 - x1, plotH)
                            )
                            val hatchStep = 10.dp.toPx()
                            var hx = x1 - plotH
                            while (hx < x2 + plotH) {
                                drawLine(
                                    color = topUpColor.copy(alpha = 0.34f),
                                    start = Offset(hx, padTop + plotH),
                                    end = Offset(hx + plotH, padTop),
                                    strokeWidth = 1.2.dp.toPx()
                                )
                                hx += hatchStep
                            }
                        }
                    }

                    // 4) Smooth discharge curve + tonal fill
                    val effectivePts = if (points.size >= 2) {
                        points.sortedBy { it.epochMs }
                    } else {
                        listOf(
                            BatteryPoint(cycleStartEpochMs, startLevel, false, true, 0, 280),
                            BatteryPoint(plotMaxTimeMs, currentLevel, false, true, 0, 280)
                        )
                    }

                    val smoothCurve = DischargeCurveGeometry.buildSmoothPath(
                        points = effectivePts,
                        xFor = ::xFor,
                        yFor = ::yFor,
                        minY = padTop,
                        maxY = padTop + plotH,
                        simplifyTolerancePx = max(2.dp.toPx(), plotH * 0.015f)
                    )
                    val linePath = Path()
                    val fillPath = Path()
                    val first = smoothCurve.start
                    linePath.moveTo(first.x, first.y)
                    fillPath.moveTo(first.x, padTop + plotH)
                    fillPath.lineTo(first.x, first.y)

                    for (seg in smoothCurve.segments) {
                        linePath.cubicTo(seg.c1x, seg.c1y, seg.c2x, seg.c2y, seg.endX, seg.endY)
                        fillPath.cubicTo(seg.c1x, seg.c1y, seg.c2x, seg.c2y, seg.endX, seg.endY)
                    }

                    val last = smoothCurve.end
                    fillPath.lineTo(last.x, padTop + plotH)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.22f),
                                accentColor.copy(alpha = 0.02f)
                            ),
                            startY = padTop,
                            endY = padTop + plotH
                        )
                    )

                    val curveStroke = 2.6.dp.toPx()
                    drawPath(
                        path = linePath,
                        color = accentColor,
                        style = Stroke(
                            width = curveStroke,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )

                    // 5) Dashed green overlay over top-up intervals
                    if (chargeSegments.isNotEmpty()) {
                        val chargeDash = PathEffect.dashPathEffect(
                            floatArrayOf(5.dp.toPx(), 4.dp.toPx()),
                            0f
                        )
                        chargeSegments.forEach { seg ->
                            val segEnd = minOf(seg.endEpochMs ?: plotMaxTimeMs, plotMaxTimeMs)
                            val x1 = xFor(seg.startEpochMs)
                            val x2 = max(x1 + 4.dp.toPx(), xFor(segEnd))
                            clipRect(left = x1, top = 0f, right = x2, bottom = h) {
                                drawPath(
                                    path = linePath,
                                    color = topUpColor,
                                    style = Stroke(
                                        width = curveStroke,
                                        cap = StrokeCap.Round,
                                        pathEffect = chargeDash
                                    )
                                )
                            }
                        }
                    }

                    // 6) Current endpoint marker
                    val dotR = 4.dp.toPx()
                    val clampedEndX = last.x.coerceIn(dotR, w - dotR)
                    drawCircle(
                        color = accentColor,
                        radius = dotR,
                        center = Offset(clampedEndX, last.y)
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Right-aligned tabular Y-axis labels (100%, 50%, 0%)
            Column(
                modifier = Modifier
                    .width(36.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = "100%",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textMuted,
                    textAlign = TextAlign.End
                )
                Text(
                    text = "50%",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textMuted,
                    textAlign = TextAlign.End
                )
                Text(
                    text = "0%",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textMuted,
                    textAlign = TextAlign.End
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Bottom X-axis time ticks
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val midEpoch = cycleStartEpochMs + (effectiveAxisSpanMs * 0.5f).toLong()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 44.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = timeFmt.format(Date(cycleStartEpochMs)),
                style = MaterialTheme.typography.labelSmall,
                color = ext.textMuted
            )
            if (effectiveAxisSpanMs >= 3_600_000f) {
                Text(
                    text = timeFmt.format(Date(midEpoch)),
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textMuted
                )
            }
            Text(
                text = timeFmt.format(Date(plotMaxTimeMs)),
                style = MaterialTheme.typography.labelSmall,
                color = ext.textMuted
            )
        }

        if (slots.size >= 2 && selectedSlot == null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.chart_hint_tap_slot),
                style = MaterialTheme.typography.labelSmall,
                color = ext.textMuted
            )
        }
    }
}
