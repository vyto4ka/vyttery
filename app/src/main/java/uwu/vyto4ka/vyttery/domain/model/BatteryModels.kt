package uwu.vyto4ka.vyttery.domain.model

enum class PercentMode {
    REAL_BATTERY,
    SHARE_100
}

enum class TopUpBehavior {
    PAUSE_AND_CONTINUE,
    RESET_ON_ANY_CHARGE
}

enum class StatsAccuracy {
    ESTIMATED,
    ESTIMATED_SHIZUKU_OFFLINE,
    PRECISE_SYSTEM
}

enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    RU("ru"),
    EN("en")
}

enum class SystemCategoryType {
    SCREEN,
    MOBILE_NETWORK,
    WIFI,
    CPU_OS,
    IDLE_DEEP_SLEEP,
    BLUETOOTH,
    HOTSPOT
}

data class ChargeSegment(
    val id: Long = 0L,
    val cycleId: Long,
    val startEpochMs: Long,
    val endEpochMs: Long?,
    val startLevel: Int,
    val endLevel: Int,
    val peakCurrentMa: Int,
    val avgPowerWatts: Float
) {
    val gainedPercent: Int
        get() = (endLevel - startLevel).coerceAtLeast(0)
}

data class BatteryPoint(
    val epochMs: Long,
    val level: Int,
    val isCharging: Boolean,
    val screenOn: Boolean,
    val currentMa: Int,
    val temperatureDeciC: Int
)

data class TimeSlotSummary(
    val slotIndex: Int,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val startLevel: Int,
    val endLevel: Int,
    val drainedPercent: Int,
    val screenOnMs: Long,
    val hasTopUp: Boolean,
    val topUpGainPercent: Int
)

data class RawAppUsageSlice(
    val slotIndex: Int,
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val isHiddenCoreSystem: Boolean,
    val screenTimeMs: Long,
    val backgroundTimeMs: Long,
    val rawPowerWeightMah: Float
)

data class AppDrainItem(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val screenTimeMs: Long,
    val backgroundTimeMs: Long,
    val estimatedMah: Float,
    val displayPercent: Float
)

data class RawSystemUsageSlice(
    val slotIndex: Int,
    val category: SystemCategoryType,
    val activeDurationMs: Long,
    val secondaryRatioPercent: Int?,
    val rawPowerWeightMah: Float
)

data class SystemDrainItem(
    val category: SystemCategoryType,
    val activeDurationMs: Long,
    val secondaryRatioPercent: Int?,
    val estimatedMah: Float,
    val displayPercent: Float
)

data class LiveChargingTelemetry(
    val level: Int,
    val currentMa: Int,
    val powerWatts: Float,
    val voltageVolts: Float,
    val temperatureCelsius: Float,
    val gainedPercent: Int,
    val connectedSinceEpochMs: Long
)

data class CycleSummary(
    val id: Long,
    val startEpochMs: Long,
    val endEpochMs: Long?,
    val startLevel: Int,
    val currentLevel: Int,
    val lastDischargingLevel: Int,
    val isPartialStart: Boolean,
    val isPausedOnCharger: Boolean,
    val screenOnTimeMs: Long,
    val screenOffTimeMs: Long,
    val deepSleepTimeMs: Long,
    val totalDischargedPercent: Int,
    val totalTopUpPercent: Int,
    val topUpCount: Int,
    val dischargedMah: Float
) {
    val totalActiveSessionDurationMs: Long
        get() = screenOnTimeMs + screenOffTimeMs

    val deepSleepSharePercent: Int
        get() {
            if (screenOffTimeMs <= 0L) return 0
            return ((deepSleepTimeMs.toDouble() / screenOffTimeMs.toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 100)
        }

    val activeDrainRatePerHour: Float
        get() {
            val hours = totalActiveSessionDurationMs / 3_600_000f
            if (hours < 0.05f || totalDischargedPercent <= 0) return 0f
            return totalDischargedPercent / hours
        }

    val screenOnDrainRatePerHour: Float
        get() {
            val hours = screenOnTimeMs / 3_600_000f
            if (hours < 0.08f || totalDischargedPercent <= 0) return 0f
            // Approximate active rate upper bound bounded cleanly
            return (totalDischargedPercent / hours).coerceAtMost(99.9f)
        }
}

data class UserSettings(
    val resetThresholdPercent: Int = 99,
    val topUpBehavior: TopUpBehavior = TopUpBehavior.PAUSE_AND_CONTINUE,
    val percentMode: PercentMode = PercentMode.REAL_BATTERY,
    val showSystemApps: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM
)
