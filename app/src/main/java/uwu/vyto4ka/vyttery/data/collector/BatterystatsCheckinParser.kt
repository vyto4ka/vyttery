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

    /**
     * Parses `dumpsys batterystats --usage` (`BatteryUsageStats.dump`), which `BatteryStatsService`
     * serves over `IBinder.DUMP_TRANSACTION` without calling `getInstalledApplications(MATCH_ANY_USER)`.
     * Stops accumulating `Global` totals as soon as sub-slices like `(on battery, screen on)` begin.
     */
    fun parseUsageDump(reader: BufferedReader): ParsedCheckinStats {
        val uidPower = HashMap<Int, Float>()
        val sysPower = EnumMapCompat.newSystemMap()
        var screenOnMs: Long? = null
        var dischargedPct: Int? = null

        var inGlobalTopLevel = false
        var hasGlobalCpu = false
        var hasGlobalMobileRadio = false
        var hasGlobalWifi = false
        var hasGlobalBt = false

        reader.useLines { lines ->
            for (rawLine in lines) {
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) continue

                if (trimmed.startsWith("Capacity:")) {
                    val cap = extractNumberAfter(trimmed, "Capacity:")
                    val actual = extractNumberAfter(trimmed, "actual drain:")
                        ?: extractNumberAfter(trimmed, "Computed drain:")
                    if (cap != null && cap > 0f && actual != null && actual >= 0f) {
                        dischargedPct = ((actual * 100f) / cap).toInt().coerceAtLeast(0)
                    }
                    continue
                }

                if (trimmed == "Global") {
                    inGlobalTopLevel = true
                    continue
                }

                if (trimmed.startsWith("UID ")) {
                    inGlobalTopLevel = false
                    val afterPrefix = trimmed.removePrefix("UID ").trim()
                    val colonIdx = afterPrefix.indexOf(':')
                    if (colonIdx > 0) {
                        val uidToken = afterPrefix.substring(0, colonIdx).trim()
                        val rest = afterPrefix.substring(colonIdx + 1).trim()
                        val mah = extractLeadingFloat(rest) ?: 0f
                        val uid = parseFormattedUid(uidToken)
                        if (uid != null && mah > 0f) {
                            uidPower[uid] = (uidPower[uid] ?: 0f) + mah
                        }
                    }
                    continue
                }

                if (trimmed.startsWith("User ")) {
                    inGlobalTopLevel = false
                    continue
                }

                if (inGlobalTopLevel) {
                    // Android 16/17 prints sub-slices like "(on battery, screen on)" inside Global;
                    // stop reading Global totals here so sub-slices are never double-counted.
                    if (trimmed.startsWith("(")) {
                        inGlobalTopLevel = false
                        continue
                    }
                    val colonIdx = trimmed.indexOf(':')
                    if (colonIdx <= 0) continue
                    val compName = trimmed.substring(0, colonIdx).trim()
                    // Skip per-process-state breakdown lines such as "cpu(fg)"
                    if (compName.contains('(')) continue

                    val rest = trimmed.substring(colonIdx + 1).trim()
                    val mah = extractLeadingFloat(rest) ?: 0f

                    if (compName == "screen" && rest.contains("duration:")) {
                        val durPart = rest.substringAfter("duration:").trim()
                        val parsedDur = parseBatteryDurationMs(durPart)
                        if (parsedDur > 0L) screenOnMs = parsedDur
                    }

                    if (mah <= 0f) continue

                    when (compName) {
                        "screen", "ambient_display" -> {
                            addSys(sysPower, SystemCategoryType.SCREEN, mah)
                        }
                        "mobile_radio" -> {
                            hasGlobalMobileRadio = true
                            addSys(sysPower, SystemCategoryType.MOBILE_NETWORK, mah)
                        }
                        "phone" -> {
                            addSys(sysPower, SystemCategoryType.MOBILE_NETWORK, mah)
                        }
                        "wifi" -> {
                            hasGlobalWifi = true
                            addSys(sysPower, SystemCategoryType.WIFI, mah)
                        }
                        "bluetooth" -> {
                            hasGlobalBt = true
                            addSys(sysPower, SystemCategoryType.BLUETOOTH, mah)
                        }
                        "idle" -> {
                            addSys(sysPower, SystemCategoryType.IDLE_DEEP_SLEEP, mah)
                        }
                        "cpu" -> {
                            hasGlobalCpu = true
                            addSys(sysPower, SystemCategoryType.CPU_OS, mah)
                        }
                        "system_services", "wakelock", "sensors", "gnss",
                        "camera", "audio", "video", "flashlight", "memory" -> {
                            addSys(sysPower, SystemCategoryType.CPU_OS, mah)
                        }
                    }
                }
            }
        }

        // Remove system UIDs (< 10000) from app map; fold into system categories only if missing from Global
        val systemUids = uidPower.keys.filter { it in 0 until 10_000 }
        for (sysUid in systemUids) {
            val mah = uidPower.remove(sysUid) ?: continue
            if (mah <= 0f) continue
            when (sysUid) {
                1001 -> if (!hasGlobalMobileRadio) addSys(sysPower, SystemCategoryType.MOBILE_NETWORK, mah)
                1010, 1073 -> if (!hasGlobalWifi) addSys(sysPower, SystemCategoryType.WIFI, mah)
                1002 -> if (!hasGlobalBt) addSys(sysPower, SystemCategoryType.BLUETOOTH, mah)
                0, 1000 -> if (!hasGlobalCpu) addSys(sysPower, SystemCategoryType.CPU_OS, mah)
            }
        }

        return ParsedCheckinStats(
            uidToPackage = emptyMap(),
            uidPowerMah = uidPower,
            systemPowerMah = sysPower,
            screenOnTimeMs = screenOnMs,
            totalDischargedPercent = dischargedPct
        )
    }

    internal fun parseFormattedUid(token: String): Int? {
        token.toIntOrNull()?.let { return it }
        if (token.startsWith("u")) {
            val aIdx = token.indexOf('a', startIndex = 1)
            if (aIdx > 1) {
                val userId = token.substring(1, aIdx).toIntOrNull() ?: return null
                val appId = token.substring(aIdx + 1).takeWhile { it.isDigit() }.toIntOrNull() ?: return null
                return userId * 100_000 + 10_000 + appId
            }
            val sIdx = token.indexOf('s', startIndex = 1)
            if (sIdx > 1) {
                return token.substring(sIdx + 1).takeWhile { it.isDigit() }.toIntOrNull()
            }
        }
        return null
    }

    private fun extractNumberAfter(line: String, marker: String): Float? {
        val idx = line.indexOf(marker)
        if (idx < 0) return null
        return extractLeadingFloat(line.substring(idx + marker.length).trim())
    }

    private fun extractLeadingFloat(text: String): Float? {
        val numStr = text.takeWhile { it.isDigit() || it == '.' || it == ',' }
            .trimEnd('.', ',')
            .replace(',', '.')
        return numStr.toFloatOrNull()
    }

    internal fun parseBatteryDurationMs(raw: String): Long {
        var totalMs = 0L
        val regex = Regex("""(\d+)\s*(d|h|m|s|ms)\b""")
        for (match in regex.findAll(raw)) {
            val v = match.groupValues[1].toLongOrNull() ?: continue
            totalMs += when (match.groupValues[2]) {
                "d" -> v * 86_400_000L
                "h" -> v * 3_600_000L
                "m" -> v * 60_000L
                "s" -> v * 1_000L
                "ms" -> v
                else -> 0L
            }
        }
        return totalMs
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
