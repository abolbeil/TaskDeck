package com.visualtasks.deck.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

/** The four timeframe buckets shown as tabs in-app and cycled on the widget. */
enum class TimeBucket(val storageKey: String) {
    TODAY("today"),
    THIS_WEEK("week"),
    THIS_MONTH("month"),
    NEXT_MONTH("next_month");

    fun next(): TimeBucket = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromStorageKey(key: String?): TimeBucket =
            entries.firstOrNull { it.storageKey == key } ?: TODAY
    }
}

/**
 * Minimal view of a task needed for bucket classification. Kept independent of Room so the
 * calendar logic is pure and unit-testable on the JVM.
 */
interface Schedulable {
    val dueDate: LocalDate
    val isCompleted: Boolean
}

/**
 * Pure, side-effect free bucket classification relative to a given "today".
 *
 * - TODAY: due today + incomplete overdue (due < today).
 * - THIS_WEEK: today <= due <= last day of the current locale week (no overdue).
 * - THIS_MONTH: YearMonth(due) == YearMonth(today) (overdue from earlier this month included).
 * - NEXT_MONTH: YearMonth(due) == YearMonth(today) + 1.
 */
object TimeBucketFilter {

    fun endOfWeek(today: LocalDate, weekFields: WeekFields): LocalDate {
        val lastDayOfWeek: DayOfWeek = weekFields.firstDayOfWeek.minus(1)
        return today.with(TemporalAdjusters.nextOrSame(lastDayOfWeek))
    }

    fun isOverdue(task: Schedulable, today: LocalDate): Boolean =
        !task.isCompleted && task.dueDate.isBefore(today)

    fun matches(task: Schedulable, bucket: TimeBucket, today: LocalDate, weekFields: WeekFields): Boolean {
        if (task.isCompleted) return false
        val due = task.dueDate
        return when (bucket) {
            TimeBucket.TODAY -> !due.isAfter(today)
            TimeBucket.THIS_WEEK -> !due.isBefore(today) && !due.isAfter(endOfWeek(today, weekFields))
            TimeBucket.THIS_MONTH -> YearMonth.from(due) == YearMonth.from(today)
            TimeBucket.NEXT_MONTH -> YearMonth.from(due) == YearMonth.from(today).plusMonths(1)
        }
    }

    /** Stable ordering: overdue first (oldest first), then by due date, then by [idOf]. */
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
