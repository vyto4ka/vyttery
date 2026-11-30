package uwu.vyto4ka.vyttery.data.collector

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.Display
import uwu.vyto4ka.vyttery.data.db.AppUsageSliceEntity
import uwu.vyto4ka.vyttery.domain.engine.BatteryCurrentNormalizer
import uwu.vyto4ka.vyttery.domain.engine.SlotAndDrainCalculator
import uwu.vyto4ka.vyttery.domain.model.ChargeSegment

/**
 * Collects unprivileged hardware and OS telemetry:
 * - Battery level, status, current (mA), voltage (V), power (W), charge counter (mAh), temperature (°C)
 * - Kernel Deep Sleep via `elapsedRealtime() - uptimeMillis()`
 * - Active radio/transport state (Mobile LTE/5G, Wi-Fi, Bluetooth, Hotspot)
 * - Per-2h-slot foreground & background app usage and Screen-On gap recovery via `UsageEvents`
 */
class DeviceTelemetryCollector(private val context: Context) {

    data class HardwareSnapshot(
        val epochMs: Long,
        val elapsedRealtimeMs: Long,
        val uptimeMs: Long,
        val level: Int,
        val isCharging: Boolean,
        val isStatusFull: Boolean,
        val isScreenOn: Boolean,
        val signedCurrentMa: Int,
        val voltageVolts: Float,
        val powerWatts: Float,
        val temperatureDeciC: Int,
        val chargeCounterMah: Int,
        val onMobileNetwork: Boolean,
        val onWifi: Boolean,
        val onBluetooth: Boolean
    ) {
        val temperatureCelsius: Float
            get() = temperatureDeciC / 10f
    }

    data class PermissionState(
        val hasUsageStatsAccess: Boolean,
        val isIgnoringBatteryOptimizations: Boolean
    )

    fun getPermissionState(): PermissionState {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
        val mode = appOps?.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        ) ?: AppOpsManager.MODE_ERRORED
        val hasUsage = mode == AppOpsManager.MODE_ALLOWED

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringOpt = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false

