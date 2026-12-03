package uwu.vyto4ka.vyttery.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uwu.vyto4ka.vyttery.domain.engine.DischargeCurveGeometry
import uwu.vyto4ka.vyttery.domain.model.BatteryPoint
import kotlin.math.abs
import kotlin.math.roundToInt

class DischargeCurveGeometryTest {

    @Test
    fun steadyQuantizedDischargeSimplifiesToStraightLineWithoutWobble() {
        val t0 = 1_700_000_000_000L
        val durationMs = 15 * 3_600_000L
        // 5-minute ticks quantized to integer 1% battery steps (100% -> 17%)
        val stepCount = 180
        val points = (0..stepCount).map { i ->
            val frac = i.toDouble() / stepCount
            val level = (100.0 - frac * 83.0).roundToInt()
            BatteryPoint(
                epochMs = t0 + (frac * durationMs).toLong(),
                level = level,
                isCharging = false,
                screenOn = true,
                currentMa = -350,
                temperatureDeciC = 300
            )
        }

        val width = 900f
        val padTop = 18f
        val plotH = 468f
        fun xFor(t: Long): Float = ((t - t0).toFloat() / durationMs.toFloat()) * width
        fun yFor(level: Int): Float = padTop + (1f - level / 100f) * plotH

        val curve = DischargeCurveGeometry.buildSmoothPath(
            points = points,
            xFor = ::xFor,
            yFor = ::yFor,
            minY = padTop,
            maxY = padTop + plotH,
            simplifyTolerancePx = plotH * 0.015f
        )

        // 181 integer-quantized points along a steady ramp should collapse to a single segment
        assertEquals(1, curve.segments.size)
        val seg = curve.segments.single()
        val expectedSlope = (curve.end.y - curve.start.y) / (curve.end.x - curve.start.x)
        val c1ExpectedY = curve.start.y + expectedSlope * (seg.c1x - curve.start.x)
        val c2ExpectedY = curve.start.y + expectedSlope * (seg.c2x - curve.start.x)

        assertEquals(c1ExpectedY, seg.c1y, 0.05f)
        assertEquals(c2ExpectedY, seg.c2y, 0.05f)
    }

    @Test
    fun monotoneSplinePreservesTopUpCornerAndNeverOvershootsBounds() {
        val t0 = 1_700_000_000_000L
        val points = listOf(
            BatteryPoint(t0, 100, false, true, -350, 300),
            BatteryPoint(t0 + 2 * 3_600_000L, 100, false, false, -20, 270),
            BatteryPoint(t0 + 4 * 3_600_000L, 60, false, true, -500, 320),
            BatteryPoint(t0 + 5 * 3_600_000L, 35, true, false, 2800, 340),
            BatteryPoint(t0 + 5 * 3_600_000L + 30 * 60_000L, 58, false, true, -380, 330),
            BatteryPoint(t0 + 8 * 3_600_000L, 0, false, true, -420, 310)
        )
        val spanMs = 8 * 3_600_000f
        val padTop = 10f
        val plotH = 400f
        fun xFor(t: Long): Float = ((t - t0).toFloat() / spanMs) * 800f
        fun yFor(level: Int): Float = padTop + (1f - level / 100f) * plotH

        val curve = DischargeCurveGeometry.buildSmoothPath(
            points = points,
            xFor = ::xFor,
            yFor = ::yFor,
            minY = padTop,
            maxY = padTop + plotH,
            simplifyTolerancePx = plotH * 0.015f
        )

        assertTrue(curve.segments.size >= 3)
        // Control points must stay strictly within [minY, maxY]
        for (seg in curve.segments) {
            assertTrue("c1y out of bounds: ${seg.c1y}", seg.c1y in padTop..(padTop + plotH))
            assertTrue("c2y out of bounds: ${seg.c2y}", seg.c2y in padTop..(padTop + plotH))
        }

        // Top-up trough (35%) and peak (58%) must be preserved as exact vertices
        val troughY = yFor(35)
        val peakY = yFor(58)
        assertTrue(curve.segments.any { abs(it.endY - troughY) < 0.01f })
        assertTrue(curve.segments.any { abs(it.endY - peakY) < 0.01f })
    }
}
