package com.gazneftgroup.mail.ui.util

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/** Snooze presets. Every option always lands in the future. */
data class SnoozeOption(val label: String, val until: Long)

object SnoozeTimes {

    fun options(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): List<SnoozeOption> {
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zone)
        return listOf(
            SnoozeOption("Later today", laterToday(now)),
            SnoozeOption("Tomorrow", tomorrow(now)),
            SnoozeOption("This weekend", thisWeekend(now)),
            SnoozeOption("Next week", nextWeek(now)),
        )
    }

    /** Today 6pm, or 3 hours from now when 6pm already passed. */
    fun laterToday(now: ZonedDateTime): Long {
        val sixPm = now.toLocalDate().atTime(LocalTime.of(18, 0)).atZone(now.zone)
        val at = if (sixPm.isAfter(now)) sixPm else now.plusHours(3)
        return at.toInstant().toEpochMilli()
    }

    /** Same time tomorrow. */
    fun tomorrow(now: ZonedDateTime): Long =
        now.plusDays(1).toInstant().toEpochMilli()

    /** Upcoming Saturday 10am (next week's when this Saturday passed). */
    fun thisWeekend(now: ZonedDateTime): Long {
        var at = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
            .toLocalDate().atTime(LocalTime.of(10, 0)).atZone(now.zone)
        if (!at.isAfter(now)) at = at.plusWeeks(1)
        return at.toInstant().toEpochMilli()
    }

    /** Upcoming Monday 8am (next week's when this Monday passed). */
    fun nextWeek(now: ZonedDateTime): Long {
        var at = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
            .toLocalDate().atTime(LocalTime.of(8, 0)).atZone(now.zone)
        if (!at.isAfter(now)) at = at.plusWeeks(1)
        return at.toInstant().toEpochMilli()
    }
}
