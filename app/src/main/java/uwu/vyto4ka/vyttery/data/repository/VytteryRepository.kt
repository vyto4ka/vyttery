package uwu.vyto4ka.vyttery.data.repository

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uwu.vyto4ka.vyttery.data.collector.BatterystatsCheckinParser
import uwu.vyto4ka.vyttery.data.collector.DeviceTelemetryCollector
import uwu.vyto4ka.vyttery.data.collector.EnhancedStatsProvider
import uwu.vyto4ka.vyttery.data.db.BatteryCycleEntity
import uwu.vyto4ka.vyttery.data.db.BatteryPointEntity
import uwu.vyto4ka.vyttery.data.db.ChargeSegmentEntity
import uwu.vyto4ka.vyttery.data.db.SystemUsageSliceEntity
import uwu.vyto4ka.vyttery.data.db.VytteryDatabase
import uwu.vyto4ka.vyttery.data.prefs.SettingsRepository
import uwu.vyto4ka.vyttery.domain.engine.SessionEngine
import uwu.vyto4ka.vyttery.domain.engine.SlotAndDrainCalculator
import uwu.vyto4ka.vyttery.domain.model.BatteryPoint
import uwu.vyto4ka.vyttery.domain.model.ChargeSegment
import uwu.vyto4ka.vyttery.domain.model.CycleSummary
import uwu.vyto4ka.vyttery.domain.model.LiveChargingTelemetry
import uwu.vyto4ka.vyttery.domain.model.RawAppUsageSlice
import uwu.vyto4ka.vyttery.domain.model.RawSystemUsageSlice
import uwu.vyto4ka.vyttery.domain.model.StatsAccuracy
import uwu.vyto4ka.vyttery.domain.model.SystemCategoryType
import kotlin.math.abs

