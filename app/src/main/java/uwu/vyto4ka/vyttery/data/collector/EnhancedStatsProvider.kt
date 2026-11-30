package uwu.vyto4ka.vyttery.data.collector

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Reads privileged `dumpsys batterystats --checkin` safely via:
 * 1) Shizuku (UID 2000 shell Binder process),
 * 2) Direct dumpsys if `BATTERY_STATS` + `DUMP` permissions are granted and allowed by SELinux,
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
        const val SHIZUKU_REQUEST_CODE = 4201

        fun buildAdbGrantCommand(packageName: String): String =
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

            // 1. Try Shizuku shell process
            if (status.shizukuGranted) {
                val parsed = runShizukuCheckin()
                if (parsed != null && parsed.isMeaningful) {
                    return@withContext parsed to AccessSource.SHIZUKU
                }
            }

            // 2. Try direct dumpsys when ADB permissions are granted
            if (status.adbBatteryStatsGranted) {
                val parsed = runProcessSafely(arrayOf("dumpsys", "batterystats", "--checkin"))
                if (parsed != null && parsed.isMeaningful) {
                    return@withContext parsed to AccessSource.ADB_PERMISSION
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

    private suspend fun runShizukuCheckin(): BatterystatsCheckinParser.ParsedCheckinStats? {
        return withTimeoutOrNull(6_000L) {
            try {
                // Shizuku.newProcess is package-private in newer API jars; invoke safely via declared method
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
