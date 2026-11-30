package uwu.vyto4ka.vyttery.domain.engine

import uwu.vyto4ka.vyttery.domain.model.ChargeSegment
import uwu.vyto4ka.vyttery.domain.model.CycleSummary
import uwu.vyto4ka.vyttery.domain.model.TopUpBehavior
import uwu.vyto4ka.vyttery.domain.model.UserSettings
import kotlin.math.abs

/**
 * Pure state machine managing autonomy cycles, charger pauses, daytime top-ups,
 * and automatic cycle resets on full/threshold unplug.
 */
object SessionEngine {

    sealed interface TransitionResult {
        data class Updated(
            val cycle: CycleSummary,
            val activeChargeSegment: ChargeSegment?,
            val closedChargeSegment: ChargeSegment? = null
        ) : TransitionResult

        data class ResetToNewCycle(
            val archivedCycle: CycleSummary,
            val closedChargeSegment: ChargeSegment?,
            val newCycle: CycleSummary
        ) : TransitionResult
    }

    data class SampleInput(
        val epochMs: Long,
        val level: Int,
        val isCharging: Boolean,
        val isStatusFull: Boolean,
        val isScreenOn: Boolean,
        val elapsedDeltaMs: Long,
        val deepSleepDeltaMs: Long,
        val currentMa: Int,
        val powerWatts: Float,
        val dischargedDeltaMah: Float
    )

    fun createInitialCycle(
        epochMs: Long,
        level: Int,
        isCharging: Boolean,
        resetThresholdPercent: Int
    ): Pair<CycleSummary, ChargeSegment?> {
        val clampedLevel = level.coerceIn(1, 100)
        val isFullStart = clampedLevel >= resetThresholdPercent
        val cycle = CycleSummary(
            id = 0L,
            startEpochMs = epochMs,
            endEpochMs = null,
            startLevel = clampedLevel,
            currentLevel = clampedLevel,
            lastDischargingLevel = clampedLevel,
            isPartialStart = !isFullStart,
            isPausedOnCharger = isCharging,
            screenOnTimeMs = 0L,
            screenOffTimeMs = 0L,
            deepSleepTimeMs = 0L,
            totalDischargedPercent = 0,
            totalTopUpPercent = 0,
            topUpCount = 0,
            dischargedMah = 0f
        )
        val segment = if (isCharging) {
            ChargeSegment(
                cycleId = 0L,
                startEpochMs = epochMs,
                endEpochMs = null,
                startLevel = clampedLevel,
                endLevel = clampedLevel,
                peakCurrentMa = abs(currentMaOrZero(0)),
                avgPowerWatts = 0f
            )
        } else {
            null
        }
        return cycle to segment
    }

    private fun currentMaOrZero(value: Int): Int = value

