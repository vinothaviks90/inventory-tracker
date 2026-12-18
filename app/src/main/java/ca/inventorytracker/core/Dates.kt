package ca.inventorytracker.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

object Dates {
    fun todayEpochDay(): Long = LocalDate.now().toEpochDay()
    fun toLocalDate(epochDay: Long): LocalDate = LocalDate.ofEpochDay(epochDay)
    fun format(epochDay: Long): String = toLocalDate(epochDay).toString() // ISO yyyy-MM-dd

    fun monthKey(epochDay: Long): String = YearMonth.from(toLocalDate(epochDay)).toString() // yyyy-MM

    fun previousMonthKey(today: LocalDate = LocalDate.now()): String =
        YearMonth.from(today).minusMonths(1).toString()

    fun monthKeyOf(year: Int, month: Int): String = YearMonth.of(year, month).toString()

    fun monthStartEpochDay(yearMonth: String): Long =
        YearMonth.parse(yearMonth).atDay(1).toEpochDay()

    fun monthEndEpochDay(yearMonth: String): Long =
        YearMonth.parse(yearMonth).atEndOfMonth().toEpochDay()

    fun isInMonth(epochDay: Long, yearMonth: String): Boolean =
        monthKey(epochDay) == yearMonth

    /** All month keys from [fromKey] to [toKey] inclusive, ascending. */
    fun monthsBetween(fromKey: String, toKey: String): List<String> {
        val from = YearMonth.parse(fromKey)
        val to = YearMonth.parse(toKey)
        if (from.isAfter(to)) return emptyList()
        val out = mutableListOf<String>()
        var cur = from
        while (!cur.isAfter(to)) {
            out += cur.toString()
            cur = cur.plusMonths(1)
        }
        return out
    }

    fun currentYearMonth(): String = YearMonth.now().toString()

    /** Millis at the start of the 1st of next month, local time — WorkManager delay target. */
    fun nextMonthStartMillis(zone: ZoneId = ZoneId.systemDefault()): Long {
        val next = YearMonth.now(zone).plusMonths(1).atDay(1)
        return next.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    data class Range(val fromEpochDay: Long, val toEpochDay: Long, val label: String) {
        fun contains(epochDay: Long): Boolean = epochDay in fromEpochDay..toEpochDay
        companion object {
            val ALL = Range(Long.MIN_VALUE / 2, Long.MAX_VALUE / 2, "All time")
        }
    }

    fun rangeFor(preset: String, today: LocalDate = LocalDate.now()): Range = when (preset) {
        "Today" -> Range(today.toEpochDay(), today.toEpochDay(), "Today")
        "Last 7 days" -> Range(today.minusDays(6).toEpochDay(), today.toEpochDay(), "Last 7 days")
        "Current month" -> {
            val ym = YearMonth.from(today)
            Range(ym.atDay(1).toEpochDay(), ym.atEndOfMonth().toEpochDay(), "Current month")
        }
        "Previous month" -> {
            val ym = YearMonth.from(today).minusMonths(1)
            Range(ym.atDay(1).toEpochDay(), ym.atEndOfMonth().toEpochDay(), "Previous month")
        }
        "Current year" -> Range(
            LocalDate.of(today.year, 1, 1).toEpochDay(),
            LocalDate.of(today.year, 12, 31).toEpochDay(), "Current year"
        )
        else -> Range.ALL
    }

    val RANGE_PRESETS = listOf("Today", "Last 7 days", "Current month", "Previous month", "Current year", "All time")

    /**
     * Months in [earliestKey]..[throughKey] (inclusive) that are not in [done].
     * Used by the monthly-report registry to find missed reports. When there is
     * no activity yet ([earliestKey] null), only [throughKey] itself is due.
     */
    fun monthsMissing(earliestKey: String?, throughKey: String, done: Set<String>): List<String> {
        val start = earliestKey ?: throughKey
        return monthsBetween(start, throughKey).filter { it !in done }
    }
}
