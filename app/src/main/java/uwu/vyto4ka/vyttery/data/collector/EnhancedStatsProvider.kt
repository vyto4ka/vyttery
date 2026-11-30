package uwu.vyto4ka.vyttery.data.collector

import android.content.Context
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Reads privileged `batterystats --checkin` safely via:
 * 1) Shizuku (`ShizukuBinderWrapper` / UID 2000 shell Binder process),
 * 2) Direct `IBinder.dump("--checkin")` to `system_server` over `ParcelFileDescriptor.createPipe()`
 *    when `BATTERY_STATS` + `DUMP` permissions are granted via ADB (avoids SELinux block on `/system/bin/dumpsys`),
 * 3) Optional Root (`su -c`) fallback if device is rooted.
 *
 * Uses fixed command arguments only (zero user-input interpolation).
 */
class EnhancedStatsProvider(private val context: Context) {

    enum class AccessSource {
        NONE,
        SHIZUKU,
        ADB_PERMISSION,
        ROOT
    }

    data class AccessStatus(
        val shizukuBinderAlive: Boolean,
        val shizukuGranted: Boolean,
        val adbBatteryStatsGranted: Boolean,
        val activeSource: AccessSource
    )

    companion object {
        const val PERMISSION_BATTERY_STATS = "android.permission.BATTERY_STATS"
        const val PERMISSION_DUMP = "android.permission.DUMP"
        const val PERMISSION_PACKAGE_USAGE_STATS = "android.permission.PACKAGE_USAGE_STATS"
        const val SHIZUKU_REQUEST_CODE = 4201

        fun buildAdbGrantCommand(packageName: String): String =
            "adb shell pm grant $packageName android.permission.PACKAGE_USAGE_STATS && " +
                "adb shell appops set $packageName GET_USAGE_STATS allow && " +
                "adb shell pm grant $packageName android.permission.BATTERY_STATS && " +
                "adb shell pm grant $packageName android.permission.DUMP && " +
                "adb shell dumpsys deviceidle whitelist +$packageName"
    }

