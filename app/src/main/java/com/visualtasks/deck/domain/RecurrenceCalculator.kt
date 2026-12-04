package com.visualtasks.deck.domain

import java.time.LocalDate

/**
 * Computes the next occurrence of a recurring task.
 *
 * Month-end safety: monthly/yearly recurrences remember the original "anchor" day-of-month so
 * Jan 31 -> Feb 28/29 -> Mar 31 (no permanent drift to the 28th), and Feb 29 yearly ->
 * Feb 28 in common years -> Feb 29 again in the next leap year. Clamping is done by
 * [LocalDate.plusMonths] / [LocalDate.withDayOfMonth] against the real month length.
 */
object RecurrenceCalculator {

    /** Upper bound on catch-up iterations; prevents pathological loops on corrupt data. */
    private const val MAX_CATCH_UP_STEPS = 50_000

    fun clampInterval(interval: Int): Int =
        interval.coerceIn(RecurrenceType.MIN_CUSTOM_INTERVAL, RecurrenceType.MAX_CUSTOM_INTERVAL)

    fun clampAnchorDay(anchorDay: Int): Int = anchorDay.coerceIn(1, 31)

    /**
     * Single step: the occurrence immediately after [current].
     * @return null for [RecurrenceType.NONE].
     */
    fun nextOccurrence(
        current: LocalDate,
        type: RecurrenceType,
        interval: Int = 1,
        anchorDay: Int = current.dayOfMonth,
    ): LocalDate? = when (type) {
        RecurrenceType.NONE -> null
        RecurrenceType.DAILY -> current.plusDays(1)
        RecurrenceType.WEEKLY -> current.plusWeeks(1)
        RecurrenceType.CUSTOM_DAYS -> current.plusDays(clampInterval(interval).toLong())
        RecurrenceType.MONTHLY -> {
            val shifted = current.plusMonths(1) // clamps to month length (Jan 31 -> Feb 28/29)
            shifted.withDayOfMonth(minOf(clampAnchorDay(anchorDay), shifted.lengthOfMonth()))
        }
        RecurrenceType.YEARLY -> {
            val shifted = current.plusYears(1) // Feb 29 -> Feb 28 in common years
            shifted.withDayOfMonth(minOf(clampAnchorDay(anchorDay), shifted.lengthOfMonth()))
        }
    }

    /**
     * The next occurrence that is strictly after [today] (and strictly after [current]).
     * Completing a long-overdue daily task therefore schedules it for tomorrow instead of
     * leaving a trail of already-overdue occurrences.
     */
    fun nextOccurrenceAfter(
        current: LocalDate,
        today: LocalDate,
        type: RecurrenceType,
        interval: Int = 1,
        anchorDay: Int = current.dayOfMonth,
    ): LocalDate? {
        var next = nextOccurrence(current, type, interval, anchorDay) ?: return null
        var steps = 0
        while (!next.isAfter(today) && steps < MAX_CATCH_UP_STEPS) {
            next = nextOccurrence(next, type, interval, anchorDay) ?: return null
            steps++
        }
        return next
    }
}
