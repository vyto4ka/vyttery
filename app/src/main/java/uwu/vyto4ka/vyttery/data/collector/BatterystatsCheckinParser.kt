package uwu.vyto4ka.vyttery.data.collector

import uwu.vyto4ka.vyttery.domain.model.SystemCategoryType
import java.io.BufferedReader

/**
 * Streaming parser for `dumpsys batterystats --checkin` (AOSP BatteryStats.dumpCheckinLocked).
 * Parses only `uid`, `pwi`, `misc`, and `dc` rows without buffering multi-megabyte output in memory.
 */
object BatterystatsCheckinParser {

    data class ParsedCheckinStats(
        val uidToPackage: Map<Int, String>,
        val uidPowerMah: Map<Int, Float>,
        val systemPowerMah: Map<SystemCategoryType, Float>,
        val screenOnTimeMs: Long?,
        val totalDischargedPercent: Int?
    ) {
        val isMeaningful: Boolean
            get() = uidPowerMah.isNotEmpty() || systemPowerMah.isNotEmpty()
    }

    fun parse(reader: BufferedReader): ParsedCheckinStats {
        val uidToPkg = HashMap<Int, String>()
        val uidPower = HashMap<Int, Float>()
        val sysPower = EnumMapCompat.newSystemMap()
        var screenOnMs: Long? = null
        var dischargedPct: Int? = null

        reader.useLines { lines ->
            for (rawLine in lines) {
                if (rawLine.isBlank()) continue
                val parts = rawLine.split(',')
                if (parts.size < 5) continue

                val uidField = parts[1].toIntOrNull() ?: continue
                val statMode = parts[2]
                val section = parts[3]

                // 1) UID -> package mapping: 9,0,i,uid,10234,org.telegram.messenger
                if (section == "uid" && parts.size >= 6) {
                    val mappedUid = parts[4].toIntOrNull()
                    val pkg = parts[5].trim()
                    if (mappedUid != null && pkg.isNotEmpty()) {
                        uidToPkg.putIfAbsent(mappedUid, pkg)
                    }
                    continue
                }

                // Only inspect "since last charged" ('l') or current ('c') stats
                if (statMode != "l" && statMode != "c") continue

                when (section) {
                    // 2) Power Use Item: 9,<uid>,l,pwi,<type>,<mah>,...
                    "pwi" -> {
                        if (parts.size >= 6) {
                            val itemType = parts[4].trim()
                            val mah = parts[5].toFloatOrNull()?.coerceAtLeast(0f) ?: 0f
                            if (mah <= 0f) continue

                            if (itemType == "uid") {
                                uidPower[uidField] = (uidPower[uidField] ?: 0f) + mah
                            } else if (uidField == 0) {
                                when (itemType) {
                                    "scrn", "amb", "ambient" -> {
                                        addSys(sysPower, SystemCategoryType.SCREEN, mah)
                                    }
                                    "cell", "phone", "mobile" -> {
                                        addSys(sysPower, SystemCategoryType.MOBILE_NETWORK, mah)
                                    }
                                    "wifi" -> {
                                        addSys(sysPower, SystemCategoryType.WIFI, mah)
                                    }
                                    "blue", "bt" -> {
                                        addSys(sysPower, SystemCategoryType.BLUETOOTH, mah)
                                    }
                                    "idle" -> {
                                        addSys(sysPower, SystemCategoryType.IDLE_DEEP_SLEEP, mah)
                                    }
                                    "cpu", "sys", "os", "wakelock", "sensor", "sensors",
                                    "gnss", "gps", "camera", "audio", "video", "flashlight", "memory" -> {
                                        addSys(sysPower, SystemCategoryType.CPU_OS, mah)
                                    }
                                }
                            }
                        }
                    }

                    // 3) Misc summary: 9,0,l,m,<screenOnTimeMs>,... (or legacy 'misc')
                    "m", "misc" -> {
                        if (uidField == 0 && parts.size >= 5) {
                            val parsedScreenMs = parts[4].toLongOrNull()
                            if (parsedScreenMs != null && parsedScreenMs >= 0L) {
                                screenOnMs = parsedScreenMs
                            }
                        }
                    }

                    // 4) Discharge step summary: 9,0,l,dc,<low>,<high>,...
                    "dc" -> {
                        if (uidField == 0 && parts.size >= 6) {
                            val low = parts[4].toIntOrNull()
                            val high = parts[5].toIntOrNull()
                            if (low != null && high != null && high >= 0) {
                                dischargedPct = ((low + high) / 2).coerceAtLeast(0)
                            }
                        }
                    }
                }
            }
        }

        // Fold system daemon UIDs (< 10000: root, system_server, radio, wifi, bluetooth, audio, network_stack)
        val systemUids = uidPower.keys.filter { it in 0 until 10_000 }
        for (sysUid in systemUids) {
            val mah = uidPower.remove(sysUid) ?: continue
            if (mah <= 0f) continue
            when (sysUid) {
                1001 -> addSys(sysPower, SystemCategoryType.MOBILE_NETWORK, mah)
                1010, 1073 -> addSys(sysPower, SystemCategoryType.WIFI, mah)
                1002 -> addSys(sysPower, SystemCategoryType.BLUETOOTH, mah)
                else -> addSys(sysPower, SystemCategoryType.CPU_OS, mah)
            }
        }

        return ParsedCheckinStats(
            uidToPackage = uidToPkg,
            uidPowerMah = uidPower,
            systemPowerMah = sysPower,
            screenOnTimeMs = screenOnMs,
            totalDischargedPercent = dischargedPct
        )
    }

    private fun addSys(
        map: MutableMap<SystemCategoryType, Float>,
        cat: SystemCategoryType,
        mah: Float
    ) {
        map[cat] = (map[cat] ?: 0f) + mah
    }

    private object EnumMapCompat {
        fun newSystemMap(): MutableMap<SystemCategoryType, Float> =
            java.util.EnumMap(SystemCategoryType::class.java)
    }
}
