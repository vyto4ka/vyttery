package uwu.vyto4ka.vyttery.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uwu.vyto4ka.vyttery.domain.engine.BatteryCurrentNormalizer
import uwu.vyto4ka.vyttery.domain.engine.SessionEngine
import uwu.vyto4ka.vyttery.domain.engine.SlotAndDrainCalculator
import uwu.vyto4ka.vyttery.domain.model.BatteryPoint
import uwu.vyto4ka.vyttery.domain.model.ChargeSegment
import uwu.vyto4ka.vyttery.domain.model.PercentMode
import uwu.vyto4ka.vyttery.domain.model.RawAppUsageSlice
import uwu.vyto4ka.vyttery.domain.model.RawSystemUsageSlice
import uwu.vyto4ka.vyttery.domain.model.SystemCategoryType
import uwu.vyto4ka.vyttery.domain.model.UserSettings

class SessionEngineAndDrainTest {

    @Test
    fun `daytime short top-up 35 to 55 pauses counter and continues same session`() {
        val settings = UserSettings(resetThresholdPercent = 99)
        val t0 = 1_700_000_000_000L
        val (initialCycle, initialSegment) = SessionEngine.createInitialCycle(
            epochMs = t0,
            level = 100,
            isCharging = false,
            resetThresholdPercent = settings.resetThresholdPercent
        )
        assertFalse(initialCycle.isPartialStart)
        assertNull(initialSegment)

        // 1) Discharge from 100% down to 35% with 3h screen-on and 5h screen-off (4h deep sleep)
        val step1 = SessionEngine.processSample(
            currentCycle = initialCycle,
            activeChargeSegment = null,
            sample = SessionEngine.SampleInput(
                epochMs = t0 + 3 * 3_600_000L,
                level = 65,
                isCharging = false,
                isStatusFull = false,
                isScreenOn = true,
                elapsedDeltaMs = 3 * 3_600_000L,
                deepSleepDeltaMs = 0L,
                currentMa = -450,
                powerWatts = 1.8f,
                dischargedDeltaMah = 1500f
            ),
            settings = settings
        ) as SessionEngine.TransitionResult.Updated

        val step2 = SessionEngine.processSample(
            currentCycle = step1.cycle,
            activeChargeSegment = null,
            sample = SessionEngine.SampleInput(
                epochMs = t0 + 8 * 3_600_000L,
                level = 35,
                isCharging = false,
                isStatusFull = false,
                isScreenOn = false,
                elapsedDeltaMs = 5 * 3_600_000L,
                deepSleepDeltaMs = 4 * 3_600_000L,
                currentMa = -60,
                powerWatts = 0.2f,
                dischargedDeltaMah = 1300f
            ),
            settings = settings
        ) as SessionEngine.TransitionResult.Updated

        assertEquals(65, step2.cycle.totalDischargedPercent)
        assertEquals(3 * 3_600_000L, step2.cycle.screenOnTimeMs)
        assertEquals(80, step2.cycle.deepSleepSharePercent)

        // 2) Plug into car charger at 35% -> charge to 55% for 25 minutes with screen ON (navigation)
        val plugStart = SessionEngine.processSample(
            currentCycle = step2.cycle,
            activeChargeSegment = null,
            sample = SessionEngine.SampleInput(
                epochMs = t0 + 8 * 3_600_000L + 60_000L,
                level = 35,
                isCharging = true,
                isStatusFull = false,
                isScreenOn = true,
                elapsedDeltaMs = 60_000L,
                deepSleepDeltaMs = 0L,
                currentMa = 2800,
                powerWatts = 11.5f,
                dischargedDeltaMah = 0f
            ),
            settings = settings
        ) as SessionEngine.TransitionResult.Updated

        assertTrue(plugStart.cycle.isPausedOnCharger)
        assertNotNull(plugStart.activeChargeSegment)
        // SoT MUST stay paused at 3h while on cable!
        assertEquals(3 * 3_600_000L, plugStart.cycle.screenOnTimeMs)

        val plugProgress = SessionEngine.processSample(
            currentCycle = plugStart.cycle,
            activeChargeSegment = plugStart.activeChargeSegment,
            sample = SessionEngine.SampleInput(
                epochMs = t0 + 8 * 3_600_000L + 25 * 60_000L,
                level = 55,
                isCharging = true,
                isStatusFull = false,
                isScreenOn = true,
                elapsedDeltaMs = 24 * 60_000L,
                deepSleepDeltaMs = 0L,
                currentMa = 3100,
                powerWatts = 12.8f,
                dischargedDeltaMah = 0f
            ),
            settings = settings
        ) as SessionEngine.TransitionResult.Updated

        assertEquals(3 * 3_600_000L, plugProgress.cycle.screenOnTimeMs)

        // 3) Unplug at 55% (< 99% threshold) -> resumes SAME session with +20% top-up badge!
        val unplug = SessionEngine.processSample(
            currentCycle = plugProgress.cycle,
            activeChargeSegment = plugProgress.activeChargeSegment,
            sample = SessionEngine.SampleInput(
                epochMs = t0 + 8 * 3_600_000L + 26 * 60_000L,
                level = 55,
                isCharging = false,
                isStatusFull = false,
                isScreenOn = true,
                elapsedDeltaMs = 60_000L,
                deepSleepDeltaMs = 0L,
                currentMa = -400,
                powerWatts = 1.6f,
                dischargedDeltaMah = 0f
            ),
            settings = settings
        ) as SessionEngine.TransitionResult.Updated

        assertFalse(unplug.cycle.isPausedOnCharger)
        assertNull(unplug.activeChargeSegment)
        assertNotNull(unplug.closedChargeSegment)
        assertEquals(20, unplug.cycle.totalTopUpPercent)
        assertEquals(1, unplug.cycle.topUpCount)
        assertEquals(3 * 3_600_000L, unplug.cycle.screenOnTimeMs)

        // 4) Discharge further from 55% down to 45% -> totalDischargedPercent becomes 65 + 10 = 75%!
        val afterUnplug = SessionEngine.processSample(
            currentCycle = unplug.cycle,
            activeChargeSegment = null,
            sample = SessionEngine.SampleInput(
                epochMs = t0 + 9 * 3_600_000L + 26 * 60_000L,
                level = 45,
                isCharging = false,
                isStatusFull = false,
                isScreenOn = true,
                elapsedDeltaMs = 3_600_000L,
                deepSleepDeltaMs = 0L,
                currentMa = -420,
                powerWatts = 1.6f,
                dischargedDeltaMah = 450f
            ),
            settings = settings
        ) as SessionEngine.TransitionResult.Updated

        assertEquals(75, afterUnplug.cycle.totalDischargedPercent)
        assertEquals(4 * 3_600_000L, afterUnplug.cycle.screenOnTimeMs)
    }

