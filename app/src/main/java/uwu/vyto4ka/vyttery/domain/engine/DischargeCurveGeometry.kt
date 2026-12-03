package uwu.vyto4ka.vyttery.domain.engine

import uwu.vyto4ka.vyttery.domain.model.BatteryPoint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure-Kotlin geometry pipeline for battery discharge/charge curves:
 * 1) Splits telemetry into contiguous charging/discharging runs so top-up corners stay exact.
 * 2) Simplifies 1%-quantized staircase jitter with Ramer-Douglas-Peucker in plot coordinates.
 * 3) Fits a monotone cubic Hermite spline (Fritsch-Carlson / Brodlie weighted harmonic slopes)
 *    so steady drain renders as a clean straight line and slope transitions stay C1-smooth
 *    without horizontal S-wobble or 0%..100% overshoot.
 */
object DischargeCurveGeometry {

    data class ChartVertex(
        val x: Float,
        val y: Float
    )

    data class CubicSegment(
        val c1x: Float,
        val c1y: Float,
        val c2x: Float,
        val c2y: Float,
        val endX: Float,
        val endY: Float
    )

    data class SmoothCurvePath(
        val start: ChartVertex,
        val segments: List<CubicSegment>
    ) {
        val end: ChartVertex
            get() = segments.lastOrNull()?.let { ChartVertex(it.endX, it.endY) } ?: start
    }

    fun buildSmoothPath(
        points: List<BatteryPoint>,
        xFor: (Long) -> Float,
        yFor: (Int) -> Float,
        minY: Float,
        maxY: Float,
        simplifyTolerancePx: Float
    ): SmoothCurvePath {
        require(points.isNotEmpty()) { "points must not be empty" }

        val sorted = points.sortedBy { it.epochMs }
        if (sorted.size == 1) {
            val v = ChartVertex(xFor(sorted[0].epochMs), yFor(sorted[0].level))
            return SmoothCurvePath(start = v, segments = emptyList())
        }

        // Partition into contiguous runs by charging state, sharing boundary vertices for continuity
        val runs = mutableListOf<List<ChartVertex>>()
        var currentRun = mutableListOf<ChartVertex>()
        var currentCharging = sorted[0].isCharging
        currentRun.add(ChartVertex(xFor(sorted[0].epochMs), yFor(sorted[0].level)))

        for (i in 1 until sorted.size) {
            val pt = sorted[i]
            val vertex = ChartVertex(xFor(pt.epochMs), yFor(pt.level))
            if (pt.isCharging != currentCharging) {
                currentRun.add(vertex)
                runs.add(currentRun)
                currentRun = mutableListOf(vertex)
                currentCharging = pt.isCharging
            } else {
                currentRun.add(vertex)
            }
        }
        if (currentRun.size >= 2) {
            runs.add(currentRun)
        }

        val allSegments = mutableListOf<CubicSegment>()
        var pathStart = ChartVertex(xFor(sorted.first().epochMs), yFor(sorted.first().level))
        var hasStart = false

        for (rawRun in runs) {
            val deduped = deduplicateCloseX(rawRun)
            val simplified = if (simplifyTolerancePx > 0f && deduped.size > 2) {
                simplifyRdp(deduped, simplifyTolerancePx)
            } else {
                deduped
            }
            if (!hasStart) {
                pathStart = simplified.first()
                hasStart = true
            }
            if (simplified.size >= 2) {
                allSegments.addAll(fitMonotoneCubicSegments(simplified, minY, maxY))
            }
        }

        return SmoothCurvePath(start = pathStart, segments = allSegments)
    }

    internal fun deduplicateCloseX(
        vertices: List<ChartVertex>,
        minDeltaX: Float = 0.5f
    ): List<ChartVertex> {
        if (vertices.size <= 2) return vertices
        val out = mutableListOf<ChartVertex>()
        out.add(vertices.first())
        for (i in 1 until vertices.lastIndex) {
            val v = vertices[i]
            if (v.x - out.last().x >= minDeltaX) {
                out.add(v)
            } else {
                // Keep the latest level reading at essentially the same pixel X
                out[out.lastIndex] = v
            }
        }
        val last = vertices.last()
        if (last.x - out.last().x < minDeltaX && out.size > 1) {
            out[out.lastIndex] = last
        } else if (last != out.last()) {
            out.add(last)
        }
        return out
    }

