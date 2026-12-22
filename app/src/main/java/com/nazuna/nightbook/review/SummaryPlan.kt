package com.nazuna.nightbook.review

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class SummaryPlan(
    val stages: Boolean = true,
    val daily: Boolean = true,
    val fixed: Set<LocalTime> = setOf(LocalTime.NOON),
    val intervalHours: Int = 0,
    val days: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val from: LocalTime = LocalTime.MIDNIGHT,
    val until: LocalTime = LocalTime.of(18, 0),
    val dailyAt: LocalTime = LocalTime.of(23, 0),
) {
    fun windows(first: LocalDate, last: LocalDate, zone: ZoneId): List<SummaryWindow> {
        val windows = mutableListOf<SummaryWindow>()
        var date = first
        while (date <= last) {
            val midnight = date.atStartOfDay(zone)
            val nextMidnight = date.plusDays(1).atStartOfDay(zone)
            if (stages && date.dayOfWeek in days) {
                val start = date.atTime(from)
                val endDate = if (until > from) date else date.plusDays(1)
                val end = endDate.atTime(until)
                if (fixed.isNotEmpty()) {
                    val boundaries = fixed.map { time ->
                        (if (time < from) date.plusDays(1) else date).atTime(time)
                    }.filter { it > start && it < end }.sorted()
                    (listOf(start) + boundaries + end).zipWithNext().forEach { (a, b) ->
                        window("FIXED", date, resolve(a, zone), resolve(b, zone),
                            "${a.toLocalTime()}-${b.toLocalTime()}")?.let(windows::add)
                    }
                }
                if (intervalHours in 1..24) {
                    var a = start
                    while (a < end) {
                        val b = minOf(a.plusHours(intervalHours.toLong()), end)
                        window("INTERVAL", date, resolve(a, zone), resolve(b, zone),
                            "${a.toLocalTime()}-${b.toLocalTime()}")?.let(windows::add)
                        a = b
                    }
                }
            }
            if (daily) {
                val start = if (dailyAt == LocalTime.MIDNIGHT) {
                    midnight.toInstant()
                } else {
                    resolve(date.minusDays(1).atTime(dailyAt), zone)
                }
                val end = if (dailyAt == LocalTime.MIDNIGHT) {
                    nextMidnight.toInstant()
                } else {
                    resolve(date.atTime(dailyAt), zone)
                }
                window("DAILY", date, start, end, dailyAt.toString())
                    ?.let(windows::add)
            }
            date = date.plusDays(1)
        }
        return windows.distinctBy { it.coverage }
            .sortedWith(compareBy({ it.end }, { it.kind == "DAILY" }, { it.start }))
    }

    fun next(now: Instant, zone: ZoneId): List<List<SummaryWindow>> {
        val date = now.atZone(zone).toLocalDate()
        return windows(date.minusDays(1), date.plusDays(8), zone)
            .filter { it.end > now }.groupBy { it.end }.values.take(3)
    }

    private fun resolve(time: LocalDateTime, zone: ZoneId): Instant =
        zone.rules.getTransition(time)?.takeIf { it.isGap }?.instant ?: time.atZone(zone).toInstant()

    private fun window(kind: String, date: LocalDate, start: Instant, end: Instant, slot: String) =
        if (end > start) SummaryWindow("$kind/$date/$slot", kind, date, start, end) else null
}

data class SummaryWindow(
    val id: String,
    val kind: String,
    val reportDate: LocalDate,
    val start: Instant,
    val end: Instant,
)

internal data class SummaryCoverage(val date: String, val daily: Boolean, val startMillis: Long, val endMillis: Long)

internal val SummaryWindow.coverage: SummaryCoverage
    get() = SummaryCoverage(reportDate.toString(), kind == "DAILY", start.toEpochMilli(), end.toEpochMilli())
