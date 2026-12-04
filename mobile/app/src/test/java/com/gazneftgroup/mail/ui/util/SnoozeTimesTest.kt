package com.gazneftgroup.mail.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class SnoozeTimesTest {

    private val zone = ZoneId.of("UTC")

    private fun wednesday(): ZonedDateTime =
        ZonedDateTime.ofInstant(Instant.parse("2026-11-25T10:00:00Z"), zone)

    @Test
    fun `later today is 6pm`() {
        assertEquals(
            Instant.parse("2026-11-25T18:00:00Z").toEpochMilli(),
            SnoozeTimes.laterToday(wednesday()),
        )
    }

    @Test
    fun `later today rolls forward past 6pm`() {
        val evening = ZonedDateTime.ofInstant(Instant.parse("2026-11-25T20:00:00Z"), zone)
        assertEquals(
            Instant.parse("2026-11-25T23:00:00Z").toEpochMilli(),
            SnoozeTimes.laterToday(evening),
        )
    }

    @Test
    fun `tomorrow keeps the time`() {
        assertEquals(
            Instant.parse("2026-11-26T10:00:00Z").toEpochMilli(),
            SnoozeTimes.tomorrow(wednesday()),
        )
    }

    @Test
    fun `this weekend is saturday 10am`() {
        assertEquals(
            Instant.parse("2026-11-28T10:00:00Z").toEpochMilli(),
            SnoozeTimes.thisWeekend(wednesday()),
        )
    }

    @Test
    fun `this weekend rolls to next saturday once passed`() {
        val saturdayNoon = ZonedDateTime.ofInstant(Instant.parse("2026-11-28T12:00:00Z"), zone)
        assertEquals(
            Instant.parse("2026-12-05T10:00:00Z").toEpochMilli(),
            SnoozeTimes.thisWeekend(saturdayNoon),
        )
    }

    @Test
    fun `next week is monday 8am`() {
        assertEquals(
            Instant.parse("2026-11-30T08:00:00Z").toEpochMilli(),
            SnoozeTimes.nextWeek(wednesday()),
        )
    }

    @Test
    fun `next week rolls to the following monday once passed`() {
        val mondayNoon = ZonedDateTime.ofInstant(Instant.parse("2026-11-30T12:00:00Z"), zone)
        assertEquals(
            Instant.parse("2026-12-07T08:00:00Z").toEpochMilli(),
            SnoozeTimes.nextWeek(mondayNoon),
        )
    }

    @Test
    fun `every option lands in the future`() {
        val saturdayNight = ZonedDateTime.ofInstant(Instant.parse("2026-11-28T23:30:00Z"), zone)
            .toInstant().toEpochMilli()
        SnoozeTimes.options(saturdayNight, zone).forEach { option ->
            assertTrue("${option.label} is in the past", option.until > saturdayNight)
        }
        assertEquals(4, SnoozeTimes.options(saturdayNight, zone).size)
    }
}
