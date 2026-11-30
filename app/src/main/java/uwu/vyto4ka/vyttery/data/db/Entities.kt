package uwu.vyto4ka.vyttery.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import uwu.vyto4ka.vyttery.domain.model.BatteryPoint
import uwu.vyto4ka.vyttery.domain.model.ChargeSegment
import uwu.vyto4ka.vyttery.domain.model.CycleSummary
import uwu.vyto4ka.vyttery.domain.model.RawAppUsageSlice
import uwu.vyto4ka.vyttery.domain.model.RawSystemUsageSlice
import uwu.vyto4ka.vyttery.domain.model.SystemCategoryType

@Entity(
    tableName = "battery_cycles",
    indices = [Index("isActive"), Index("startEpochMs")]
)
data class BatteryCycleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val isActive: Boolean,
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
    fun toDomain(): CycleSummary = CycleSummary(
        id = id,
        startEpochMs = startEpochMs,
        endEpochMs = endEpochMs,
        startLevel = startLevel,
        currentLevel = currentLevel,
        lastDischargingLevel = lastDischargingLevel,
        isPartialStart = isPartialStart,
        isPausedOnCharger = isPausedOnCharger,
        screenOnTimeMs = screenOnTimeMs,
        screenOffTimeMs = screenOffTimeMs,
        deepSleepTimeMs = deepSleepTimeMs,
        totalDischargedPercent = totalDischargedPercent,
        totalTopUpPercent = totalTopUpPercent,
        topUpCount = topUpCount,
        dischargedMah = dischargedMah
    )

    companion object {
        fun fromDomain(domain: CycleSummary, isActive: Boolean): BatteryCycleEntity =
            BatteryCycleEntity(
                id = domain.id,
                isActive = isActive,
                startEpochMs = domain.startEpochMs,
                endEpochMs = domain.endEpochMs,
                startLevel = domain.startLevel,
                currentLevel = domain.currentLevel,
                lastDischargingLevel = domain.lastDischargingLevel,
                isPartialStart = domain.isPartialStart,
                isPausedOnCharger = domain.isPausedOnCharger,
                screenOnTimeMs = domain.screenOnTimeMs,
                screenOffTimeMs = domain.screenOffTimeMs,
                deepSleepTimeMs = domain.deepSleepTimeMs,
                totalDischargedPercent = domain.totalDischargedPercent,
                totalTopUpPercent = domain.totalTopUpPercent,
                topUpCount = domain.topUpCount,
                dischargedMah = domain.dischargedMah
            )
    }
}

@Entity(
    tableName = "battery_points",
    foreignKeys = [
        ForeignKey(
            entity = BatteryCycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("cycleId"), Index(value = ["cycleId", "epochMs"])]
)
data class BatteryPointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val cycleId: Long,
    val epochMs: Long,
    val level: Int,
    val isCharging: Boolean,
    val screenOn: Boolean,
    val currentMa: Int,
    val temperatureDeciC: Int
) {
    fun toDomain(): BatteryPoint = BatteryPoint(
        epochMs = epochMs,
        level = level,
        isCharging = isCharging,
        screenOn = screenOn,
        currentMa = currentMa,
        temperatureDeciC = temperatureDeciC
    )
}

@Entity(
    tableName = "charge_segments",
    foreignKeys = [
        ForeignKey(
            entity = BatteryCycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("cycleId")]
)
data class ChargeSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val cycleId: Long,
    val startEpochMs: Long,
    val endEpochMs: Long?,
    val startLevel: Int,
    val endLevel: Int,
    val peakCurrentMa: Int,
    val avgPowerWatts: Float
) {
    fun toDomain(): ChargeSegment = ChargeSegment(
        id = id,
        cycleId = cycleId,
        startEpochMs = startEpochMs,
        endEpochMs = endEpochMs,
        startLevel = startLevel,
        endLevel = endLevel,
        peakCurrentMa = peakCurrentMa,
        avgPowerWatts = avgPowerWatts
    )

    companion object {
        fun fromDomain(domain: ChargeSegment, cycleIdOverride: Long = domain.cycleId): ChargeSegmentEntity =
            ChargeSegmentEntity(
                id = domain.id,
                cycleId = cycleIdOverride,
                startEpochMs = domain.startEpochMs,
                endEpochMs = domain.endEpochMs,
                startLevel = domain.startLevel,
                endLevel = domain.endLevel,
                peakCurrentMa = domain.peakCurrentMa,
                avgPowerWatts = domain.avgPowerWatts
            )
    }
}

@Entity(
    tableName = "app_usage_slices",
    primaryKeys = ["cycleId", "slotIndex", "packageName"],
    foreignKeys = [
        ForeignKey(
            entity = BatteryCycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("cycleId")]
)
data class AppUsageSliceEntity(
    val cycleId: Long,
    val slotIndex: Int,
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean,
    val isHiddenCoreSystem: Boolean,
    val screenTimeMs: Long,
    val backgroundTimeMs: Long,
    val rawPowerWeightMah: Float
) {
    fun toDomain(): RawAppUsageSlice = RawAppUsageSlice(
        slotIndex = slotIndex,
        packageName = packageName,
        label = label,
        isSystemApp = isSystemApp,
        isHiddenCoreSystem = isHiddenCoreSystem,
        screenTimeMs = screenTimeMs,
        backgroundTimeMs = backgroundTimeMs,
        rawPowerWeightMah = rawPowerWeightMah
    )
}

@Entity(
    tableName = "system_usage_slices",
    primaryKeys = ["cycleId", "slotIndex", "category"],
    foreignKeys = [
        ForeignKey(
            entity = BatteryCycleEntity::class,
            parentColumns = ["id"],
            childColumns = ["cycleId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("cycleId")]
)
data class SystemUsageSliceEntity(
    val cycleId: Long,
    val slotIndex: Int,
    val category: String,
    val activeDurationMs: Long,
    val secondaryRatioPercent: Int?,
    val rawPowerWeightMah: Float
) {
    fun toDomain(): RawSystemUsageSlice? {
        val parsed = runCatching { SystemCategoryType.valueOf(category) }.getOrNull() ?: return null
        return RawSystemUsageSlice(
            slotIndex = slotIndex,
            category = parsed,
            activeDurationMs = activeDurationMs,
            secondaryRatioPercent = secondaryRatioPercent,
            rawPowerWeightMah = rawPowerWeightMah
        )
    }
}
