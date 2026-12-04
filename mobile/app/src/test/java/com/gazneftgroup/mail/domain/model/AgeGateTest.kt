package com.gazneftgroup.mail.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class AgeGateTest {

    private val today = LocalDate.of(2026, 11, 24)

    @Test
    fun `adults pass`() {
        assertEquals(AgeBand.ADULT_18_PLUS, AgeGate.bandFor(LocalDate.of(2000, 1, 1), today))
        assertEquals(26, AgeGate.ageOn(LocalDate.of(2000, 1, 1), today))
    }

    @Test
    fun `exactly 18 is an adult, one day shy is a teen`() {
        assertEquals(AgeBand.ADULT_18_PLUS, AgeGate.bandFor(LocalDate.of(2008, 11, 24), today))
        assertEquals(AgeBand.TEEN_13_17, AgeGate.bandFor(LocalDate.of(2008, 11, 25), today))
    }

    @Test
    fun `exactly 13 is a teen, one day shy is blocked`() {
        assertEquals(AgeBand.TEEN_13_17, AgeGate.bandFor(LocalDate.of(2013, 11, 24), today))
        assertEquals(AgeBand.UNDER_13, AgeGate.bandFor(LocalDate.of(2013, 11, 25), today))
    }

    @Test
    fun `young children are blocked`() {
        assertEquals(AgeBand.UNDER_13, AgeGate.bandFor(LocalDate.of(2020, 5, 5), today))
    }

    @Test
    fun `future birthdays are blocked, not crashed on`() {
        assertEquals(0, AgeGate.ageOn(LocalDate.of(2027, 1, 1), today))
        assertEquals(AgeBand.UNDER_13, AgeGate.bandFor(LocalDate.of(2027, 1, 1), today))
    }

    @Test
    fun `leap-day birthdays resolve`() {
        assertEquals(AgeBand.ADULT_18_PLUS, AgeGate.bandFor(LocalDate.of(2008, 2, 29), today))
        assertEquals(AgeBand.TEEN_13_17, AgeGate.bandFor(LocalDate.of(2012, 2, 29), today))
    }

    @Test
    fun `wire values round-trip`() {
        AgeBand.entries.forEach { band ->
            assertEquals(band, AgeBand.fromWire(band.wire))
        }
        assertEquals(null, AgeBand.fromWire("grandparent"))
        assertEquals(null, AgeBand.fromWire(null))
    }
}
