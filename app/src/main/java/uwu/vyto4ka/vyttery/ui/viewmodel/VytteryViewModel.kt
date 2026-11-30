package uwu.vyto4ka.vyttery.ui.viewmodel

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uwu.vyto4ka.vyttery.data.collector.EnhancedStatsProvider
import uwu.vyto4ka.vyttery.data.repository.VytteryRepository
import uwu.vyto4ka.vyttery.domain.engine.SlotAndDrainCalculator
import uwu.vyto4ka.vyttery.domain.model.AppDrainItem
import uwu.vyto4ka.vyttery.domain.model.AppLanguage
import uwu.vyto4ka.vyttery.domain.model.BatteryPoint
import uwu.vyto4ka.vyttery.domain.model.ChargeSegment
import uwu.vyto4ka.vyttery.domain.model.CycleSummary
import uwu.vyto4ka.vyttery.domain.model.LiveChargingTelemetry
import uwu.vyto4ka.vyttery.domain.model.PercentMode
import uwu.vyto4ka.vyttery.domain.model.StatsAccuracy
import uwu.vyto4ka.vyttery.domain.model.SystemDrainItem
import uwu.vyto4ka.vyttery.domain.model.TimeSlotSummary
import uwu.vyto4ka.vyttery.domain.model.TopUpBehavior
import uwu.vyto4ka.vyttery.domain.model.UserSettings
import uwu.vyto4ka.vyttery.widget.VytteryAppWidgetProvider

data class DashboardUiState(
    val cycle: CycleSummary?,
    val points: List<BatteryPoint>,
    val chargeSegments: List<ChargeSegment>,
    val slots: List<TimeSlotSummary>,
    val selectedSlotIndex: Int?,
    val appItems: List<AppDrainItem>,
    val systemItems: List<SystemDrainItem>,
    val liveCharging: LiveChargingTelemetry?,
    val statsAccuracy: StatsAccuracy,
    val settings: UserSettings,
    val hasUsageStatsAccess: Boolean,
    val isIgnoringBatteryOpt: Boolean,
    val nowEpochMs: Long
)

data class HistoryUiState(
    val cycles: List<CycleSummary>,
    val avgSot7dMs: Long,
    val avgSot30dMs: Long
)

data class PrecisionAccessUiState(
    val shizukuAlive: Boolean,
    val shizukuGranted: Boolean,
    val adbBatteryStatsGranted: Boolean,
    val activeSource: EnhancedStatsProvider.AccessSource,
    val adbCommand: String
)

class VytteryViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = VytteryRepository.getInstance(application)

    private val selectedSlotFlow = MutableStateFlow<Int?>(null)
    private val permissionRefreshTrigger = MutableStateFlow(0)

    val dashboardState: StateFlow<DashboardUiState> = combine(
        repo.activeCycleBundleFlow,
        repo.liveChargingFlow,
        repo.statsAccuracyFlow,
        repo.settingsRepository.settingsFlow,
        combine(selectedSlotFlow, permissionRefreshTrigger) { slot, _ -> slot }
    ) { bundle, liveCharging, accuracy, settings, selectedSlot ->
        val permState = repo.telemetryCollector.getPermissionState()
        val nowMs = System.currentTimeMillis()

        if (bundle == null) {
            DashboardUiState(
                cycle = null,
                points = emptyList(),
                chargeSegments = emptyList(),
                slots = emptyList(),
                selectedSlotIndex = null,
                appItems = emptyList(),
                systemItems = emptyList(),
                liveCharging = liveCharging,
                statsAccuracy = accuracy,
                settings = settings,
                hasUsageStatsAccess = permState.hasUsageStatsAccess,
                isIgnoringBatteryOpt = permState.isIgnoringBatteryOptimizations,
                nowEpochMs = nowMs
            )
        } else {
            val slots = SlotAndDrainCalculator.buildTimeSlots(
                cycleStartEpochMs = bundle.cycle.startEpochMs,
                cycleEndOrNowEpochMs = bundle.cycle.endEpochMs ?: nowMs,
                startLevel = bundle.cycle.startLevel,
                points = bundle.points,
                chargeSegments = bundle.chargeSegments
            )
            val validSlot = selectedSlot?.takeIf { idx -> idx in slots.indices }
            val targetPct = if (validSlot != null) {
                slots[validSlot].drainedPercent
            } else {
                bundle.cycle.totalDischargedPercent
            }

            val apps = SlotAndDrainCalculator.calculateAppDrain(
                slices = bundle.appSlices,
                selectedSlotIndex = validSlot,
                targetDischargedPercent = targetPct,
                percentMode = settings.percentMode,
                showSystemApps = settings.showSystemApps
            )
            val systems = SlotAndDrainCalculator.calculateSystemDrain(
                slices = bundle.systemSlices,
                selectedSlotIndex = validSlot,
                targetDischargedPercent = targetPct,
                percentMode = settings.percentMode
            )

            DashboardUiState(
                cycle = bundle.cycle,
                points = bundle.points,
                chargeSegments = bundle.chargeSegments,
                slots = slots,
                selectedSlotIndex = validSlot,
                appItems = apps,
                systemItems = systems,
                liveCharging = liveCharging,
                statsAccuracy = accuracy,
                settings = settings,
                hasUsageStatsAccess = permState.hasUsageStatsAccess,
                isIgnoringBatteryOpt = permState.isIgnoringBatteryOptimizations,
                nowEpochMs = nowMs
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DashboardUiState(
            cycle = null,
            points = emptyList(),
            chargeSegments = emptyList(),
            slots = emptyList(),
            selectedSlotIndex = null,
            appItems = emptyList(),
            systemItems = emptyList(),
            liveCharging = null,
            statsAccuracy = StatsAccuracy.ESTIMATED,
            settings = UserSettings(),
            hasUsageStatsAccess = true,
            isIgnoringBatteryOpt = true,
            nowEpochMs = System.currentTimeMillis()
        )
    )

    val historyState: StateFlow<HistoryUiState> = repo.archivedCyclesFlow.map { cycles ->
        val now = System.currentTimeMillis()
        val cutoff7d = now - 7L * 24L * 3_600_000L
        val cutoff30d = now - 30L * 24L * 3_600_000L

        // Normalize average SoT per 100% discharged for meaningful cycles (>= 15% discharged)
        fun computeNormalizedAvgSot(sinceMs: Long): Long {
            val eligible = cycles.filter { it.startEpochMs >= sinceMs && it.totalDischargedPercent >= 15 }
            val pool = eligible.ifEmpty { cycles.filter { it.startEpochMs >= sinceMs && it.screenOnTimeMs > 0L } }
            if (pool.isEmpty()) return 0L
            val normalizedList = pool.map { c ->
                if (c.totalDischargedPercent >= 25) {
                    (c.screenOnTimeMs * (100.0 / c.totalDischargedPercent.toDouble())).toLong()
                        .coerceAtMost(24L * 3_600_000L)
                } else {
                    c.screenOnTimeMs
                }
            }
            return normalizedList.average().toLong()
        }

        HistoryUiState(
            cycles = cycles,
            avgSot7dMs = computeNormalizedAvgSot(cutoff7d),
            avgSot30dMs = computeNormalizedAvgSot(cutoff30d)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HistoryUiState(emptyList(), 0L, 0L)
    )

    fun observeHistoricalCycleDetail(
        cycleId: Long,
        selectedSlotFlowForDetail: StateFlow<Int?>
    ): Flow<DashboardUiState?> {
        return combine(
            repo.observeCycleBundleById(cycleId),
            repo.settingsRepository.settingsFlow,
            selectedSlotFlowForDetail
        ) { bundle, settings, slotIdx ->
            if (bundle == null) return@combine null
            val endMs = bundle.cycle.endEpochMs ?: System.currentTimeMillis()
            val slots = SlotAndDrainCalculator.buildTimeSlots(
                cycleStartEpochMs = bundle.cycle.startEpochMs,
                cycleEndOrNowEpochMs = endMs,
                startLevel = bundle.cycle.startLevel,
                points = bundle.points,
                chargeSegments = bundle.chargeSegments
            )
            val validSlot = slotIdx?.takeIf { it in slots.indices }
            val targetPct = if (validSlot != null) {
                slots[validSlot].drainedPercent
            } else {
                bundle.cycle.totalDischargedPercent
            }
            DashboardUiState(
                cycle = bundle.cycle,
                points = bundle.points,
                chargeSegments = bundle.chargeSegments,
                slots = slots,
                selectedSlotIndex = validSlot,
                appItems = SlotAndDrainCalculator.calculateAppDrain(
                    slices = bundle.appSlices,
                    selectedSlotIndex = validSlot,
                    targetDischargedPercent = targetPct,
                    percentMode = settings.percentMode,
                    showSystemApps = settings.showSystemApps
                ),
                systemItems = SlotAndDrainCalculator.calculateSystemDrain(
                    slices = bundle.systemSlices,
                    selectedSlotIndex = validSlot,
                    targetDischargedPercent = targetPct,
                    percentMode = settings.percentMode
                ),
                liveCharging = null,
                statsAccuracy = StatsAccuracy.PRECISE_SYSTEM,
                settings = settings,
                hasUsageStatsAccess = true,
                isIgnoringBatteryOpt = true,
                nowEpochMs = endMs
            )
        }
    }

    fun getPrecisionAccessStatus(): PrecisionAccessUiState {
        val app = getApplication<Application>()
        val st = repo.enhancedStatsProvider.getAccessStatus()
        return PrecisionAccessUiState(
            shizukuAlive = st.shizukuBinderAlive,
            shizukuGranted = st.shizukuGranted,
            adbBatteryStatsGranted = st.adbBatteryStatsGranted,
            activeSource = st.activeSource,
            adbCommand = EnhancedStatsProvider.buildAdbGrantCommand(app.packageName)
        )
    }

    fun selectTimeSlot(slotIndex: Int?) {
        selectedSlotFlow.value = slotIndex
    }

    fun refreshNow() {
        permissionRefreshTrigger.value += 1
        viewModelScope.launch {
            repo.recordTelemetryTick(forceAppSliceRefresh = true)
            VytteryAppWidgetProvider.updateAllWidgets(getApplication())
        }
    }

    fun resetSessionManually() {
        selectedSlotFlow.value = null
        viewModelScope.launch {
            repo.resetCurrentSessionManually()
            repo.recordTelemetryTick(forceAppSliceRefresh = true)
            VytteryAppWidgetProvider.updateAllWidgets(getApplication())
        }
    }

    fun setPercentMode(mode: PercentMode) {
        viewModelScope.launch {
            repo.settingsRepository.setPercentMode(mode)
            VytteryAppWidgetProvider.updateAllWidgets(getApplication())
        }
    }

    fun setShowSystemApps(show: Boolean) {
        viewModelScope.launch {
            repo.settingsRepository.setShowSystemApps(show)
            VytteryAppWidgetProvider.updateAllWidgets(getApplication())
        }
    }

    fun setResetThresholdPercent(percent: Int) {
        viewModelScope.launch {
            repo.settingsRepository.setResetThresholdPercent(percent)
        }
    }

    fun setTopUpBehavior(behavior: TopUpBehavior) {
        viewModelScope.launch {
            repo.settingsRepository.setTopUpBehavior(behavior)
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            repo.settingsRepository.setLanguage(language)
            val locales = if (language.tag.isEmpty()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(language.tag)
            }
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }

    fun requestShizukuAccess(): Boolean {
        return repo.enhancedStatsProvider.requestShizukuPermission()
    }
}
