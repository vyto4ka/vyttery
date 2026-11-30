package uwu.vyto4ka.vyttery.ui.util

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object DurationFormatters {

    private fun isRussian(locale: Locale = Locale.getDefault()): Boolean =
        locale.language.lowercase(Locale.ROOT).startsWith("ru")

    fun formatHoursMinutes(durationMs: Long, context: Context? = null): String {
        val locale = context?.resources?.configuration?.locales?.get(0) ?: Locale.getDefault()
        val ru = isRussian(locale)
        val totalMinutes = (durationMs.coerceAtLeast(0L) / 60_000L).toInt()
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60

        return when {
            hours > 0 && minutes > 0 -> if (ru) "${hours}ч ${minutes}м" else "${hours}h ${minutes}m"
            hours > 0 -> if (ru) "${hours}ч" else "${hours}h"
            totalMinutes > 0 -> if (ru) "${minutes}м" else "${minutes}m"
            durationMs >= 15_000L -> if (ru) "< 1м" else "< 1m"
            else -> if (ru) "0м" else "0m"
        }
    }

    fun formatCompactDuration(durationMs: Long, context: Context? = null): String {
        val locale = context?.resources?.configuration?.locales?.get(0) ?: Locale.getDefault()
        val ru = isRussian(locale)
        val totalMinutes = (durationMs.coerceAtLeast(0L) / 60_000L).toInt()
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours > 0 && minutes > 0 -> if (ru) "${hours}ч ${minutes}м" else "${hours}h ${minutes}m"
            hours > 0 -> if (ru) "${hours}ч" else "${hours}h"
            else -> if (ru) "${minutes}м" else "${minutes}m"
        }
    }

    fun formatPercentValue(percent: Float): String {
        return when {
            percent <= 0.04f -> "0%"
            percent < 1f -> String.format(Locale.US, "%.1f%%", percent)
            percent < 10f -> String.format(Locale.US, "%.1f%%", percent)
            else -> "${percent.roundToInt()}%"
        }
    }

    fun formatRatePerHour(ratePctPerHour: Float, context: Context? = null): String {
        val locale = context?.resources?.configuration?.locales?.get(0) ?: Locale.getDefault()
        val unit = if (isRussian(locale)) "%/ч" else "%/h"
        if (ratePctPerHour <= 0.05f) return "0.0 $unit"
        return String.format(Locale.US, "%.1f %s", ratePctPerHour, unit)
    }

    fun formatSlotRange(startEpochMs: Long, endEpochMs: Long): String {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        return "${fmt.format(Date(startEpochMs))}–${fmt.format(Date(endEpochMs))}"
    }

    fun formatCycleDateRange(startEpochMs: Long, endEpochMs: Long?): String {
        val locale = Locale.getDefault()
        val dayKeyFmt = SimpleDateFormat("yyyyDDD", locale)
        val dateFmt = SimpleDateFormat("d MMM, HH:mm", locale)
        val timeFmt = SimpleDateFormat("HH:mm", locale)
        val startDate = Date(startEpochMs)
        val startText = dateFmt.format(startDate)
        val endText = endEpochMs?.let { endMs ->
            val endDate = Date(endMs)
            if (dayKeyFmt.format(startDate) == dayKeyFmt.format(endDate)) {
                timeFmt.format(endDate)
            } else {
                dateFmt.format(endDate)
            }
        } ?: "…"
        return "$startText – $endText"
    }
}
