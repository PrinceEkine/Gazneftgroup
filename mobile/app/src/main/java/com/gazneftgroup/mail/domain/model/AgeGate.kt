package com.gazneftgroup.mail.domain.model

import java.time.LocalDate
import java.time.Period

/** Age gate bands. Only the birth year is ever stored, never the full date of birth. */
enum class AgeBand(val wire: String) {
    UNDER_13("under13"),
    TEEN_13_17("teen"),
    ADULT_18_PLUS("adult");

    companion object {
        fun fromWire(value: String?): AgeBand? = entries.firstOrNull { it.wire == value }
    }
}

object AgeGate {

    /** Whole years old on [today]. Future birthdays count as 0. */
    fun ageOn(birthDate: LocalDate, today: LocalDate): Int {
        if (birthDate.isAfter(today)) return 0
        return Period.between(birthDate, today).years
    }

    fun bandFor(birthDate: LocalDate, today: LocalDate = LocalDate.now()): AgeBand {
        val age = ageOn(birthDate, today)
        return when {
            age < 13 -> AgeBand.UNDER_13
            age < 18 -> AgeBand.TEEN_13_17
            else -> AgeBand.ADULT_18_PLUS
        }
    }
}

sealed interface AgeGateState {
    data object Unknown : AgeGateState
    data object NeedsAge : AgeGateState
    data object Verified : AgeGateState
    data object Blocked : AgeGateState
}
