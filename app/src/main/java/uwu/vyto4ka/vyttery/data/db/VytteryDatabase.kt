package uwu.vyto4ka.vyttery.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BatteryCycleEntity::class,
        BatteryPointEntity::class,
        ChargeSegmentEntity::class,
        AppUsageSliceEntity::class,
        SystemUsageSliceEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class VytteryDatabase : RoomDatabase() {
    abstract fun dao(): VytteryDao

    companion object {
        @Volatile
        private var instance: VytteryDatabase? = null

        fun getInstance(context: Context): VytteryDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    VytteryDatabase::class.java,
                    "vyttery.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