    internal fun simplifyRdp(
        vertices: List<ChartVertex>,
        epsilon: Float
    ): List<ChartVertex> {
        if (vertices.size <= 2) return vertices
        val first = vertices.first()
        val last = vertices.last()

        var maxDist = -1f
        var maxIdx = 0
        for (i in 1 until vertices.lastIndex) {
            val d = perpendicularDistance(vertices[i], first, last)
            if (d > maxDist) {
                maxDist = d
                maxIdx = i
            }
        }

        return if (maxDist > epsilon) {
            val left = simplifyRdp(vertices.subList(0, maxIdx + 1), epsilon)
            val right = simplifyRdp(vertices.subList(maxIdx, vertices.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(first, last)
        }
    }

    private fun perpendicularDistance(
        p: ChartVertex,
        a: ChartVertex,
        b: ChartVertex
    ): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-6f) {
            return hypot(p.x - a.x, p.y - a.y)
        }
        return abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / len
    }

    internal fun fitMonotoneCubicSegments(
        vertices: List<ChartVertex>,
        minY: Float,
        maxY: Float
    ): List<CubicSegment> {
        val n = vertices.size
        if (n < 2) return emptyList()

        val h = FloatArray(n - 1)
        val delta = FloatArray(n - 1)
        for (i in 0 until n - 1) {
            val dx = vertices[i + 1].x - vertices[i].x
            h[i] = dx
            delta[i] = if (abs(dx) > 1e-6f) (vertices[i + 1].y - vertices[i].y) / dx else 0f
        }

        val m = FloatArray(n)
        m[0] = delta[0]
        m[n - 1] = delta[n - 2]

        // Brodlie / Fritsch-Butland weighted harmonic mean for uneven intervals
        for (i in 1 until n - 1) {
            val dPrev = delta[i - 1]
            val dNext = delta[i]
            if (dPrev == 0f || dNext == 0f || (dPrev > 0f) != (dNext > 0f)) {
                m[i] = 0f
            } else {
                val w1 = 2f * h[i] + h[i - 1]
                val w2 = h[i] + 2f * h[i - 1]
                m[i] = (w1 + w2) / (w1 / dPrev + w2 / dNext)
            }
        }

        // Fritsch-Carlson monotonicity clamp (guarantees zero overshoot)
        for (i in 0 until n - 1) {
            val d = delta[i]
            if (abs(d) < 1e-6f) {
                m[i] = 0f
                m[i + 1] = 0f
            } else {
                val alpha = m[i] / d
                val beta = m[i + 1] / d
                val sumSq = alpha * alpha + beta * beta
                if (sumSq > 9f) {
                    val tau = 3f / sqrt(sumSq)
                    m[i] = tau * alpha * d
                    m[i + 1] = tau * beta * d
                }
            }
        }

        val safeMinY = minOf(minY, maxY)
        val safeMaxY = max(minY, maxY)
        val segments = ArrayList<CubicSegment>(n - 1)
        for (i in 0 until n - 1) {
            val p0 = vertices[i]
            val p1 = vertices[i + 1]
            val stepThird = h[i] / 3f
            val c1x = p0.x + stepThird
            val c1y = (p0.y + m[i] * stepThird).coerceIn(safeMinY, safeMaxY)
            val c2x = p1.x - stepThird
            val c2y = (p1.y - m[i + 1] * stepThird).coerceIn(safeMinY, safeMaxY)
            segments.add(
                CubicSegment(
                    c1x = c1x,
                    c1y = c1y,
                    c2x = c2x,
                    c2y = c2y,
                    endX = p1.x,
                    endY = p1.y
                )
            )
        }
        return segments
    }
}