/**
 * Single source of truth coordinating Room persistence, SessionEngine transitions,
 * live charging telemetry, UsageStats app slicing, and Shizuku/ADB/Root precision stats.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class VytteryRepository(context: Context) {

    private val appContext = context.applicationContext
    private val db = VytteryDatabase.getInstance(appContext)
    private val dao = db.dao()
    val settingsRepository = SettingsRepository(appContext)
    val telemetryCollector = DeviceTelemetryCollector(appContext)
    val enhancedStatsProvider = EnhancedStatsProvider(appContext)

    private val sampleMutex = Mutex()
    private var lastAppRefreshEpochMs: Long = 0L

    private val _liveChargingFlow = MutableStateFlow<LiveChargingTelemetry?>(null)
    val liveChargingFlow: StateFlow<LiveChargingTelemetry?> = _liveChargingFlow.asStateFlow()

    private val _statsAccuracyFlow = MutableStateFlow(StatsAccuracy.ESTIMATED)
    val statsAccuracyFlow: StateFlow<StatsAccuracy> = _statsAccuracyFlow.asStateFlow()

    data class CycleBundle(
        val cycle: CycleSummary,
        val points: List<BatteryPoint>,
        val chargeSegments: List<ChargeSegment>,
        val appSlices: List<RawAppUsageSlice>,
        val systemSlices: List<RawSystemUsageSlice>
    )

    val activeCycleBundleFlow: Flow<CycleBundle?> = dao.observeActiveCycle().flatMapLatest { entity ->
        if (entity == null) {
            flowOf(null)
        } else {
            combine(
                dao.observePointsForCycle(entity.id),
                dao.observeChargeSegmentsForCycle(entity.id),
                dao.observeAppSlicesForCycle(entity.id),
                dao.observeSystemSlicesForCycle(entity.id)
            ) { points, segments, apps, systems ->
                CycleBundle(
                    cycle = entity.toDomain(),
                    points = points.map { it.toDomain() },
                    chargeSegments = segments.map { it.toDomain() },
                    appSlices = apps.map { it.toDomain() },
                    systemSlices = systems.mapNotNull { it.toDomain() }
                )
            }
        }
    }

    val archivedCyclesFlow: Flow<List<CycleSummary>> = dao.observeArchivedCycles().map { list ->
        list.map { it.toDomain() }
    }

    fun observeCycleBundleById(cycleId: Long): Flow<CycleBundle?> {
        return dao.observeCycleById(cycleId).flatMapLatest { entity ->
            if (entity == null) {
                flowOf(null)
            } else {
                combine(
                    dao.observePointsForCycle(cycleId),
                    dao.observeChargeSegmentsForCycle(cycleId),
                    dao.observeAppSlicesForCycle(cycleId),
                    dao.observeSystemSlicesForCycle(cycleId)
                ) { points, segments, apps, systems ->
                    CycleBundle(
                        cycle = entity.toDomain(),
                        points = points.map { it.toDomain() },
                        chargeSegments = segments.map { it.toDomain() },
                        appSlices = apps.map { it.toDomain() },
                        systemSlices = systems.mapNotNull { it.toDomain() }
                    )
                }
            }
        }
    }

    suspend fun recordTelemetryTick(
        stickyBatteryIntent: Intent? = null,
        forceAppSliceRefresh: Boolean = false
    ): CycleSummary = sampleMutex.withLock {
        val hw = telemetryCollector.readHardwareSnapshot(stickyBatteryIntent)
        val settings = settingsRepository.getSettingsSnapshot()
        val prevCheckpoint = settingsRepository.readClockCheckpoint()

        var activeEntity = dao.getActiveCycle()
        if (activeEntity == null) {
            val (initialDomain, initialSeg) = SessionEngine.createInitialCycle(
                epochMs = hw.epochMs,
                level = hw.level,
                isCharging = hw.isCharging,
                resetThresholdPercent = settings.resetThresholdPercent
            )
            val newId = dao.insertCycle(BatteryCycleEntity.fromDomain(initialDomain, isActive = true))
            val createdCycle = initialDomain.copy(id = newId)
            if (initialSeg != null) {
                dao.upsertChargeSegment(
                    ChargeSegmentEntity.fromDomain(
                        initialSeg.copy(
                            peakCurrentMa = abs(hw.signedCurrentMa),
                            avgPowerWatts = hw.powerWatts
                        ),
                        cycleIdOverride = newId
                    )
                )
            }
            dao.insertPoint(
                BatteryPointEntity(
                    cycleId = newId,
                    epochMs = hw.epochMs,
                    level = hw.level,
                    isCharging = hw.isCharging,
                    screenOn = hw.isScreenOn,
                    currentMa = hw.signedCurrentMa,
                    temperatureDeciC = hw.temperatureDeciC
                )
            )
            saveCheckpointFromHw(hw)
            updateLiveChargingState(hw, initialSeg?.copy(cycleId = newId))
            refreshAppsAndPrecisionIfDue(createdCycle, hw, elapsedDeltaMs = 0L, deepSleepDeltaMs = 0L, force = true)
            return createdCycle
        }

        // Compute kernel clock delta (handling device reboots cleanly if elapsedRealtime reset)
        val elapsedDeltaMs: Long
        val deepSleepDeltaMs: Long
        val dischargedDeltaMah: Float

        if (prevCheckpoint != null && hw.elapsedRealtimeMs >= prevCheckpoint.elapsedRealtimeMs) {
            elapsedDeltaMs = (hw.elapsedRealtimeMs - prevCheckpoint.elapsedRealtimeMs).coerceAtLeast(0L)
            val uptimeDelta = (hw.uptimeMs - prevCheckpoint.uptimeMs).coerceAtLeast(0L)
            deepSleepDeltaMs = (elapsedDeltaMs - uptimeDelta).coerceAtLeast(0L)
            dischargedDeltaMah = if (!hw.isCharging && prevCheckpoint.chargeCounterMah > hw.chargeCounterMah && hw.chargeCounterMah > 0) {
                (prevCheckpoint.chargeCounterMah - hw.chargeCounterMah).toFloat().coerceIn(0f, 3_000f)
            } else {
                0f
            }
        } else {
            // Reboot occurred since last checkpoint: bridge wall-clock gap
            elapsedDeltaMs = (hw.epochMs - (prevCheckpoint?.epochMs ?: hw.epochMs)).coerceIn(0L, 12 * 3_600_000L)
            deepSleepDeltaMs = 0L
            dischargedDeltaMah = 0f
        }

        val currentDomain = activeEntity.toDomain()
        val openSegmentEntity = dao.getActiveChargeSegment(currentDomain.id)

        // If process was suspended/killed for > 3 minutes while discharging, reconcile Screen-On from UsageEvents
        val reconciledCycle = if (elapsedDeltaMs > 3 * 60_000L && !hw.isCharging && !currentDomain.isPausedOnCharger) {
            val allSegments = dao.getChargeSegmentsForCycle(currentDomain.id).map { it.toDomain() }
            val gapStart = prevCheckpoint?.epochMs ?: (hw.epochMs - elapsedDeltaMs)
            val historicalScreenOn = telemetryCollector.queryHistoricalScreenOnMs(gapStart, hw.epochMs, allSegments)
            if (historicalScreenOn != null) {
                val gapScreenOff = (elapsedDeltaMs - historicalScreenOn).coerceAtLeast(0L)
                currentDomain.copy(
                    screenOnTimeMs = currentDomain.screenOnTimeMs + historicalScreenOn,
                    screenOffTimeMs = currentDomain.screenOffTimeMs + gapScreenOff,
                    deepSleepTimeMs = currentDomain.deepSleepTimeMs + deepSleepDeltaMs.coerceAtMost(gapScreenOff)
                )
            } else {
                currentDomain
            }
        } else {
            currentDomain
        }

        val effectiveElapsedForEngine = if (reconciledCycle !== currentDomain) 0L else elapsedDeltaMs
        val effectiveDeepSleepForEngine = if (reconciledCycle !== currentDomain) 0L else deepSleepDeltaMs

        val transition = SessionEngine.processSample(
            currentCycle = reconciledCycle,
            activeChargeSegment = openSegmentEntity?.toDomain(),
            sample = SessionEngine.SampleInput(
                epochMs = hw.epochMs,
                level = hw.level,
                isCharging = hw.isCharging,
                isStatusFull = hw.isStatusFull,
                isScreenOn = hw.isScreenOn,
                elapsedDeltaMs = effectiveElapsedForEngine,
                deepSleepDeltaMs = effectiveDeepSleepForEngine,
                currentMa = hw.signedCurrentMa,
                powerWatts = hw.powerWatts,
                dischargedDeltaMah = dischargedDeltaMah
            ),
            settings = settings
        )

        val finalActiveCycle: CycleSummary = when (transition) {
            is SessionEngine.TransitionResult.Updated -> {
                dao.updateCycle(BatteryCycleEntity.fromDomain(transition.cycle, isActive = true))
                if (transition.activeChargeSegment != null) {
                    val segId = dao.upsertChargeSegment(
                        ChargeSegmentEntity.fromDomain(transition.activeChargeSegment, transition.cycle.id)
                    )
                    updateLiveChargingState(hw, transition.activeChargeSegment.copy(id = segId))
                } else {
                    if (transition.closedChargeSegment != null) {
                        dao.upsertChargeSegment(
                            ChargeSegmentEntity.fromDomain(transition.closedChargeSegment, transition.cycle.id)
                        )
                    } else if (openSegmentEntity != null) {
                        dao.upsertChargeSegment(openSegmentEntity.copy(endEpochMs = hw.epochMs, endLevel = hw.level))
                    }
                    updateLiveChargingState(hw, null)
                }
                maybeAppendChartPoint(transition.cycle.id, hw)
                refreshAppsAndPrecisionIfDue(
                    cycle = transition.cycle,
                    hw = hw,
                    elapsedDeltaMs = elapsedDeltaMs,
                    deepSleepDeltaMs = deepSleepDeltaMs,
                    force = forceAppSliceRefresh
                )
                transition.cycle
            }

            is SessionEngine.TransitionResult.ResetToNewCycle -> {
                // Archive previous cycle (only keep in history if meaningful: >= 2 min or >= 1% spent)
                if (transition.closedChargeSegment != null) {
                    dao.upsertChargeSegment(
                        ChargeSegmentEntity.fromDomain(transition.closedChargeSegment, transition.archivedCycle.id)
                    )
                }
                dao.updateCycle(BatteryCycleEntity.fromDomain(transition.archivedCycle, isActive = false))
                dao.pruneOldHistory(hw.epochMs - 90L * 24L * 3_600_000L) // retain 90 days

                val newCycleId = dao.insertCycle(BatteryCycleEntity.fromDomain(transition.newCycle, isActive = true))
                val insertedCycle = transition.newCycle.copy(id = newCycleId)
                dao.insertPoint(
                    BatteryPointEntity(
                        cycleId = newCycleId,
                        epochMs = hw.epochMs,
                        level = hw.level,
                        isCharging = hw.isCharging,
                        screenOn = hw.isScreenOn,
                        currentMa = hw.signedCurrentMa,
                        temperatureDeciC = hw.temperatureDeciC
                    )
                )
                updateLiveChargingState(hw, null)
                refreshAppsAndPrecisionIfDue(
                    cycle = insertedCycle,
                    hw = hw,
                    elapsedDeltaMs = 0L,
                    deepSleepDeltaMs = 0L,
                    force = true
                )
                insertedCycle
            }
        }

        saveCheckpointFromHw(hw)
        return finalActiveCycle
    }

    suspend fun resetCurrentSessionManually(): CycleSummary = sampleMutex.withLock {
        val hw = telemetryCollector.readHardwareSnapshot()
        val settings = settingsRepository.getSettingsSnapshot()
        val activeEntity = dao.getActiveCycle()
        if (activeEntity == null) {
            return@withLock recordTelemetryTick(forceAppSliceRefresh = true)
        }
        val openSegment = dao.getActiveChargeSegment(activeEntity.id)?.toDomain()
        val reset = SessionEngine.manualReset(
            currentCycle = activeEntity.toDomain(),
            activeChargeSegment = openSegment,
            nowEpochMs = hw.epochMs,
            currentLevel = hw.level,
            isCharging = hw.isCharging,
            resetThresholdPercent = settings.resetThresholdPercent
        )
        if (reset.closedChargeSegment != null) {
            dao.upsertChargeSegment(ChargeSegmentEntity.fromDomain(reset.closedChargeSegment, activeEntity.id))
        }
        // Only keep archived cycle if it actually recorded activity; otherwise replace cleanly
        if (reset.archivedCycle.totalActiveSessionDurationMs >= 120_000L || reset.archivedCycle.totalDischargedPercent >= 1) {
            dao.updateCycle(BatteryCycleEntity.fromDomain(reset.archivedCycle, isActive = false))
        } else {
            dao.deactivateAllActiveCycles(hw.epochMs)
        }

        val newId = dao.insertCycle(BatteryCycleEntity.fromDomain(reset.newCycle, isActive = true))
        val newSegment = if (hw.isCharging) {
            val seg = ChargeSegment(
                cycleId = newId,
                startEpochMs = hw.epochMs,
                endEpochMs = null,
                startLevel = hw.level,
                endLevel = hw.level,
                peakCurrentMa = abs(hw.signedCurrentMa),
                avgPowerWatts = hw.powerWatts
            )
            val segId = dao.upsertChargeSegment(ChargeSegmentEntity.fromDomain(seg, newId))
            seg.copy(id = segId)
        } else {
            null
        }
        dao.insertPoint(
            BatteryPointEntity(
                cycleId = newId,
                epochMs = hw.epochMs,
                level = hw.level,
                isCharging = hw.isCharging,
                screenOn = hw.isScreenOn,
                currentMa = hw.signedCurrentMa,
                temperatureDeciC = hw.temperatureDeciC
            )
        )
        saveCheckpointFromHw(hw)
        updateLiveChargingState(hw, newSegment)
        lastAppRefreshEpochMs = 0L
        reset.newCycle.copy(id = newId)
    }

    private suspend fun maybeAppendChartPoint(
        cycleId: Long,
        hw: DeviceTelemetryCollector.HardwareSnapshot
    ) {
        val lastPt = dao.getLastPointForCycle(cycleId)
        val shouldRecord = lastPt == null ||
            lastPt.level != hw.level ||
            lastPt.isCharging != hw.isCharging ||
            (hw.epochMs - lastPt.epochMs) >= 5 * 60_000L

        if (shouldRecord) {
            dao.insertPoint(
                BatteryPointEntity(
                    cycleId = cycleId,
                    epochMs = hw.epochMs,
                    level = hw.level,
                    isCharging = hw.isCharging,
                    screenOn = hw.isScreenOn,
                    currentMa = hw.signedCurrentMa,
                    temperatureDeciC = hw.temperatureDeciC
                )
            )
        }
    }

    private suspend fun refreshAppsAndPrecisionIfDue(
        cycle: CycleSummary,
        hw: DeviceTelemetryCollector.HardwareSnapshot,
        elapsedDeltaMs: Long,
        deepSleepDeltaMs: Long,
        force: Boolean
    ) {
        val slotIndex = SlotAndDrainCalculator.slotIndexForTimestamp(cycle.startEpochMs, hw.epochMs)

        // Increment built-in system category slices on every discharging delta
        if (!hw.isCharging && elapsedDeltaMs > 0L) {
            accumulateSystemSliceDelta(cycle, slotIndex, hw, elapsedDeltaMs, deepSleepDeltaMs)
        } else if (force && dao.getSystemSlicesForCycle(cycle.id).isEmpty()) {
            // Seed baseline rows so the System tab always shows clean structure immediately
            seedInitialSystemRows(cycle.id, slotIndex, cycle.deepSleepSharePercent)
        }

        val now = hw.epochMs
        if (!force && (now - lastAppRefreshEpochMs) < 45_000L) return
        lastAppRefreshEpochMs = now

        val (preciseStats, source) = enhancedStatsProvider.fetchPreciseCheckinStats()
        val hadShizukuBefore = settingsRepository.hadShizukuGrantFlow.first()

        if (source == EnhancedStatsProvider.AccessSource.SHIZUKU) {
            settingsRepository.markShizukuUsed(true)
        }

        _statsAccuracyFlow.value = when {
            preciseStats != null && source != EnhancedStatsProvider.AccessSource.NONE ->
                StatsAccuracy.PRECISE_SYSTEM
            hadShizukuBefore ->
                StatsAccuracy.ESTIMATED_SHIZUKU_OFFLINE
            else ->
                StatsAccuracy.ESTIMATED
        }

        // Enrich system slices with precise mAh weights when available and cycle started from full charge
        if (preciseStats != null && !cycle.isPartialStart && cycle.topUpCount == 0) {
            applyPreciseSystemWeights(cycle, slotIndex, preciseStats)
        }

        val segments = dao.getChargeSegmentsForCycle(cycle.id).map { it.toDomain() }
        val appEntities = telemetryCollector.collectAppSlicesForCycle(
            cycleId = cycle.id,
            cycleStartEpochMs = cycle.startEpochMs,
            nowEpochMs = now,
            chargeSegments = segments,
            preciseStats = if (!cycle.isPartialStart) preciseStats else null
        )
        dao.replaceAppSlicesForCycle(cycle.id, appEntities)
    }

    private suspend fun accumulateSystemSliceDelta(
        cycle: CycleSummary,
        slotIndex: Int,
        hw: DeviceTelemetryCollector.HardwareSnapshot,
        elapsedDeltaMs: Long,
        deepSleepDeltaMs: Long
    ) {
        suspend fun bump(cat: SystemCategoryType, addDurationMs: Long, addMah: Float, secondaryPct: Int? = null) {
            if (addDurationMs <= 0L && addMah <= 0f) return
            val existing = dao.getSystemSlice(cycle.id, slotIndex, cat.name)
            val updated = SystemUsageSliceEntity(
                cycleId = cycle.id,
                slotIndex = slotIndex,
                category = cat.name,
                activeDurationMs = (existing?.activeDurationMs ?: 0L) + addDurationMs,
                secondaryRatioPercent = secondaryPct ?: existing?.secondaryRatioPercent,
                rawPowerWeightMah = (existing?.rawPowerWeightMah ?: 0f) + addMah
            )
            dao.upsertSystemSlices(listOf(updated))
        }

        val mins = elapsedDeltaMs / 60_000f
        if (hw.isScreenOn) {
            bump(SystemCategoryType.SCREEN, elapsedDeltaMs, mins * 5.2f)
            bump(SystemCategoryType.CPU_OS, (elapsedDeltaMs * 0.45).toLong(), mins * 1.9f)
        } else {
            val awakeOff = (elapsedDeltaMs - deepSleepDeltaMs).coerceAtLeast(0L)
            if (awakeOff > 0L) {
                bump(SystemCategoryType.CPU_OS, awakeOff, (awakeOff / 60_000f) * 1.5f)
            }
            bump(
                cat = SystemCategoryType.IDLE_DEEP_SLEEP,
                addDurationMs = elapsedDeltaMs,
                addMah = (elapsedDeltaMs / 60_000f) * 0.25f,
                secondaryPct = cycle.deepSleepSharePercent
            )
        }

        when {
            hw.onMobileNetwork -> bump(SystemCategoryType.MOBILE_NETWORK, elapsedDeltaMs, mins * 2.8f)
            hw.onWifi -> bump(SystemCategoryType.WIFI, elapsedDeltaMs, mins * 1.0f)
        }
        if (hw.onBluetooth) {
            bump(SystemCategoryType.BLUETOOTH, elapsedDeltaMs, mins * 0.6f)
        }
    }

    private suspend fun seedInitialSystemRows(cycleId: Long, slotIndex: Int, deepSleepPct: Int) {
        val seeds = listOf(
            SystemUsageSliceEntity(cycleId, slotIndex, SystemCategoryType.SCREEN.name, 0L, null, 0f),
            SystemUsageSliceEntity(cycleId, slotIndex, SystemCategoryType.MOBILE_NETWORK.name, 0L, null, 0f),
            SystemUsageSliceEntity(cycleId, slotIndex, SystemCategoryType.WIFI.name, 0L, null, 0f),
            SystemUsageSliceEntity(cycleId, slotIndex, SystemCategoryType.CPU_OS.name, 0L, null, 0f),
            SystemUsageSliceEntity(cycleId, slotIndex, SystemCategoryType.IDLE_DEEP_SLEEP.name, 0L, deepSleepPct, 0f)
        )
        dao.upsertSystemSlices(seeds)
    }

    private suspend fun applyPreciseSystemWeights(
        cycle: CycleSummary,
        currentSlotIndex: Int,
        preciseStats: BatterystatsCheckinParser.ParsedCheckinStats
    ) {
        val existingAll = dao.getSystemSlicesForCycle(cycle.id)
        for ((cat, totalCatMah) in preciseStats.systemPowerMah) {
            val forCat = existingAll.filter { it.category == cat.name }
            val totalDur = forCat.sumOf { it.activeDurationMs }
            if (forCat.isEmpty()) {
                dao.upsertSystemSlices(
                    listOf(
                        SystemUsageSliceEntity(
                            cycleId = cycle.id,
                            slotIndex = currentSlotIndex,
                            category = cat.name,
                            activeDurationMs = if (cat == SystemCategoryType.SCREEN) cycle.screenOnTimeMs else 0L,
                            secondaryRatioPercent = if (cat == SystemCategoryType.IDLE_DEEP_SLEEP) cycle.deepSleepSharePercent else null,
                            rawPowerWeightMah = totalCatMah
                        )
                    )
                )
            } else {
                val updated = forCat.map { row ->
                    val shareMah = if (totalDur > 0L) {
                        totalCatMah * (row.activeDurationMs.toFloat() / totalDur.toFloat())
                    } else if (row.slotIndex == currentSlotIndex) {
                        totalCatMah
                    } else {
                        row.rawPowerWeightMah
                    }
                    row.copy(
                        rawPowerWeightMah = shareMah,
                        secondaryRatioPercent = if (cat == SystemCategoryType.IDLE_DEEP_SLEEP) cycle.deepSleepSharePercent else row.secondaryRatioPercent
                    )
                }
                dao.upsertSystemSlices(updated)
            }
        }
    }

    private fun updateLiveChargingState(
        hw: DeviceTelemetryCollector.HardwareSnapshot,
        activeSegment: ChargeSegment?
    ) {
        if (!hw.isCharging) {
            _liveChargingFlow.value = null
            return
        }
        val gained = if (activeSegment != null) {
            (hw.level - activeSegment.startLevel).coerceAtLeast(0)
        } else {
            0
        }
        _liveChargingFlow.value = LiveChargingTelemetry(
            level = hw.level,
            currentMa = abs(hw.signedCurrentMa),
            powerWatts = hw.powerWatts,
            voltageVolts = hw.voltageVolts,
            temperatureCelsius = hw.temperatureCelsius,
            gainedPercent = gained,
            connectedSinceEpochMs = activeSegment?.startEpochMs ?: hw.epochMs
        )
    }

    private suspend fun saveCheckpointFromHw(hw: DeviceTelemetryCollector.HardwareSnapshot) {
        settingsRepository.saveClockCheckpoint(
            SettingsRepository.KernelClockCheckpoint(
                epochMs = hw.epochMs,
                elapsedRealtimeMs = hw.elapsedRealtimeMs,
                uptimeMs = hw.uptimeMs,
                chargeCounterMah = hw.chargeCounterMah
            )
        )
    }

    companion object {
        @Volatile
        private var instance: VytteryRepository? = null

        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        fun getInstance(context: Context): VytteryRepository {
            return instance ?: synchronized(this) {
                instance ?: VytteryRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
