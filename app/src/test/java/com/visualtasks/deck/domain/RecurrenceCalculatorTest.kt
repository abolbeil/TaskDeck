package com.visualtasks.deck.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class RecurrenceCalculatorTest {

    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test
    fun none_hasNoNextOccurrence() {
        assertNull(RecurrenceCalculator.nextOccurrence(d(2025, 3, 10), RecurrenceType.NONE))
        assertNull(RecurrenceCalculator.nextOccurrenceAfter(d(2025, 3, 10), d(2025, 3, 10), RecurrenceType.NONE))
    }

    @Test
    fun daily_weekly_custom_basicSteps() {
        assertEquals(d(2025, 3, 11), RecurrenceCalculator.nextOccurrence(d(2025, 3, 10), RecurrenceType.DAILY))
        assertEquals(d(2025, 3, 17), RecurrenceCalculator.nextOccurrence(d(2025, 3, 10), RecurrenceType.WEEKLY))
        assertEquals(d(2025, 3, 20), RecurrenceCalculator.nextOccurrence(d(2025, 3, 10), RecurrenceType.CUSTOM_DAYS, interval = 10))
    }

    @Test
    fun daily_crossesYearBoundary() {
        assertEquals(d(2026, 1, 1), RecurrenceCalculator.nextOccurrence(d(2025, 12, 31), RecurrenceType.DAILY))
    }

    @Test
    fun customDays_intervalIsClamped() {
        assertEquals(d(2025, 3, 11), RecurrenceCalculator.nextOccurrence(d(2025, 3, 10), RecurrenceType.CUSTOM_DAYS, interval = 0))
        assertEquals(d(2025, 3, 11), RecurrenceCalculator.nextOccurrence(d(2025, 3, 10), RecurrenceType.CUSTOM_DAYS, interval = -50))
        assertEquals(
            d(2025, 3, 10).plusDays(365),
            RecurrenceCalculator.nextOccurrence(d(2025, 3, 10), RecurrenceType.CUSTOM_DAYS, interval = 10_000),
        )
    }

    @Test
    fun monthly_jan31_clampsToFeb28_inCommonYear() {
        assertEquals(d(2025, 2, 28), RecurrenceCalculator.nextOccurrence(d(2025, 1, 31), RecurrenceType.MONTHLY, anchorDay = 31))
    }

    @Test
    fun monthly_jan31_clampsToFeb29_inLeapYear() {
        assertEquals(d(2024, 2, 29), RecurrenceCalculator.nextOccurrence(d(2024, 1, 31), RecurrenceType.MONTHLY, anchorDay = 31))
    }

    @Test
    fun monthly_anchorRestoresEndOfMonthAfterShortMonth() {
        // Feb 28 (clamped from Jan 31) must return to Mar 31, not drift to Mar 28.
        assertEquals(d(2025, 3, 31), RecurrenceCalculator.nextOccurrence(d(2025, 2, 28), RecurrenceType.MONTHLY, anchorDay = 31))
        assertEquals(d(2025, 4, 30), RecurrenceCalculator.nextOccurrence(d(2025, 3, 31), RecurrenceType.MONTHLY, anchorDay = 31))
        assertEquals(d(2025, 5, 31), RecurrenceCalculator.nextOccurrence(d(2025, 4, 30), RecurrenceType.MONTHLY, anchorDay = 31))
    }

    @Test
    fun monthly_fullYearChainFrom31st() {
        var date = d(2025, 1, 31)
        val expected = listOf(
            d(2025, 2, 28), d(2025, 3, 31), d(2025, 4, 30), d(2025, 5, 31), d(2025, 6, 30), d(2025, 7, 31),
            d(2025, 8, 31), d(2025, 9, 30), d(2025, 10, 31), d(2025, 11, 30), d(2025, 12, 31), d(2026, 1, 31),
        )
        for (e in expected) {
            date = RecurrenceCalculator.nextOccurrence(date, RecurrenceType.MONTHLY, anchorDay = 31)!!
            assertEquals(e, date)
        }
    }

    @Test
    fun monthly_30th_inFebruaryThenBack() {
        assertEquals(d(2025, 2, 28), RecurrenceCalculator.nextOccurrence(d(2025, 1, 30), RecurrenceType.MONTHLY, anchorDay = 30))
        assertEquals(d(2025, 3, 30), RecurrenceCalculator.nextOccurrence(d(2025, 2, 28), RecurrenceType.MONTHLY, anchorDay = 30))
    }

    @Test
    fun monthly_decemberRollsIntoNextYear() {
        assertEquals(d(2026, 1, 15), RecurrenceCalculator.nextOccurrence(d(2025, 12, 15), RecurrenceType.MONTHLY, anchorDay = 15))
    }

    @Test
    fun monthly_defaultAnchorIsCurrentDay() {
        assertEquals(d(2025, 2, 28), RecurrenceCalculator.nextOccurrence(d(2025, 1, 31), RecurrenceType.MONTHLY))
    }

    @Test
    fun yearly_leapDay_clampsAndReturns() {
        assertEquals(d(2025, 2, 28), RecurrenceCalculator.nextOccurrence(d(2024, 2, 29), RecurrenceType.YEARLY, anchorDay = 29))
        assertEquals(d(2026, 2, 28), RecurrenceCalculator.nextOccurrence(d(2025, 2, 28), RecurrenceType.YEARLY, anchorDay = 29))
        assertEquals(d(2027, 2, 28), RecurrenceCalculator.nextOccurrence(d(2026, 2, 28), RecurrenceType.YEARLY, anchorDay = 29))
        assertEquals(d(2028, 2, 29), RecurrenceCalculator.nextOccurrence(d(2027, 2, 28), RecurrenceType.YEARLY, anchorDay = 29))
    }

    @Test
    fun yearly_centuryNonLeapYear() {
        // 2100 is not a leap year.
        assertEquals(d(2100, 2, 28), RecurrenceCalculator.nextOccurrence(d(2099, 2, 28), RecurrenceType.YEARLY, anchorDay = 29))
    }

    @Test
    fun nextOccurrenceAfter_catchesUpPastToday() {
        val today = d(2025, 3, 10)
        // Daily task overdue by 5 days -> tomorrow.
        assertEquals(d(2025, 3, 11), RecurrenceCalculator.nextOccurrenceAfter(d(2025, 3, 5), today, RecurrenceType.DAILY))
        // Weekly task overdue by 2 weeks + 1 day keeps its weekday.
        assertEquals(d(2025, 3, 15), RecurrenceCalculator.nextOccurrenceAfter(d(2025, 2, 22), today, RecurrenceType.WEEKLY))
        // Monthly bill due last month on the 31st -> this month's clamped end, if still ahead.
        assertEquals(d(2025, 3, 31), RecurrenceCalculator.nextOccurrenceAfter(d(2025, 1, 31), today, RecurrenceType.MONTHLY, anchorDay = 31))
    }

    @Test
    fun nextOccurrenceAfter_completedEarly_advancesFromDueDate() {
        // Completing a future occurrence early moves to the one after it.
        val today = d(2025, 3, 1)
        assertEquals(d(2025, 4, 15), RecurrenceCalculator.nextOccurrenceAfter(d(2025, 3, 15), today, RecurrenceType.MONTHLY, anchorDay = 15))
    }

    @Test
    fun nextOccurrenceAfter_completedOnDueDay() {
        val today = d(2025, 3, 10)
        assertEquals(d(2025, 3, 11), RecurrenceCalculator.nextOccurrenceAfter(today, today, RecurrenceType.DAILY))
        assertEquals(d(2025, 3, 13), RecurrenceCalculator.nextOccurrenceAfter(today, today, RecurrenceType.CUSTOM_DAYS, interval = 3))
    }
}