    @Test
    fun `auto-resets cycle on unplug when reaching configured battery protection threshold 80 percent`() {
        val settings = UserSettings(resetThresholdPercent = 80)
        val t0 = 1_700_000_000_000L
        val (cycle0, _) = SessionEngine.createInitialCycle(
            epochMs = t0,
            level = 80,
            isCharging = false,
            resetThresholdPercent = 80
        )

        val drained = SessionEngine.processSample(
            currentCycle = cycle0,
            activeChargeSegment = null,
            sample = SessionEngine.SampleInput(
                epochMs = t0 + 4 * 3_600_000L,
                level = 25,
                isCharging = false,
                isStatusFull = false,
                isScreenOn = true,
                elapsedDeltaMs = 4 * 3_600_000L,
                deepSleepDeltaMs = 0L,
                currentMa = -500,
                powerWatts = 2.0f,
                dischargedDeltaMah = 2200f
            ),
            settings = settings
        ) as SessionEngine.TransitionResult.Updated

        val charging = SessionEngine.processSample(
            currentCycle = drained.cycle,
            activeChargeSegment = null,
            sample = SessionEngine.SampleInput(
                epochMs = t0 + 5 * 3_600_000L,
                level = 80,
                isCharging = true,
                isStatusFull = false,
                isScreenOn = false,
                elapsedDeltaMs = 3_600_000L,
                deepSleepDeltaMs = 0L,
                currentMa = 3500,
                powerWatts = 14.0f,
                dischargedDeltaMah = 0f
            ),
            settings = settings
        ) as SessionEngine.TransitionResult.Updated

        val unpluggedAt80 = SessionEngine.processSample(
            currentCycle = charging.cycle,
            activeChargeSegment = charging.activeChargeSegment,
            sample = SessionEngine.SampleInput(
                epochMs = t0 + 5 * 3_600_000L + 10_000L,
                level = 80,
                isCharging = false,
                isStatusFull = false,
                isScreenOn = true,
                elapsedDeltaMs = 10_000L,
                deepSleepDeltaMs = 0L,
                currentMa = -300,
                powerWatts = 1.2f,
                dischargedDeltaMah = 0f
            ),
            settings = settings
        )

        assertTrue(unpluggedAt80 is SessionEngine.TransitionResult.ResetToNewCycle)
        val reset = unpluggedAt80 as SessionEngine.TransitionResult.ResetToNewCycle
        assertEquals(55, reset.archivedCycle.totalDischargedPercent)
        assertEquals(80, reset.newCycle.startLevel)
        assertEquals(0L, reset.newCycle.screenOnTimeMs)
        assertFalse(reset.newCycle.isPartialStart)
    }

