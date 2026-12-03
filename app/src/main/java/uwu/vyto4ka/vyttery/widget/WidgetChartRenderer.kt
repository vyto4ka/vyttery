package uwu.vyto4ka.vyttery.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import uwu.vyto4ka.vyttery.domain.engine.DischargeCurveGeometry
import uwu.vyto4ka.vyttery.domain.model.BatteryPoint
import uwu.vyto4ka.vyttery.domain.model.ChargeSegment
import kotlin.math.max
import kotlin.math.min

/**
 * Renders crisp anti-aliased ring gauges (for 1×1) and discharge curves (for 2×2, 4×2, 4×3)
 * into Bitmaps sized specifically for each widget's `SizeF`.
 * Follows 07-ui-unslop: calm neutral tracks, single dynamic accent, muted green top-up hatching, zero glow.
 */
object WidgetChartRenderer {

    fun renderRingGauge(
        sizePx: Int,
        levelPercent: Int,
        accentColor: Int,
        trackColor: Int
    ): Bitmap {
        val safeSize = sizePx.coerceIn(64, 512)
        val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val strokeWidth = (safeSize * 0.105f).coerceAtLeast(6f)
        val inset = strokeWidth / 2f + safeSize * 0.04f
        val oval = RectF(inset, inset, safeSize - inset, safeSize - inset)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            color = trackColor
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(oval, 0f, 360f, false, trackPaint)

        val clamped = levelPercent.coerceIn(0, 100)
        if (clamped > 0) {
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth
                color = accentColor
                strokeCap = Paint.Cap.ROUND
            }
            val sweep = (clamped / 100f) * 360f
            canvas.drawArc(oval, -90f, sweep, false, arcPaint)
        }

        return bitmap
    }

    fun renderDischargeCurve(
        widthPx: Int,
        heightPx: Int,
        startEpochMs: Long,
        endEpochMs: Long,
        startLevel: Int,
        currentLevel: Int,
        points: List<BatteryPoint>,
        chargeSegments: List<ChargeSegment>,
        accentColor: Int,
        topUpColor: Int,
        gridColor: Int,
        showGridLines: Boolean
    ): Bitmap {
        val w = widthPx.coerceIn(120, 1200)
        val h = heightPx.coerceIn(48, 600)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val padX = w * 0.025f
        val padTop = h * 0.10f
        val padBottom = h * 0.10f
        val plotW = (w - padX * 2f).coerceAtLeast(10f)
        val plotH = (h - padTop - padBottom).coerceAtLeast(10f)

        val minTime = startEpochMs
        val maxTime = max(startEpochMs + 60_000L, endEpochMs)
        val spanMs = (maxTime - minTime).toFloat()

        fun xFor(epochMs: Long): Float {
            val ratio = ((epochMs - minTime).toFloat() / spanMs).coerceIn(0f, 1f)
            return padX + ratio * plotW
        }

        fun yFor(level: Int): Float {
            val clamped = level.coerceIn(0, 100)
            return padTop + (1f - clamped / 100f) * plotH
        }

        // Subtle horizontal baseline & 50% reference line on medium/large widgets
        if (showGridLines) {
            val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = max(1f, h * 0.012f)
                color = gridColor
            }
            canvas.drawLine(padX, yFor(100), padX + plotW, yFor(100), gridPaint)
            canvas.drawLine(padX, yFor(50), padX + plotW, yFor(50), gridPaint)
            canvas.drawLine(padX, yFor(0), padX + plotW, yFor(0), gridPaint)
        }

        // Hatched muted-green zones for daytime short top-ups
        if (chargeSegments.isNotEmpty()) {
            val zoneFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = ColorUtils.setAlphaComponent(topUpColor, 34)
            }
            val hatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = max(1.2f, h * 0.015f)
                color = ColorUtils.setAlphaComponent(topUpColor, 85)
            }
            for (seg in chargeSegments) {
                val segEnd = seg.endEpochMs ?: maxTime
                val x1 = xFor(seg.startEpochMs)
                val x2 = max(x1 + 3f, xFor(segEnd))
                canvas.save()
                canvas.clipRect(x1, padTop, x2, padTop + plotH)
                canvas.drawRect(x1, padTop, x2, padTop + plotH, zoneFillPaint)
                val step = max(8f, h * 0.14f)
                var hx = x1 - plotH
                while (hx < x2 + plotH) {
                    canvas.drawLine(hx, padTop + plotH, hx + plotH, padTop, hatchPaint)
                    hx += step
                }
                canvas.restore()
            }
        }

        val effectivePoints = if (points.size >= 2) {
            points.sortedBy { it.epochMs }
        } else {
            listOf(
                BatteryPoint(minTime, startLevel, isCharging = false, screenOn = true, currentMa = 0, temperatureDeciC = 280),
                BatteryPoint(maxTime, currentLevel, isCharging = false, screenOn = true, currentMa = 0, temperatureDeciC = 280)
            )
        }

        val smoothCurve = DischargeCurveGeometry.buildSmoothPath(
            points = effectivePoints,
            xFor = ::xFor,
            yFor = ::yFor,
            minY = padTop,
            maxY = padTop + plotH,
            simplifyTolerancePx = max(1.6f, plotH * 0.016f)
        )

        // Smooth curve path + subtle vertical tonal area fill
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

        val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f,
                padTop,
                0f,
                padTop + plotH,
                ColorUtils.setAlphaComponent(accentColor, 52),
                ColorUtils.setAlphaComponent(accentColor, 4),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(fillPath, areaPaint)

        val strokePx = (min(w, h) * 0.032f).coerceIn(2.4f, 5.5f)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = accentColor
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(linePath, linePaint)

        // Overlay dashed green stroke specifically over charging intervals
        if (chargeSegments.isNotEmpty()) {
            val dashedChargePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx
                color = topUpColor
                strokeCap = Paint.Cap.ROUND
                pathEffect = DashPathEffect(floatArrayOf(strokePx * 2.2f, strokePx * 1.6f), 0f)
            }
            for (seg in chargeSegments) {
                val segEnd = seg.endEpochMs ?: maxTime
                val x1 = xFor(seg.startEpochMs)
                val x2 = max(x1 + 3f, xFor(segEnd))
                canvas.save()
                canvas.clipRect(x1, 0f, x2, h.toFloat())
                canvas.drawPath(linePath, dashedChargePaint)
                canvas.restore()
            }
        }

        // End point indicator dot
        val dotRadius = (strokePx * 1.25f).coerceIn(3.5f, 7f)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = accentColor
        }
        canvas.drawCircle(last.x.coerceIn(padX + dotRadius, w - padX - dotRadius), last.y, dotRadius, dotPaint)

        return bitmap
    }
}
