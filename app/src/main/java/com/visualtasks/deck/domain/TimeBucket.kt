package com.visualtasks.deck.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

/**
 * Deck sections, in tab order. The widget cycles through every section except [ARCHIVED].
 */
enum class TimeBucket(val storageKey: String) {
    OVERDUE("overdue"),
    TODAY("today"),
    TOMORROW("tomorrow"),
    THIS_WEEK("week"),
    NEXT_WEEK("next_week"),
    THIS_MONTH("month"),
    NEXT_MONTH("next_month"),
    LATER("later"),
    ARCHIVED("archived");

    /** Next section in the widget's timeframe cycle (archived cards are never shown on the widget). */
    fun nextForWidget(): TimeBucket = WIDGET_CYCLE[(WIDGET_CYCLE.indexOf(this) + 1).mod(WIDGET_CYCLE.size)]

    companion object {
        /** Widget cycle starts at Today and ends with Overdue. */
        val WIDGET_CYCLE: List<TimeBucket> = listOf(TODAY, TOMORROW, THIS_WEEK, NEXT_WEEK, THIS_MONTH, NEXT_MONTH, LATER, OVERDUE)

        fun fromStorageKey(key: String?): TimeBucket =
            entries.firstOrNull { it.storageKey == key } ?: TODAY

        /** Widget-safe variant: never returns [ARCHIVED]. */
        fun fromWidgetKey(key: String?): TimeBucket =
            fromStorageKey(key).takeIf { it != ARCHIVED } ?: TODAY
    }
}

/**
 * Minimal view of a task needed for bucket classification. Kept independent of Room so the
 * calendar logic is pure and unit-testable on the JVM.
 */
interface Schedulable {
    val dueDate: LocalDate
    val isCompleted: Boolean
    val isArchived: Boolean get() = false
}

/**
 * Pure, side-effect free classification relative to a given "today". Completed tasks never match;
 * archived tasks only match [TimeBucket.ARCHIVED].
 *
 * - OVERDUE: due < today.
 * - TODAY: due today + overdue (due < today), overdue items are badged in the UI.
 * - TOMORROW: due == today + 1.
 * - THIS_WEEK: today <= due <= last day of the current locale week (no overdue).
 * - NEXT_WEEK: the 7 days after the end of the current locale week.
 * - THIS_MONTH: YearMonth(due) == YearMonth(today).
 * - NEXT_MONTH: YearMonth(due) == YearMonth(today) + 1.
 * - LATER: due after the end of next month (everything not covered by the date tabs).
 * - ARCHIVED: archived, regardless of date.
 */
object TimeBucketFilter {

    fun endOfWeek(today: LocalDate, weekFields: WeekFields): LocalDate {
        val lastDayOfWeek: DayOfWeek = weekFields.firstDayOfWeek.minus(1)
        return today.with(TemporalAdjusters.nextOrSame(lastDayOfWeek))
    }

    fun isOverdue(task: Schedulable, today: LocalDate): Boolean =
        !task.isCompleted && !task.isArchived && task.dueDate.isBefore(today)

    fun matches(task: Schedulable, bucket: TimeBucket, today: LocalDate, weekFields: WeekFields): Boolean {
        if (task.isCompleted) return false
        if (bucket == TimeBucket.ARCHIVED) return task.isArchived
        if (task.isArchived) return false
        val due = task.dueDate
        val thisMonth = YearMonth.from(today)
        return when (bucket) {
            TimeBucket.OVERDUE -> due.isBefore(today)
            TimeBucket.TODAY -> !due.isAfter(today)
            TimeBucket.TOMORROW -> due == today.plusDays(1)
            TimeBucket.THIS_WEEK -> !due.isBefore(today) && !due.isAfter(endOfWeek(today, weekFields))
            TimeBucket.NEXT_WEEK -> {
                val endOfThisWeek = endOfWeek(today, weekFields)
                due.isAfter(endOfThisWeek) && !due.isAfter(endOfThisWeek.plusWeeks(1))
            }
            TimeBucket.THIS_MONTH -> YearMonth.from(due) == thisMonth
            TimeBucket.NEXT_MONTH -> YearMonth.from(due) == thisMonth.plusMonths(1)
            TimeBucket.LATER -> YearMonth.from(due).isAfter(thisMonth.plusMonths(1))
            TimeBucket.ARCHIVED -> false
        }
    }

    /** Stable ordering by due date, then by [idOf]. */
    fun <T : Schedulable> filter(
        tasks: List<T>,
        bucket: TimeBucket,
        today: LocalDate,
        weekFields: WeekFields,
        idOf: (T) -> Long = { 0L },
    ): List<T> = tasks
        .filter { matches(it, bucket, today, weekFields) }
        .sortedWith(compareBy<T>({ it.dueDate }, { idOf(it) }))

    fun <T : Schedulable> groupAll(
        tasks: List<T>,
        today: LocalDate,
        weekFields: WeekFields,
        idOf: (T) -> Long = { 0L },
    ): Map<TimeBucket, List<T>> =
        TimeBucket.entries.associateWith { filter(tasks, it, today, weekFields, idOf) }
}