        return PermissionState(
            hasUsageStatsAccess = hasUsage,
            isIgnoringBatteryOptimizations = ignoringOpt
        )
    }

    fun readHardwareSnapshot(stickyBatteryIntent: Intent? = null): HardwareSnapshot {
        val nowEpoch = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val uptime = SystemClock.uptimeMillis()

        val batteryIntent = stickyBatteryIntent ?: context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager

        val rawLevel = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val computedLevel = if (rawLevel >= 0) {
            ((rawLevel * 100f) / scale).toInt().coerceIn(0, 100)
        } else {
            (bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100).coerceIn(0, 100)
        }

        val status = batteryIntent?.getIntExtra(
            BatteryManager.EXTRA_STATUS,
            BatteryManager.BATTERY_STATUS_UNKNOWN
        ) ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

        val isCharging = plugged != 0 ||
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            (status == BatteryManager.BATTERY_STATUS_FULL && plugged != 0)
        val isStatusFull = status == BatteryManager.BATTERY_STATUS_FULL

        val rawVoltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 3850) ?: 3850
        val tempDeciC = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 280) ?: 280

        val rawCurrent = bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0L
        val rawCounter = bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: 0L

        val normalizedPower = BatteryCurrentNormalizer.normalize(
            rawCurrentNow = rawCurrent,
            rawVoltageMv = rawVoltageMv,
            isCharging = isCharging
        )
        val counterMah = BatteryCurrentNormalizer.normalizeChargeCounterMah(rawCounter).toInt()

        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val isScreenOn = dm?.displays?.any { display ->
            display.state == Display.STATE_ON
        } ?: ((context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isInteractive ?: true)

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val onMobile = !onWifi && caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val onBt = caps?.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) == true

        return HardwareSnapshot(
            epochMs = nowEpoch,
            elapsedRealtimeMs = elapsed,
            uptimeMs = uptime,
            level = computedLevel,
            isCharging = isCharging,
            isStatusFull = isStatusFull,
            isScreenOn = isScreenOn,
            signedCurrentMa = normalizedPower.signedCurrentMa,
            voltageVolts = normalizedPower.voltageVolts,
            powerWatts = normalizedPower.powerWatts,
            temperatureDeciC = tempDeciC,
            chargeCounterMah = counterMah,
            onMobileNetwork = onMobile,
            onWifi = onWifi,
            onBluetooth = onBt
        )
    }

    /**
     * Reconstructs exact Screen-On duration between [fromEpochMs] and [toEpochMs]
     * from OS `UsageEvents` (excluding intervals inside [chargeSegments]).
     * Used when recovering from a reboot or OEM process kill.
     */
    fun queryHistoricalScreenOnMs(
        fromEpochMs: Long,
        toEpochMs: Long,
        chargeSegments: List<ChargeSegment>
    ): Long? {
        if (!getPermissionState().hasUsageStatsAccess || toEpochMs <= fromEpochMs) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null

        val events = runCatching { usm.queryEvents(fromEpochMs, toEpochMs) }.getOrNull() ?: return null
        val event = UsageEvents.Event()
        var interactiveSince: Long? = null
        var totalMs = 0L
        var sawInteractiveEvents = false

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    sawInteractiveEvents = true
                    if (interactiveSince == null) {
                        interactiveSince = event.timeStamp
                    }
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    sawInteractiveEvents = true
                    val start = interactiveSince ?: fromEpochMs
                    totalMs += subtractChargingOverlap(start, event.timeStamp, chargeSegments)
                    interactiveSince = null
                }
            }
        }

        if (!sawInteractiveEvents) return null
        if (interactiveSince != null) {
            totalMs += subtractChargingOverlap(interactiveSince, toEpochMs, chargeSegments)
        }
        return totalMs.coerceAtLeast(0L)
    }

    /**
     * Builds per-2h-slot app usage slices for `[cycleStartEpochMs, nowEpochMs]`,
     * excluding intervals when the phone was paused on a charger.
     * Optionally enriches per-package mAh weights from privileged `dumpsys batterystats` data.
     */
    fun collectAppSlicesForCycle(
        cycleId: Long,
        cycleStartEpochMs: Long,
        nowEpochMs: Long,
        chargeSegments: List<ChargeSegment>,
        preciseStats: BatterystatsCheckinParser.ParsedCheckinStats?
    ): List<AppUsageSliceEntity> {
        if (!getPermissionState().hasUsageStatsAccess || nowEpochMs <= cycleStartEpochMs) {
            return emptyList()
        }

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyList()
        val pm = context.packageManager
        val defaultLauncherPkg = resolveDefaultLauncherPackage(pm)
        val hiddenCorePackages = buildSet {
            add("com.android.systemui")
            add("android")
            add(context.packageName)
            if (!defaultLauncherPkg.isNullOrBlank()) add(defaultLauncherPkg)
        }

        val events = runCatching { usm.queryEvents(cycleStartEpochMs, nowEpochMs) }.getOrNull()
            ?: return emptyList()

        data class SlotPkgKey(val slotIndex: Int, val packageName: String)
        data class SlotBucket(var screenMs: Long = 0L, var bgMs: Long = 0L)

        val buckets = HashMap<SlotPkgKey, SlotBucket>()
        val fgStartByPkg = HashMap<String, Long>()
        val fgsStartByPkg = HashMap<String, Long>()
        var isScreenCurrentlyInteractive = true

        fun addInterval(pkg: String, rawStart: Long, rawEnd: Long, isForegroundScreen: Boolean) {
            val clampedStart = maxOf(rawStart, cycleStartEpochMs)
            val clampedEnd = minOf(rawEnd, nowEpochMs)
            if (clampedEnd <= clampedStart) return

            // Split across 2-hour slot boundaries so slot filtering on the chart is exact!
            var cursor = clampedStart
            while (cursor < clampedEnd) {
                val slotIdx = SlotAndDrainCalculator.slotIndexForTimestamp(cycleStartEpochMs, cursor)
                val slotBoundaryEnd = cycleStartEpochMs + (slotIdx + 1L) * SlotAndDrainCalculator.SLOT_DURATION_MS
                val stepEnd = minOf(clampedEnd, slotBoundaryEnd)
                val activeDischargingMs = subtractChargingOverlap(cursor, stepEnd, chargeSegments)

                if (activeDischargingMs > 0L) {
                    val bucket = buckets.getOrPut(SlotPkgKey(slotIdx, pkg)) { SlotBucket() }
                    if (isForegroundScreen) {
                        bucket.screenMs += activeDischargingMs
                    } else {
                        bucket.bgMs += activeDischargingMs
                    }
                }
                cursor = stepEnd
            }
        }

        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            val ts = event.timeStamp

            when (event.eventType) {
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    isScreenCurrentlyInteractive = true
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                    isScreenCurrentlyInteractive = false
                    // Close any active resumed activities when screen turns off
                    for ((activePkg, startedAt) in fgStartByPkg) {
                        addInterval(activePkg, startedAt, ts, isForegroundScreen = true)
                    }
                    fgStartByPkg.clear()
                }
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (isScreenCurrentlyInteractive) {
                        fgStartByPkg.putIfAbsent(pkg, ts)
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val startedAt = fgStartByPkg.remove(pkg)
                    if (startedAt != null) {
                        addInterval(pkg, startedAt, ts, isForegroundScreen = true)
                    }
                }
                UsageEvents.Event.FOREGROUND_SERVICE_START -> {
                    fgsStartByPkg.putIfAbsent(pkg, ts)
                }
                UsageEvents.Event.FOREGROUND_SERVICE_STOP -> {
                    val startedAt = fgsStartByPkg.remove(pkg)
                    if (startedAt != null) {
                        addInterval(pkg, startedAt, ts, isForegroundScreen = false)
                    }
                }
            }
        }

        if (isScreenCurrentlyInteractive) {
            for ((activePkg, startedAt) in fgStartByPkg) {
                addInterval(activePkg, startedAt, nowEpochMs, isForegroundScreen = true)
            }
        }
        for ((bgPkg, startedAt) in fgsStartByPkg) {
            addInterval(bgPkg, startedAt, nowEpochMs, isForegroundScreen = false)
        }

        // Map precise UID mAh to packageName if available from Shizuku/ADB/Root
        val preciseMahByPkg = HashMap<String, Float>()
        if (preciseStats != null) {
            for ((uid, mah) in preciseStats.uidPowerMah) {
                val pkgFromCheckin = preciseStats.uidToPackage[uid]
                val resolvedPkg = pkgFromCheckin ?: runCatching {
                    pm.getPackagesForUid(uid)?.firstOrNull()
                }.getOrNull()
                if (!resolvedPkg.isNullOrBlank()) {
                    preciseMahByPkg[resolvedPkg] = (preciseMahByPkg[resolvedPkg] ?: 0f) + mah
                }
            }
        }

        // Total weighted duration per package to distribute precise mAh proportionally across 2h slots
        val totalProxyByPkg = HashMap<String, Float>()
        for ((key, bucket) in buckets) {
            val proxy = (bucket.screenMs / 60_000f) * 4.5f + (bucket.bgMs / 60_000f) * 1.0f
            totalProxyByPkg[key.packageName] = (totalProxyByPkg[key.packageName] ?: 0f) + proxy
        }

        val appInfoCache = HashMap<String, Pair<String, Boolean>>()
        fun resolveAppMeta(pkg: String): Pair<String, Boolean> {
            return appInfoCache.getOrPut(pkg) {
                runCatching {
                    val ai = pm.getApplicationInfo(pkg, 0)
                    val label = pm.getApplicationLabel(ai).toString().ifBlank { pkg }
                    val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                    label to isSys
                }.getOrElse { pkg.substringAfterLast('.') to false }
            }
        }

        val entities = ArrayList<AppUsageSliceEntity>(buckets.size)
        for ((key, bucket) in buckets) {
            // Subtract screen time overlap from background service time so we never double-count foreground
            val cleanBgMs = (bucket.bgMs - bucket.screenMs).coerceAtLeast(0L)
            if (bucket.screenMs < 5_000L && cleanBgMs < 30_000L) continue

            val (label, isSys) = resolveAppMeta(key.packageName)
            val slotProxy = (bucket.screenMs / 60_000f) * 4.5f + (cleanBgMs / 60_000f) * 1.0f
            val pkgTotalProxy = totalProxyByPkg[key.packageName] ?: 0f
            val precisePkgMah = preciseMahByPkg[key.packageName]

            val mahWeight = if (precisePkgMah != null && pkgTotalProxy > 0f) {
                precisePkgMah * (slotProxy / pkgTotalProxy)
            } else {
                // Realistic baseline (~6.5 mAh/min screen, ~1.4 mAh/min active FGS)
                (bucket.screenMs / 60_000f) * 6.5f + (cleanBgMs / 60_000f) * 1.4f
            }

            entities += AppUsageSliceEntity(
                cycleId = cycleId,
                slotIndex = key.slotIndex,
                packageName = key.packageName,
                label = label,
                isSystemApp = isSys || key.packageName in hiddenCorePackages,
                isHiddenCoreSystem = key.packageName in hiddenCorePackages,
                screenTimeMs = bucket.screenMs,
                backgroundTimeMs = cleanBgMs,
                rawPowerWeightMah = mahWeight
            )
        }

        return entities
    }

    private fun resolveDefaultLauncherPackage(pm: PackageManager): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return runCatching {
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo
                ?.packageName
        }.getOrNull()
    }

    private fun subtractChargingOverlap(
        startMs: Long,
        endMs: Long,
        chargeSegments: List<ChargeSegment>
    ): Long {
        if (endMs <= startMs) return 0L
        if (chargeSegments.isEmpty()) return endMs - startMs

        var overlap = 0L
        for (seg in chargeSegments) {
            val segEnd = seg.endEpochMs ?: Long.MAX_VALUE
            val ovStart = maxOf(startMs, seg.startEpochMs)
            val ovEnd = minOf(endMs, segEnd)
            if (ovEnd > ovStart) {
                overlap += (ovEnd - ovStart)
            }
        }
        return (endMs - startMs - overlap).coerceAtLeast(0L)
    }
}
