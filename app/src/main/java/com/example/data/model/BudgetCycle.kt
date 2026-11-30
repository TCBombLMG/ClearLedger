package com.example.data.model

import com.example.data.parser.FormatUtils
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class BudgetPeriodRange(
    val cycleKey: String,
    val startMillis: Long,
    val endInclusiveMillis: Long,
    val nextResetMillis: Long
)

object BudgetCycleUtils {
    const val DEFAULT_RESET_DAY = 1
    const val MIN_RESET_DAY = 1
    const val MAX_RESET_DAY = 31

    fun clampResetDay(day: Int): Int = day.coerceIn(MIN_RESET_DAY, MAX_RESET_DAY)

    fun formatOrdinal(day: Int): String {
        val d = clampResetDay(day)
        val mod100 = d % 100
        val suffix = when {
            mod100 in 11..13 -> "th"
            d % 10 == 1 -> "st"
            d % 10 == 2 -> "nd"
            d % 10 == 3 -> "rd"
            else -> "th"
        }
        return "$d$suffix"
    }

    fun resetDayDescription(resetDay: Int): String {
        val d = clampResetDay(resetDay)
        return when (d) {
            1 -> "1st of each month (calendar month)"
            31 -> "Last day of each month (28th–31st)"
            29, 30 -> "${formatOrdinal(d)} of each month (or last day in shorter months)"
            else -> "${formatOrdinal(d)} of each month"
        }
    }

    fun shortResetBadge(resetDay: Int): String {
        val d = clampResetDay(resetDay)
        return if (d == 31) "Resets last day" else "Resets ${formatOrdinal(d)}"
    }

    fun currentCycleKey(
        resetDay: Int,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String = cycleKeyForMillis(nowMillis, resetDay, timeZone)

    fun cycleKeyForMillis(
        millis: Long,
        resetDay: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val d = clampResetDay(resetDay)
        val cal = Calendar.getInstance(timeZone, Locale.UK).apply {
            timeInMillis = millis
        }
        val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
        val maxInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val effectiveReset = d.coerceAtMost(maxInMonth)
        if (dayOfMonth < effectiveReset) {
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.add(Calendar.MONTH, -1)
        }
        return String.format(
            Locale.UK,
            "%04d-%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1
        )
    }

    fun periodRangeForCycleKey(
        cycleKey: String,
        resetDay: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): BudgetPeriodRange {
        val d = clampResetDay(resetDay)
        val parts = cycleKey.split("-")
        val fallbackCal = Calendar.getInstance(timeZone, Locale.UK)
        val year = parts.getOrNull(0)?.toIntOrNull() ?: fallbackCal.get(Calendar.YEAR)
        val monthZeroBased = ((parts.getOrNull(1)?.toIntOrNull() ?: (fallbackCal.get(Calendar.MONTH) + 1)) - 1)
            .coerceIn(0, 11)

        val startCal = Calendar.getInstance(timeZone, Locale.UK).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
            val effectiveStartDay = d.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.DAY_OF_MONTH, effectiveStartDay)
        }

        val nextResetCal = (startCal.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, 1)
            val effectiveEndResetDay = d.coerceAtMost(getActualMaximum(Calendar.DAY_OF_MONTH))
            set(Calendar.DAY_OF_MONTH, effectiveEndResetDay)
        }

        return BudgetPeriodRange(
            cycleKey = String.format(Locale.UK, "%04d-%02d", year, monthZeroBased + 1),
            startMillis = startCal.timeInMillis,
            endInclusiveMillis = nextResetCal.timeInMillis - 1L,
            nextResetMillis = nextResetCal.timeInMillis
        )
    }

    fun formatPeriodLabel(
        cycleKey: String,
        resetDay: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val d = clampResetDay(resetDay)
        if (d == DEFAULT_RESET_DAY) {
            return FormatUtils.formatMonthLabel(cycleKey)
        }
        val range = periodRangeForCycleKey(cycleKey, d, timeZone)
        val startCal = Calendar.getInstance(timeZone, Locale.UK).apply { timeInMillis = range.startMillis }
        val endCal = Calendar.getInstance(timeZone, Locale.UK).apply { timeInMillis = range.endInclusiveMillis }
        val shortFmt = SimpleDateFormat("d MMM", Locale.UK).apply { this.timeZone = timeZone }
        val fullFmt = SimpleDateFormat("d MMM yyyy", Locale.UK).apply { this.timeZone = timeZone }

        return if (startCal.get(Calendar.YEAR) == endCal.get(Calendar.YEAR)) {
            "${shortFmt.format(Date(range.startMillis))} – ${fullFmt.format(Date(range.endInclusiveMillis))}"
        } else {
            "${fullFmt.format(Date(range.startMillis))} – ${fullFmt.format(Date(range.endInclusiveMillis))}"
        }
    }

    fun formatNextResetDate(
        cycleKey: String,
        resetDay: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val range = periodRangeForCycleKey(cycleKey, resetDay, timeZone)
        val fullFmt = SimpleDateFormat("d MMM yyyy", Locale.UK).apply { this.timeZone = timeZone }
        return fullFmt.format(Date(range.nextResetMillis))
    }

    fun daysUntilReset(
        cycleKey: String,
        resetDay: Int,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Int? {
        val range = periodRangeForCycleKey(cycleKey, resetDay, timeZone)
        if (nowMillis !in range.startMillis..range.endInclusiveMillis) return null
        val todayStart = Calendar.getInstance(timeZone, Locale.UK).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val diffMillis = (range.nextResetMillis - todayStart).coerceAtLeast(0L)
        return ((diffMillis + 86_399_999L) / 86_400_000L).toInt().coerceAtLeast(1)
    }
}
