package uwu.vyto4ka.vyttery.domain.engine

import uwu.vyto4ka.vyttery.domain.model.AppDrainItem
import uwu.vyto4ka.vyttery.domain.model.BatteryPoint
import uwu.vyto4ka.vyttery.domain.model.ChargeSegment
import uwu.vyto4ka.vyttery.domain.model.PercentMode
import uwu.vyto4ka.vyttery.domain.model.RawAppUsageSlice
import uwu.vyto4ka.vyttery.domain.model.RawSystemUsageSlice
import uwu.vyto4ka.vyttery.domain.model.SystemCategoryType
import uwu.vyto4ka.vyttery.domain.model.SystemDrainItem
import uwu.vyto4ka.vyttery.domain.model.TimeSlotSummary

/**
 * Splits a cycle into 2-hour selectable Pixel-style time slots and computes
 * per-app and per-system percentages in either REAL_BATTERY or SHARE_100 mode.
 */
object SlotAndDrainCalculator {

    const val SLOT_DURATION_MS: Long = 2L * 3_600_000L // 2 hours

    fun slotIndexForTimestamp(cycleStartEpochMs: Long, timestampMs: Long): Int {
        if (timestampMs <= cycleStartEpochMs) return 0
        return ((timestampMs - cycleStartEpochMs) / SLOT_DURATION_MS).toInt().coerceAtLeast(0)
    }

    fun buildTimeSlots(
        cycleStartEpochMs: Long,
        cycleEndOrNowEpochMs: Long,
        startLevel: Int,
        points: List<BatteryPoint>,
        chargeSegments: List<ChargeSegment>
    ): List<TimeSlotSummary> {
        val safeEnd = maxOf(cycleStartEpochMs + 1_000L, cycleEndOrNowEpochMs)
        val totalSlots = (((safeEnd - cycleStartEpochMs - 1L) / SLOT_DURATION_MS) + 1L)
            .toInt()
            .coerceIn(1, 168) // up to 14 days

        val sortedPoints = points.sortedBy { it.epochMs }
        val result = ArrayList<TimeSlotSummary>(totalSlots)
        var carryLevel = sortedPoints.firstOrNull()?.level ?: startLevel

        for (index in 0 until totalSlots) {
            val slotStart = cycleStartEpochMs + index * SLOT_DURATION_MS
            val slotEnd = minOf(safeEnd, slotStart + SLOT_DURATION_MS)
            val inSlot = sortedPoints.filter { it.epochMs in slotStart..slotEnd }

            val slotStartLevel = inSlot.firstOrNull()?.level ?: carryLevel
            val slotEndLevel = inSlot.lastOrNull()?.level ?: slotStartLevel
            carryLevel = slotEndLevel

            // Calculate discharged % and SoT inside this 2-hour window
            var drained = 0
            var screenOnMs = 0L
            var prevPoint: BatteryPoint? = sortedPoints.lastOrNull { it.epochMs < slotStart }

            for (pt in inSlot) {
                val prev = prevPoint
                if (prev != null) {
                    val segStart = maxOf(prev.epochMs, slotStart)
                    val segEnd = minOf(pt.epochMs, slotEnd)
                    if (segEnd > segStart && !prev.isCharging && !pt.isCharging) {
                        if (prev.screenOn) {
                            screenOnMs += (segEnd - segStart)
                        }
                        if (pt.level < prev.level) {
                            drained += (prev.level - pt.level)
                        }
                    }
                }
                prevPoint = pt
            }

            if (drained == 0 && slotStartLevel > slotEndLevel) {
                drained = slotStartLevel - slotEndLevel
            }

            val overlappingCharges = chargeSegments.filter { seg ->
                val segEnd = seg.endEpochMs ?: safeEnd
                seg.startEpochMs < slotEnd && segEnd > slotStart
            }
            val topUpGain = overlappingCharges.sumOf { it.gainedPercent }

            result += TimeSlotSummary(
                slotIndex = index,
                startEpochMs = slotStart,
                endEpochMs = slotEnd,
                startLevel = slotStartLevel,
                endLevel = slotEndLevel,
                drainedPercent = drained,
                screenOnMs = screenOnMs,
                hasTopUp = overlappingCharges.isNotEmpty(),
                topUpGainPercent = topUpGain
            )
        }
        return result
    }

