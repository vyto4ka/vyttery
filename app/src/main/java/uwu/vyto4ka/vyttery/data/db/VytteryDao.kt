package uwu.vyto4ka.vyttery.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VytteryDao {

    @Query("SELECT * FROM battery_cycles WHERE isActive = 1 ORDER BY id DESC LIMIT 1")
    fun observeActiveCycle(): Flow<BatteryCycleEntity?>

    @Query("SELECT * FROM battery_cycles WHERE isActive = 1 ORDER BY id DESC LIMIT 1")
    suspend fun getActiveCycle(): BatteryCycleEntity?

    @Query("SELECT * FROM battery_cycles WHERE id = :cycleId LIMIT 1")
    fun observeCycleById(cycleId: Long): Flow<BatteryCycleEntity?>

    @Query("SELECT * FROM battery_cycles WHERE id = :cycleId LIMIT 1")
    suspend fun getCycleById(cycleId: Long): BatteryCycleEntity?

    @Query("SELECT * FROM battery_cycles WHERE isActive = 0 ORDER BY startEpochMs DESC LIMIT 120")
    fun observeArchivedCycles(): Flow<List<BatteryCycleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCycle(cycle: BatteryCycleEntity): Long

    @Update
    suspend fun updateCycle(cycle: BatteryCycleEntity)

    @Query("UPDATE battery_cycles SET isActive = 0, endEpochMs = :endEpochMs, isPausedOnCharger = 0 WHERE isActive = 1")
    suspend fun deactivateAllActiveCycles(endEpochMs: Long)

    @Query("SELECT * FROM battery_points WHERE cycleId = :cycleId ORDER BY epochMs ASC")
    fun observePointsForCycle(cycleId: Long): Flow<List<BatteryPointEntity>>

    @Query("SELECT * FROM battery_points WHERE cycleId = :cycleId ORDER BY epochMs ASC")
    suspend fun getPointsForCycle(cycleId: Long): List<BatteryPointEntity>

    @Query("SELECT * FROM battery_points WHERE cycleId = :cycleId ORDER BY epochMs DESC LIMIT 1")
    suspend fun getLastPointForCycle(cycleId: Long): BatteryPointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoint(point: BatteryPointEntity)

    @Query("SELECT * FROM charge_segments WHERE cycleId = :cycleId ORDER BY startEpochMs ASC")
    fun observeChargeSegmentsForCycle(cycleId: Long): Flow<List<ChargeSegmentEntity>>

    @Query("SELECT * FROM charge_segments WHERE cycleId = :cycleId ORDER BY startEpochMs ASC")
    suspend fun getChargeSegmentsForCycle(cycleId: Long): List<ChargeSegmentEntity>

    @Query("SELECT * FROM charge_segments WHERE cycleId = :cycleId AND endEpochMs IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun getActiveChargeSegment(cycleId: Long): ChargeSegmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChargeSegment(segment: ChargeSegmentEntity): Long

    @Query("SELECT * FROM app_usage_slices WHERE cycleId = :cycleId")
    fun observeAppSlicesForCycle(cycleId: Long): Flow<List<AppUsageSliceEntity>>

    @Query("SELECT * FROM app_usage_slices WHERE cycleId = :cycleId")
    suspend fun getAppSlicesForCycle(cycleId: Long): List<AppUsageSliceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppSlices(slices: List<AppUsageSliceEntity>)

    @Query("DELETE FROM app_usage_slices WHERE cycleId = :cycleId")
    suspend fun clearAppSlicesForCycle(cycleId: Long)

    @Transaction
    suspend fun replaceAppSlicesForCycle(cycleId: Long, slices: List<AppUsageSliceEntity>) {
        clearAppSlicesForCycle(cycleId)
        if (slices.isNotEmpty()) {
            upsertAppSlices(slices)
        }
    }

    @Query("SELECT * FROM system_usage_slices WHERE cycleId = :cycleId")
    fun observeSystemSlicesForCycle(cycleId: Long): Flow<List<SystemUsageSliceEntity>>

    @Query("SELECT * FROM system_usage_slices WHERE cycleId = :cycleId")
    suspend fun getSystemSlicesForCycle(cycleId: Long): List<SystemUsageSliceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSystemSlices(slices: List<SystemUsageSliceEntity>)

    @Query("SELECT * FROM system_usage_slices WHERE cycleId = :cycleId AND slotIndex = :slotIndex AND category = :category LIMIT 1")
    suspend fun getSystemSlice(cycleId: Long, slotIndex: Int, category: String): SystemUsageSliceEntity?

    @Query("DELETE FROM battery_cycles WHERE isActive = 0 AND startEpochMs < :olderThanEpochMs")
    suspend fun pruneOldHistory(olderThanEpochMs: Long)
}