    fun processSample(
        currentCycle: CycleSummary,
        activeChargeSegment: ChargeSegment?,
        sample: SampleInput,
        settings: UserSettings
    ): TransitionResult {
        val level = sample.level.coerceIn(0, 100)
        val safeDeltaMs = sample.elapsedDeltaMs.coerceIn(0L, 12 * 3_600_000L)
        val safeDeepSleepMs = sample.deepSleepDeltaMs.coerceIn(0L, safeDeltaMs)

        // Case 1: Currently plugged in (either newly plugged or continuing to charge)
        if (sample.isCharging) {
            // Accumulate any pre-plug discharge delta only if we were discharging right before this event
            val updatedSegment = if (activeChargeSegment == null) {
                ChargeSegment(
                    cycleId = currentCycle.id,
                    startEpochMs = sample.epochMs,
                    endEpochMs = null,
                    startLevel = currentCycle.currentLevel,
                    endLevel = level,
                    peakCurrentMa = abs(sample.currentMa),
                    avgPowerWatts = sample.powerWatts
                )
            } else {
                val blendedPower = if (activeChargeSegment.avgPowerWatts <= 0.01f) {
                    sample.powerWatts
                } else if (sample.powerWatts > 0.01f) {
                    activeChargeSegment.avgPowerWatts * 0.8f + sample.powerWatts * 0.2f
                } else {
                    activeChargeSegment.avgPowerWatts
                }
                activeChargeSegment.copy(
                    endLevel = level,
                    peakCurrentMa = maxOf(activeChargeSegment.peakCurrentMa, abs(sample.currentMa)),
                    avgPowerWatts = blendedPower
                )
            }

            // Counters stay strictly PAUSED while charging
            val pausedCycle = currentCycle.copy(
                currentLevel = level,
                isPausedOnCharger = true
            )
            return TransitionResult.Updated(
                cycle = pausedCycle,
                activeChargeSegment = updatedSegment
            )
        }

        // Case 2: Just unplugged from charger! (currentCycle.isPausedOnCharger || activeChargeSegment != null)
        if (currentCycle.isPausedOnCharger || activeChargeSegment != null) {
            val closedSegment = activeChargeSegment?.copy(
                endEpochMs = sample.epochMs,
                endLevel = level
            )
            val gained = closedSegment?.gainedPercent
                ?: (level - currentCycle.lastDischargingLevel).coerceAtLeast(0)

            val reachedFullThreshold = level >= settings.resetThresholdPercent || sample.isStatusFull
            val resetOnAnyCharge = settings.topUpBehavior == TopUpBehavior.RESET_ON_ANY_CHARGE && gained > 0

            if (reachedFullThreshold || resetOnAnyCharge) {
                val archived = currentCycle.copy(
                    endEpochMs = sample.epochMs,
                    isPausedOnCharger = false
                )
                val freshCycle = CycleSummary(
                    id = 0L,
                    startEpochMs = sample.epochMs,
                    endEpochMs = null,
                    startLevel = level,
                    currentLevel = level,
                    lastDischargingLevel = level,
                    isPartialStart = !reachedFullThreshold,
                    isPausedOnCharger = false,
                    screenOnTimeMs = 0L,
                    screenOffTimeMs = 0L,
                    deepSleepTimeMs = 0L,
                    totalDischargedPercent = 0,
                    totalTopUpPercent = 0,
                    topUpCount = 0,
                    dischargedMah = 0f
                )
                return TransitionResult.ResetToNewCycle(
                    archivedCycle = archived,
                    closedChargeSegment = closedSegment,
                    newCycle = freshCycle
                )
            }

            // Daytime partial top-up (e.g. 35% -> 55%): resume the exact same session!
            val resumedCycle = currentCycle.copy(
                currentLevel = level,
                lastDischargingLevel = level,
                isPausedOnCharger = false,
                totalTopUpPercent = currentCycle.totalTopUpPercent + gained,
                topUpCount = currentCycle.topUpCount + if (gained > 0) 1 else 0
            )
            return TransitionResult.Updated(
                cycle = resumedCycle,
                activeChargeSegment = null,
                closedChargeSegment = if (gained > 0 || (closedSegment != null && (sample.epochMs - closedSegment.startEpochMs) >= 30_000L)) {
                    closedSegment
                } else {
                    null
                }
            )
        }

        // Case 3: Normal discharging step
        val levelDrop = (currentCycle.lastDischargingLevel - level).coerceAtLeast(0)
        val newDischargingReference = if (level < currentCycle.lastDischargingLevel) {
            level
        } else {
            // Ignore 1% upward battery fuel-gauge bounce when not plugged in, unless > 2%
            currentCycle.lastDischargingLevel
        }

        val addScreenOn = if (sample.isScreenOn) safeDeltaMs else 0L
        val addScreenOff = if (!sample.isScreenOn) safeDeltaMs else 0L
        val addDeepSleep = if (!sample.isScreenOn) safeDeepSleepMs.coerceAtMost(addScreenOff) else 0L

        val updatedCycle = currentCycle.copy(
            currentLevel = level,
            lastDischargingLevel = newDischargingReference,
            isPausedOnCharger = false,
            screenOnTimeMs = currentCycle.screenOnTimeMs + addScreenOn,
            screenOffTimeMs = currentCycle.screenOffTimeMs + addScreenOff,
            deepSleepTimeMs = currentCycle.deepSleepTimeMs + addDeepSleep,
            totalDischargedPercent = currentCycle.totalDischargedPercent + levelDrop,
            dischargedMah = currentCycle.dischargedMah + sample.dischargedDeltaMah.coerceAtLeast(0f)
        )

        return TransitionResult.Updated(
            cycle = updatedCycle,
            activeChargeSegment = null
        )
    }

    fun manualReset(
        currentCycle: CycleSummary,
        activeChargeSegment: ChargeSegment?,
        nowEpochMs: Long,
        currentLevel: Int,
        isCharging: Boolean,
        resetThresholdPercent: Int
    ): TransitionResult.ResetToNewCycle {
        val clamped = currentLevel.coerceIn(1, 100)
        val archived = currentCycle.copy(
            endEpochMs = nowEpochMs,
            isPausedOnCharger = false
        )
        val closedSegment = activeChargeSegment?.copy(
            endEpochMs = nowEpochMs,
            endLevel = clamped
        )
        val newCycle = CycleSummary(
            id = 0L,
            startEpochMs = nowEpochMs,
            endEpochMs = null,
            startLevel = clamped,
            currentLevel = clamped,
            lastDischargingLevel = clamped,
            isPartialStart = clamped < resetThresholdPercent,
            isPausedOnCharger = isCharging,
            screenOnTimeMs = 0L,
            screenOffTimeMs = 0L,
            deepSleepTimeMs = 0L,
            totalDischargedPercent = 0,
            totalTopUpPercent = 0,
            topUpCount = 0,
            dischargedMah = 0f
        )
        return TransitionResult.ResetToNewCycle(
            archivedCycle = archived,
            closedChargeSegment = closedSegment,
            newCycle = newCycle
        )
    }
}
