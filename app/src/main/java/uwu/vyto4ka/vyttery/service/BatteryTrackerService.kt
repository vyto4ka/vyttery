package uwu.vyto4ka.vyttery.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import uwu.vyto4ka.vyttery.MainActivity
import uwu.vyto4ka.vyttery.R
import uwu.vyto4ka.vyttery.data.repository.VytteryRepository
import uwu.vyto4ka.vyttery.domain.model.CycleSummary
import uwu.vyto4ka.vyttery.ui.util.DurationFormatters
import uwu.vyto4ka.vyttery.widget.VytteryAppWidgetProvider

/**
 * Lightweight Foreground Service tracking screen interactive transitions, charger plug/unplug,
 * and battery discharge points without holding wakelocks during Deep Sleep.
 */
class BatteryTrackerService : LifecycleService() {

    private lateinit var repository: VytteryRepository
    private var activeTickerJob: Job? = null
    private var lastObservedLevel: Int = -1
    private var lastObservedCharging: Boolean? = null
    private var isScreenInteractive: Boolean = true

    private val systemEventsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    onImmediateHardwareEvent(stickyBattery = null, forceApps = false)
                    restartActiveLoopIfNeeded()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    onImmediateHardwareEvent(stickyBattery = null, forceApps = true)
                    restartActiveLoopIfNeeded()
                }
                Intent.ACTION_POWER_CONNECTED,
                Intent.ACTION_POWER_DISCONNECTED -> {
                    onImmediateHardwareEvent(stickyBattery = null, forceApps = true)
                    restartActiveLoopIfNeeded()
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val rawLvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val pct = if (rawLvl >= 0) ((rawLvl * 100f) / scale).toInt() else -1
                    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0

                    if (pct != lastObservedLevel || plugged != lastObservedCharging) {
                        lastObservedLevel = pct
                        lastObservedCharging = plugged
                        onImmediateHardwareEvent(stickyBattery = intent, forceApps = false)
                        restartActiveLoopIfNeeded()
                    }
                }
                Intent.ACTION_CONFIGURATION_CHANGED -> {
                    VytteryAppWidgetProvider.updateAllWidgets(this@BatteryTrackerService)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = VytteryRepository.getInstance(this)
        ensureNotificationChannel()

        val initialNotif = buildNotification(cycle = null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                initialNotif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotif)
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
        }
        ContextCompat.registerReceiver(
            this,
            systemEventsReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val hw = repository.telemetryCollector.readHardwareSnapshot()
        isScreenInteractive = hw.isScreenOn
        lastObservedLevel = hw.level
        lastObservedCharging = hw.isCharging

        onImmediateHardwareEvent(stickyBattery = null, forceApps = true)
        restartActiveLoopIfNeeded()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_REFRESH_NOW) {
            onImmediateHardwareEvent(stickyBattery = null, forceApps = true)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        activeTickerJob?.cancel()
        runCatching { unregisterReceiver(systemEventsReceiver) }
        super.onDestroy()
    }

    private fun onImmediateHardwareEvent(stickyBattery: Intent?, forceApps: Boolean) {
        lifecycleScope.launch {
            val cycle = repository.recordTelemetryTick(
                stickyBatteryIntent = stickyBattery,
                forceAppSliceRefresh = forceApps
            )
            updateForegroundNotification(cycle)
            VytteryAppWidgetProvider.updateAllWidgets(this@BatteryTrackerService)
        }
    }

    /**
     * Runs a periodic loop ONLY while the screen is interactive OR while charging:
     * - Charging: every 4s while screen is ON (live mA/W), every 30s while screen is OFF.
     * - Discharging + Screen ON: every 45s to keep SoT and widget crisp.
     * - Discharging + Screen OFF: NO loop at all -> 0% wakelock overhead during Deep Sleep!
     */
    private fun restartActiveLoopIfNeeded() {
        activeTickerJob?.cancel()
        val charging = lastObservedCharging == true

        if (!isScreenInteractive && !charging) {
            return
        }

        activeTickerJob = lifecycleScope.launch {
            while (isActive) {
                val intervalMs = when {
                    charging && isScreenInteractive -> 4_000L
                    charging -> 30_000L
                    else -> 45_000L
                }
                delay(intervalMs)
                val cycle = repository.recordTelemetryTick(forceAppSliceRefresh = false)
                updateForegroundNotification(cycle)
                VytteryAppWidgetProvider.updateAllWidgets(this@BatteryTrackerService)
            }
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }
        nm.createNotificationChannel(channel)
    }

    private fun updateForegroundNotification(cycle: CycleSummary) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(cycle))
    }

    private fun buildNotification(cycle: CycleSummary?): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val liveCharge = repository.liveChargingFlow.value
        val title: String
        val body: String

        if (liveCharge != null) {
            val pausedSot = DurationFormatters.formatHoursMinutes(cycle?.screenOnTimeMs ?: 0L, this)
            title = getString(R.string.notif_charging_title, liveCharge.level, liveCharge.currentMa)
            body = getString(
                R.string.notif_charging_body,
                liveCharge.powerWatts,
                liveCharge.temperatureCelsius,
                pausedSot
            )
        } else if (cycle != null) {
            val sot = DurationFormatters.formatHoursMinutes(cycle.screenOnTimeMs, this)
            val total = DurationFormatters.formatHoursMinutes(cycle.totalActiveSessionDurationMs, this)
            title = getString(R.string.notif_discharging_title, sot, cycle.currentLevel)
            body = getString(R.string.notif_discharging_body, total, cycle.deepSleepSharePercent)
        } else {
            title = getString(R.string.app_name)
            body = getString(R.string.status_discharging)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_battery)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "vyttery_live_session"
        const val NOTIFICATION_ID = 1001
        const val ACTION_REFRESH_NOW = "uwu.vyto4ka.vyttery.action.REFRESH_NOW"

        fun startOrRefresh(context: Context, forceRefresh: Boolean = false) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, BatteryTrackerService::class.java).apply {
                if (forceRefresh) action = ACTION_REFRESH_NOW
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }
        }
    }
}