    fun calculateAppDrain(
        slices: List<RawAppUsageSlice>,
        selectedSlotIndex: Int?,
        targetDischargedPercent: Int,
        percentMode: PercentMode,
        showSystemApps: Boolean
    ): List<AppDrainItem> {
        val filteredSlices = if (selectedSlotIndex != null) {
            slices.filter { it.slotIndex == selectedSlotIndex }
        } else {
            slices
        }

        if (filteredSlices.isEmpty()) return emptyList()

        data class Agg(
            val packageName: String,
            val label: String,
            val isSystemApp: Boolean,
            val isHiddenCoreSystem: Boolean,
            var screenMs: Long = 0L,
            var bgMs: Long = 0L,
            var mah: Float = 0f
        )

        val map = LinkedHashMap<String, Agg>()
        for (s in filteredSlices) {
            val agg = map.getOrPut(s.packageName) {
                Agg(
                    packageName = s.packageName,
                    label = s.label,
                    isSystemApp = s.isSystemApp,
                    isHiddenCoreSystem = s.isHiddenCoreSystem
                )
            }
            agg.screenMs += s.screenTimeMs
            agg.bgMs += s.backgroundTimeMs
            agg.mah += s.rawPowerWeightMah.coerceAtLeast(0f)
        }

        // Compute total weight BEFORE hiding Launcher/SystemUI so real % share stays physically accurate,
        // or normalize visible items cleanly in SHARE_100 mode.
        val noticeable = map.values.filter { item ->
            val hasNoticeableActivity = item.screenMs >= 15_000L ||
                item.bgMs >= 60_000L ||
                item.mah >= 1.5f
            hasNoticeableActivity && (showSystemApps || !item.isHiddenCoreSystem)
        }

        if (noticeable.isEmpty()) return emptyList()

        val weights = noticeable.map { item ->
            if (item.mah > 0.01f) {
                item.mah
            } else {
                // Fallback time-weighted energy proxy: screen active ~4.5x heavier than background active
                (item.screenMs / 60_000f) * 4.5f + (item.bgMs / 60_000f) * 1.0f
            }
        }
        val totalWeight = weights.sum()
        val scaleTarget = when (percentMode) {
            PercentMode.REAL_BATTERY -> targetDischargedPercent.coerceAtLeast(0).toFloat()
            PercentMode.SHARE_100 -> if (totalWeight > 0f) 100f else 0f
        }

        return noticeable.mapIndexed { idx, item ->
            val share = if (totalWeight > 0f) (weights[idx] / totalWeight) * scaleTarget else 0f
            AppDrainItem(
                packageName = item.packageName,
                label = item.label,
                isSystemApp = item.isSystemApp,
                screenTimeMs = item.screenMs,
                backgroundTimeMs = item.bgMs,
                estimatedMah = item.mah,
                displayPercent = share
            )
        }.sortedWith(
            compareByDescending<AppDrainItem> { it.displayPercent }
                .thenByDescending { it.screenTimeMs }
                .thenByDescending { it.backgroundTimeMs }
        )
    }

    fun calculateSystemDrain(
        slices: List<RawSystemUsageSlice>,
        selectedSlotIndex: Int?,
        targetDischargedPercent: Int,
        percentMode: PercentMode
    ): List<SystemDrainItem> {
        val filteredSlices = if (selectedSlotIndex != null) {
            slices.filter { it.slotIndex == selectedSlotIndex }
        } else {
            slices
        }

        if (filteredSlices.isEmpty()) return emptyList()

        data class SysAgg(
            val category: SystemCategoryType,
            var activeMs: Long = 0L,
            var mah: Float = 0f,
            var weightedSecondarySum: Long = 0L,
            var secondaryWeightCount: Int = 0
        )

        val map = LinkedHashMap<SystemCategoryType, SysAgg>()
        for (s in filteredSlices) {
            val agg = map.getOrPut(s.category) { SysAgg(s.category) }
            agg.activeMs += s.activeDurationMs
            agg.mah += s.rawPowerWeightMah.coerceAtLeast(0f)
            if (s.secondaryRatioPercent != null) {
                agg.weightedSecondarySum += s.secondaryRatioPercent
                agg.secondaryWeightCount += 1
            }
        }

        // Always keep core Pixel categories visible if recorded; optional categories (BT/Hotspot) only when active
        val coreCategories = setOf(
            SystemCategoryType.SCREEN,
            SystemCategoryType.MOBILE_NETWORK,
            SystemCategoryType.WIFI,
            SystemCategoryType.CPU_OS,
            SystemCategoryType.IDLE_DEEP_SLEEP
        )
        val visible = map.values.filter { agg ->
            agg.category in coreCategories || agg.activeMs >= 60_000L || agg.mah >= 1.0f
        }
        if (visible.isEmpty()) return emptyList()

        val weights = visible.map { agg ->
            if (agg.mah > 0.01f) {
                agg.mah
            } else {
                val mins = agg.activeMs / 60_000f
                when (agg.category) {
                    SystemCategoryType.SCREEN -> mins * 5.2f
                    SystemCategoryType.MOBILE_NETWORK -> mins * 2.8f
                    SystemCategoryType.HOTSPOT -> mins * 3.5f
                    SystemCategoryType.WIFI -> mins * 1.1f
                    SystemCategoryType.CPU_OS -> mins * 1.8f
                    SystemCategoryType.BLUETOOTH -> mins * 0.6f
                    SystemCategoryType.IDLE_DEEP_SLEEP -> mins * 0.25f
                }
            }
        }
        val totalWeight = weights.sum()
        val scaleTarget = when (percentMode) {
            PercentMode.REAL_BATTERY -> targetDischargedPercent.coerceAtLeast(0).toFloat()
            PercentMode.SHARE_100 -> if (totalWeight > 0f) 100f else 0f
        }

        return visible.mapIndexed { idx, agg ->
            val share = if (totalWeight > 0f) (weights[idx] / totalWeight) * scaleTarget else 0f
            val avgSecondary = if (agg.secondaryWeightCount > 0) {
                (agg.weightedSecondarySum / agg.secondaryWeightCount).toInt().coerceIn(0, 100)
            } else {
                null
            }
            SystemDrainItem(
                category = agg.category,
                activeDurationMs = agg.activeMs,
                secondaryRatioPercent = avgSecondary,
                estimatedMah = agg.mah,
                displayPercent = share
            )
        }.sortedByDescending { it.displayPercent }
    }
}