    fun getAccessStatus(): AccessStatus {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val shizukuGranted = if (binderAlive) {
            runCatching {
                !Shizuku.isPreV11() &&
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        } else {
            false
        }

        val batteryPerm = context.checkSelfPermission(PERMISSION_BATTERY_STATS) ==
            PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(PERMISSION_DUMP) ==
            PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(PERMISSION_PACKAGE_USAGE_STATS) ==
            PackageManager.PERMISSION_GRANTED

        val source = when {
            shizukuGranted -> AccessSource.SHIZUKU
            batteryPerm -> AccessSource.ADB_PERMISSION
            else -> AccessSource.NONE
        }

        return AccessStatus(
            shizukuBinderAlive = binderAlive,
            shizukuGranted = shizukuGranted,
            adbBatteryStatsGranted = batteryPerm,
            activeSource = source
        )
    }

    fun requestShizukuPermission(): Boolean {
        return try {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true
            Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
            true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun fetchPreciseCheckinStats(): Pair<BatterystatsCheckinParser.ParsedCheckinStats?, AccessSource> =
        withContext(Dispatchers.IO) {
            val status = getAccessStatus()

            // 1. Try Shizuku Binder wrapper (--usage) first, then Shizuku shell process fallback
            if (status.shizukuGranted) {
                val rawBinder = getBatterystatsBinder()
                val viaWrapper = rawBinder?.let { dumpBinderUsageStats(ShizukuBinderWrapper(it)) }
                if (viaWrapper != null && viaWrapper.isMeaningful) {
                    return@withContext viaWrapper to AccessSource.SHIZUKU
                }
                val viaShell = runShizukuCheckin()
                if (viaShell != null && viaShell.isMeaningful) {
                    return@withContext viaShell to AccessSource.SHIZUKU
                }
            }

            // 2. Direct IBinder DUMP_TRANSACTION ("--usage") to system_server when ADB permissions are granted.
            //    Unlike "--checkin", "--usage" dumps BatteryUsageStats directly without calling
            //    PackageManager.getInstalledApplications(MATCH_ANY_USER) (which requires INTERACT_ACROSS_USERS).
            if (status.adbBatteryStatsGranted) {
                val rawBinder = getBatterystatsBinder()
                val viaBinder = rawBinder?.let { dumpBinderUsageStats(it) }
                if (viaBinder != null && viaBinder.isMeaningful) {
                    return@withContext viaBinder to AccessSource.ADB_PERMISSION
                }
                val viaProcess = runProcessSafely(arrayOf("dumpsys", "batterystats", "--checkin"))
                if (viaProcess != null && viaProcess.isMeaningful) {
                    return@withContext viaProcess to AccessSource.ADB_PERMISSION
                }
            }

            // 3. Optional Root auto-pickup (only if `su` binary exists on PATH, never blocks)
            if (hasSuBinary()) {
                val parsed = runProcessSafely(arrayOf("su", "-c", "dumpsys batterystats --checkin"))
                if (parsed != null && parsed.isMeaningful) {
                    return@withContext parsed to AccessSource.ROOT
                }
            }

            null to AccessSource.NONE
        }

    internal suspend fun dumpBinderUsageStats(
        targetBinder: IBinder
    ): BatterystatsCheckinParser.ParsedCheckinStats? {
        return withTimeoutOrNull(6_000L) {
            var readPfd: ParcelFileDescriptor? = null
            var writePfd: ParcelFileDescriptor? = null
            try {
                val pipe = ParcelFileDescriptor.createPipe()
                readPfd = pipe[0]
                writePfd = pipe[1]

                val writerFd = writePfd
                val writerScope = CoroutineScope(Dispatchers.IO)
                val writerJob = writerScope.launch {
                    val data = android.os.Parcel.obtain()
                    val reply = android.os.Parcel.obtain()
                    try {
                        data.writeFileDescriptor(writerFd.fileDescriptor)
                        data.writeStringArray(arrayOf("--usage"))
                        targetBinder.transact(IBinder.DUMP_TRANSACTION, data, reply, 0)
                        reply.readException()
                    } catch (_: Throwable) {
                        // Ignore SecurityException or broken pipe if reader finishes/aborts
                    } finally {
                        runCatching { data.recycle() }
                        runCatching { reply.recycle() }
                        runCatching { writerFd.close() }
                    }
                }

                try {
                    ParcelFileDescriptor.AutoCloseInputStream(readPfd).use { stream ->
                        BufferedReader(InputStreamReader(stream)).use { reader ->
                            BatterystatsCheckinParser.parseUsageDump(reader)
                        }
                    }
                } finally {
                    runCatching { readPfd.close() }
                    runCatching { writerJob.cancel() }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { writePfd?.close() }
                runCatching { readPfd?.close() }
            }
        }
    }

    private fun getBatterystatsBinder(): IBinder? {
        runCatching { SystemServiceHelper.getSystemService("batterystats") }
            .getOrNull()
            ?.let { return it }
        return runCatching {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getMethod("getService", String::class.java)
            getService.invoke(null, "batterystats") as? IBinder
        }.getOrNull()
    }

    private suspend fun runShizukuCheckin(): BatterystatsCheckinParser.ParsedCheckinStats? {
        return withTimeoutOrNull(6_000L) {
            try {
                val method = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java
                )
                method.isAccessible = true
                val proc = method.invoke(
                    null,
                    arrayOf("dumpsys", "batterystats", "--checkin"),
                    null,
                    null
                ) as? Process ?: return@withTimeoutOrNull null

                try {
                    proc.inputStream.use { stream ->
                        BufferedReader(InputStreamReader(stream)).use { reader ->
                            BatterystatsCheckinParser.parse(reader)
                        }
                    }
                } finally {
                    runCatching { proc.destroy() }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
        }
    }

    private suspend fun runProcessSafely(cmd: Array<String>): BatterystatsCheckinParser.ParsedCheckinStats? {
        return withTimeoutOrNull(5_000L) {
            var process: Process? = null
            try {
                process = ProcessBuilder(*cmd)
                    .redirectErrorStream(false)
                    .start()
                process.errorStream.close()
                process.inputStream.use { stream ->
                    BufferedReader(InputStreamReader(stream)).use { reader ->
                        BatterystatsCheckinParser.parse(reader)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { process?.destroyForcibly() }
            }
        }
    }

    private fun hasSuBinary(): Boolean {
        val candidates = arrayOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/debug_ramdisk/su")
        return candidates.any { path ->
            runCatching { java.io.File(path).canExecute() }.getOrDefault(false)
        }
    }
}