    @Test
    fun `2-hour slot filtering and REAL_BATTERY vs SHARE_100 modes compute accurate values`() {
        val slices = listOf(
            RawAppUsageSlice(
                slotIndex = 0,
                packageName = "org.telegram.messenger",
                label = "Telegram",
                isSystemApp = false,
                isHiddenCoreSystem = false,
                screenTimeMs = 60 * 60_000L,
                backgroundTimeMs = 10 * 60_000L,
                rawPowerWeightMah = 300f
            ),
            RawAppUsageSlice(
                slotIndex = 1,
                packageName = "com.android.chrome",
                label = "Chrome",
                isSystemApp = false,
                isHiddenCoreSystem = false,
                screenTimeMs = 30 * 60_000L,
                backgroundTimeMs = 0L,
                rawPowerWeightMah = 100f
            ),
            RawAppUsageSlice(
                slotIndex = 0,
                packageName = "com.android.systemui",
                label = "System UI",
                isSystemApp = true,
                isHiddenCoreSystem = true,
                screenTimeMs = 5 * 60_000L,
                backgroundTimeMs = 30 * 60_000L,
                rawPowerWeightMah = 50f
            )
        )

        // Entire cycle, 40% battery drained, hide core system apps -> Telegram (75% of 40 = 30%), Chrome (25% of 40 = 10%)
        val realBatteryItems = SlotAndDrainCalculator.calculateAppDrain(
            slices = slices,
            selectedSlotIndex = null,
            targetDischargedPercent = 40,
            percentMode = PercentMode.REAL_BATTERY,
            showSystemApps = false
        )
        assertEquals(2, realBatteryItems.size)
        assertEquals(30f, realBatteryItems[0].displayPercent, 0.05f)
        assertEquals(10f, realBatteryItems[1].displayPercent, 0.05f)

        // SHARE_100 mode -> sums to 100% (75% and 25%)
        val share100Items = SlotAndDrainCalculator.calculateAppDrain(
            slices = slices,
            selectedSlotIndex = null,
            targetDischargedPercent = 40,
            percentMode = PercentMode.SHARE_100,
            showSystemApps = false
        )
        assertEquals(75f, share100Items[0].displayPercent, 0.05f)
        assertEquals(25f, share100Items[1].displayPercent, 0.05f)

        // Filter strictly by Slot 1 (where only Chrome was active, 12% drained in Slot 1)
        val slot1Only = SlotAndDrainCalculator.calculateAppDrain(
            slices = slices,
            selectedSlotIndex = 1,
            targetDischargedPercent = 12,
            percentMode = PercentMode.REAL_BATTERY,
            showSystemApps = false
        )
        assertEquals(1, slot1Only.size)
        assertEquals("com.android.chrome", slot1Only[0].packageName)
        assertEquals(12f, slot1Only[0].displayPercent, 0.05f)

        // Enabling showSystemApps reveals System UI
        val withSystem = SlotAndDrainCalculator.calculateAppDrain(
            slices = slices,
            selectedSlotIndex = null,
            targetDischargedPercent = 45,
            percentMode = PercentMode.REAL_BATTERY,
            showSystemApps = true
        )
        assertEquals(3, withSystem.size)
    }

