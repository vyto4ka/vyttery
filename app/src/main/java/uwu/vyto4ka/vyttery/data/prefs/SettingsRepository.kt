package uwu.vyto4ka.vyttery.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import uwu.vyto4ka.vyttery.domain.model.AppLanguage
import uwu.vyto4ka.vyttery.domain.model.PercentMode
import uwu.vyto4ka.vyttery.domain.model.TopUpBehavior
import uwu.vyto4ka.vyttery.domain.model.UserSettings

private val Context.vytteryDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "vyttery_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val RESET_THRESHOLD = intPreferencesKey("reset_threshold_percent")
        val TOP_UP_BEHAVIOR = stringPreferencesKey("top_up_behavior")
        val PERCENT_MODE = stringPreferencesKey("percent_mode")
        val SHOW_SYSTEM_APPS = booleanPreferencesKey("show_system_apps")
        val LANGUAGE = stringPreferencesKey("app_language")
        val HAD_SHIZUKU_GRANT = booleanPreferencesKey("had_shizuku_grant")
        val LAST_SAMPLE_EPOCH_MS = longPreferencesKey("last_sample_epoch_ms")
        val LAST_UPTIME_MS = longPreferencesKey("last_uptime_ms")
        val LAST_ELAPSED_REALTIME_MS = longPreferencesKey("last_elapsed_realtime_ms")
        val LAST_CHARGE_COUNTER_MAH = intPreferencesKey("last_charge_counter_mah")
    }

    val settingsFlow: Flow<UserSettings> = context.vytteryDataStore.data.map { prefs ->
        UserSettings(
            resetThresholdPercent = (prefs[Keys.RESET_THRESHOLD] ?: 99).coerceIn(80, 100),
            topUpBehavior = prefs[Keys.TOP_UP_BEHAVIOR]
                ?.let { runCatching { TopUpBehavior.valueOf(it) }.getOrNull() }
                ?: TopUpBehavior.PAUSE_AND_CONTINUE,
            percentMode = prefs[Keys.PERCENT_MODE]
                ?.let { runCatching { PercentMode.valueOf(it) }.getOrNull() }
                ?: PercentMode.REAL_BATTERY,
            showSystemApps = prefs[Keys.SHOW_SYSTEM_APPS] ?: false,
            language = prefs[Keys.LANGUAGE]
                ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.SYSTEM
        )
    }

    val hadShizukuGrantFlow: Flow<Boolean> = context.vytteryDataStore.data.map { prefs ->
        prefs[Keys.HAD_SHIZUKU_GRANT] ?: false
    }

    suspend fun getSettingsSnapshot(): UserSettings = settingsFlow.first()

    suspend fun setResetThresholdPercent(percent: Int) {
        context.vytteryDataStore.edit { it[Keys.RESET_THRESHOLD] = percent.coerceIn(80, 100) }
    }

    suspend fun setTopUpBehavior(behavior: TopUpBehavior) {
        context.vytteryDataStore.edit { it[Keys.TOP_UP_BEHAVIOR] = behavior.name }
    }

    suspend fun setPercentMode(mode: PercentMode) {
        context.vytteryDataStore.edit { it[Keys.PERCENT_MODE] = mode.name }
    }

    suspend fun setShowSystemApps(show: Boolean) {
        context.vytteryDataStore.edit { it[Keys.SHOW_SYSTEM_APPS] = show }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.vytteryDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun markShizukuUsed(used: Boolean) {
        context.vytteryDataStore.edit { it[Keys.HAD_SHIZUKU_GRANT] = used }
    }

    data class KernelClockCheckpoint(
        val epochMs: Long,
        val elapsedRealtimeMs: Long,
        val uptimeMs: Long,
        val chargeCounterMah: Int
    )

    suspend fun readClockCheckpoint(): KernelClockCheckpoint? {
        val prefs = context.vytteryDataStore.data.first()
        val epoch = prefs[Keys.LAST_SAMPLE_EPOCH_MS] ?: return null
        val elapsed = prefs[Keys.LAST_ELAPSED_REALTIME_MS] ?: return null
        val uptime = prefs[Keys.LAST_UPTIME_MS] ?: return null
        val counter = prefs[Keys.LAST_CHARGE_COUNTER_MAH] ?: 0
        return KernelClockCheckpoint(epoch, elapsed, uptime, counter)
    }

    suspend fun saveClockCheckpoint(checkpoint: KernelClockCheckpoint) {
        context.vytteryDataStore.edit { prefs ->
            prefs[Keys.LAST_SAMPLE_EPOCH_MS] = checkpoint.epochMs
            prefs[Keys.LAST_ELAPSED_REALTIME_MS] = checkpoint.elapsedRealtimeMs
            prefs[Keys.LAST_UPTIME_MS] = checkpoint.uptimeMs
            prefs[Keys.LAST_CHARGE_COUNTER_MAH] = checkpoint.chargeCounterMah
        }
    }
}
