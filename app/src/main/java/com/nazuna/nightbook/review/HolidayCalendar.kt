package com.nazuna.nightbook.review

import com.nazuna.nightbook.data.AppPrefs
import com.nazuna.nightbook.data.TomorrowOverride
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Mainland China statutory-holiday and make-up workday table for 2026–2027.
 *
 * Sources (State Council general office notices):
 *  - 2026: 国办发明电〔2025〕7号
 *  - 2027: 国办发明电〔2026〕10号
 *
 * The table is intentionally local and static; years outside 2026–2027, and ordinary dates
 * inside those years that are not listed, fall back to Monday–Friday.
 */
object HolidayCalendar {
    val coverage = "2026–2027 年"
    private val SUPPORTED_YEARS = 2026..2027

    /** Every day in an official holiday break, including weekend days inside that break. */
    private val HOLIDAYS: Set<String> = setOf(
        // 2026 元旦
        "2026-01-01", "2026-01-02", "2026-01-03",
        // 2026 春节
        "2026-02-15", "2026-02-16", "2026-02-17", "2026-02-18", "2026-02-19",
        "2026-02-20", "2026-02-21", "2026-02-22", "2026-02-23",
        // 2026 清明
        "2026-04-04", "2026-04-05", "2026-04-06",
        // 2026 劳动节
        "2026-05-01", "2026-05-02", "2026-05-03", "2026-05-04", "2026-05-05",
        // 2026 端午
        "2026-06-19", "2026-06-20", "2026-06-21",
        // 2026 中秋
        "2026-09-25", "2026-09-26", "2026-09-27",
        // 2026 国庆
        "2026-10-01", "2026-10-02", "2026-10-03", "2026-10-04", "2026-10-05",
        "2026-10-06", "2026-10-07",

        // 2027 元旦
        "2027-01-01", "2027-01-02", "2027-01-03",
        // 2027 春节
        "2027-02-05", "2027-02-06", "2027-02-07", "2027-02-08", "2027-02-09",
        "2027-02-10", "2027-02-11", "2027-02-12", "2027-02-13",
        // 2027 清明
        "2027-04-03", "2027-04-04", "2027-04-05",
        // 2027 劳动节
        "2027-05-01", "2027-05-02", "2027-05-03", "2027-05-04", "2027-05-05",
        // 2027 端午
        "2027-06-09",
        // 2027 中秋
        "2027-09-15",
        // 2027 国庆
        "2027-10-01", "2027-10-02", "2027-10-03", "2027-10-04", "2027-10-05",
        "2027-10-06", "2027-10-07",
    )

    /** Weekend days that the State Council turns into workdays. */
    private val MAKEUP_WORKDAYS: Set<String> = setOf(
        "2026-01-04",
        "2026-02-14", "2026-02-28",
        "2026-05-09",
        "2026-09-20", "2026-10-10",

        "2027-01-31", "2027-02-14",
        "2027-05-08",
        "2027-09-26", "2027-10-09",
    )

    fun isTomorrowWorkday(prefs: AppPrefs): Boolean =
        isWorkday(prefs, LocalDate.now().plusDays(1))

    fun isWorkday(prefs: AppPrefs, date: LocalDate): Boolean =
        when (prefs.tomorrowOverride) {
            TomorrowOverride.FORCE_WORKDAY -> true
            TomorrowOverride.FORCE_RESTDAY -> false
            TomorrowOverride.AUTO -> isWorkday(date)
        }

    /**
     * Explicit make-up days win, then explicit holidays, then the normal weekday rule.
     * Uncovered years automatically use the weekday rule as required.
     */
    fun isWorkday(date: LocalDate): Boolean {
        if (date.year !in SUPPORTED_YEARS) return isWeekday(date)
        val key = date.toString()
        if (key in MAKEUP_WORKDAYS) return true
        if (key in HOLIDAYS) return false
        return isWeekday(date)
    }

    private fun isWeekday(date: LocalDate): Boolean =
        date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY
}