    @Test
    fun `normalizer handles microamps, milliamps, inverted polarity, and dual-cell voltage`() {
        // Qualcomm/Pixel reporting -420_000 uA while charging -> normalized to +420 mA
        val chargingInverted = BatteryCurrentNormalizer.normalize(
            rawCurrentNow = -420_000L,
            rawVoltageMv = 4_200,
            isCharging = true
        )
        assertEquals(420, chargingInverted.signedCurrentMa)
        assertEquals(1.764f, chargingInverted.powerWatts, 0.05f)

        // Oppo/OnePlus dual-cell reporting 4500 mA at 8400 mV -> ~37.8 W
        val superVooc = BatteryCurrentNormalizer.normalize(
            rawCurrentNow = 4_500L,
            rawVoltageMv = 8_400,
            isCharging = true
        )
        assertEquals(4500, superVooc.signedCurrentMa)
        assertEquals(37.8f, superVooc.powerWatts, 0.2f)

        // Discharging reporting +310_000 uA -> normalized to -310 mA
        val discharging = BatteryCurrentNormalizer.normalize(
            rawCurrentNow = 310_000L,
            rawVoltageMv = 3_900,
            isCharging = false
        )
        assertEquals(-310, discharging.signedCurrentMa)
    }

    @Test
    fun `system categories calculation and 2-hour slot builder detect top-ups`() {
        val t0 = 1_700_000_000_000L
        val points = listOf(
            BatteryPoint(t0, 100, isCharging = false, screenOn = true, currentMa = -400, temperatureDeciC = 300),
            BatteryPoint(t0 + 3_600_000L, 90, isCharging = false, screenOn = true, currentMa = -400, temperatureDeciC = 310),
            BatteryPoint(t0 + 2 * 3_600_000L + 600_000L, 82, isCharging = true, screenOn = false, currentMa = 2000, temperatureDeciC = 340),
            BatteryPoint(t0 + 2 * 3_600_000L + 1_800_000L, 92, isCharging = false, screenOn = true, currentMa = -350, temperatureDeciC = 330)
        )
        val segments = listOf(
            ChargeSegment(
                id = 1L,
                cycleId = 1L,
                startEpochMs = t0 + 2 * 3_600_000L + 600_000L,
                endEpochMs = t0 + 2 * 3_600_000L + 1_800_000L,
                startLevel = 82,
                endLevel = 92,
                peakCurrentMa = 2200,
                avgPowerWatts = 9.0f
            )
        )
        val slots = SlotAndDrainCalculator.buildTimeSlots(
            cycleStartEpochMs = t0,
            cycleEndOrNowEpochMs = t0 + 3 * 3_600_000L,
            startLevel = 100,
            points = points,
            chargeSegments = segments
        )
        assertEquals(2, slots.size)
        assertFalse(slots[0].hasTopUp)
        assertTrue(slots[1].hasTopUp)
        assertEquals(10, slots[1].topUpGainPercent)

        val sysSlices = listOf(
            RawSystemUsageSlice(0, SystemCategoryType.SCREEN, 45 * 60_000L, null, 220f),
            RawSystemUsageSlice(0, SystemCategoryType.MOBILE_NETWORK, 60 * 60_000L, null, 110f),
            RawSystemUsageSlice(0, SystemCategoryType.IDLE_DEEP_SLEEP, 75 * 60_000L, 88, 30f)
        )
        val sysItems = SlotAndDrainCalculator.calculateSystemDrain(
            slices = sysSlices,
            selectedSlotIndex = 0,
            targetDischargedPercent = 18,
            percentMode = PercentMode.REAL_BATTERY
        )
        assertEquals(3, sysItems.size)
        assertEquals(18f, sysItems.sumOf { it.displayPercent.toDouble() }.toFloat(), 0.05f)
    }
}
