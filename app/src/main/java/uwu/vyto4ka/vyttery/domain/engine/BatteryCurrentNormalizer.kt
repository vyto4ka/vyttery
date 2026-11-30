package uwu.vyto4ka.vyttery.domain.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Normalizes OEM-specific BatteryManager current and voltage readings.
 * Handles microamperes vs milliamperes, inverted sign conventions across Qualcomm/MediaTek/Tensor,
 * and dual-cell voltage reporting on Oppo/OnePlus devices.
 */
object BatteryCurrentNormalizer {

    data class NormalizedPower(
        val signedCurrentMa: Int,
        val voltageVolts: Float,
        val powerWatts: Float
    )

    fun normalize(
        rawCurrentNow: Long,
        rawVoltageMv: Int,
        isCharging: Boolean
    ): NormalizedPower {
        if (rawCurrentNow == Long.MIN_VALUE || rawCurrentNow == 0L) {
            val volts = normalizeVoltageVolts(rawVoltageMv)
            return NormalizedPower(signedCurrentMa = 0, voltageVolts = volts, powerWatts = 0f)
        }

        val absRaw = abs(rawCurrentNow)
        // Most Android HALs report microamperes (e.g. 450_000 for 450 mA),
        // while a few report milliamperes directly (e.g. 450).
        // Fast charging up to ~20A is 20_000 mA or 20_000_000 uA.
        val magnitudeMa = when {
            absRaw >= 25_000L -> (absRaw / 1_000.0).roundToInt()
            else -> absRaw.toInt()
        }.coerceIn(0, 25_000)

        val signedMa = if (isCharging) magnitudeMa else -magnitudeMa
        val volts = normalizeVoltageVolts(rawVoltageMv)

        // On dual-cell series batteries (Oppo SuperVOOC / OnePlus), voltageMv can read ~7600–8900 mV
        // while current is per-cell, or voltage reads ~4200 mV. Power = |I(A)| * V.
        val watts = ((magnitudeMa / 1_000f) * volts).coerceIn(0f, 240f)

        return NormalizedPower(
            signedCurrentMa = signedMa,
            voltageVolts = volts,
            powerWatts = watts
        )
    }

    fun normalizeVoltageVolts(rawVoltageMv: Int): Float {
        if (rawVoltageMv <= 0) return 3.85f
        // Some rare kernels report millivolts (3800..9000), a few report microvolts (3_800_000) or volts (4).
        return when {
            rawVoltageMv > 100_000 -> rawVoltageMv / 1_000_000f
            rawVoltageMv > 100 -> rawVoltageMv / 1_000f
            else -> rawVoltageMv.toFloat()
        }.coerceIn(2.8f, 10.0f)
    }

    fun normalizeChargeCounterMah(rawChargeCounterUah: Long): Float {
        if (rawChargeCounterUah <= 0L || rawChargeCounterUah == Long.MIN_VALUE) return 0f
        return if (rawChargeCounterUah > 50_000L) {
            rawChargeCounterUah / 1_000f
        } else {
            rawChargeCounterUah.toFloat()
        }
    }
}
