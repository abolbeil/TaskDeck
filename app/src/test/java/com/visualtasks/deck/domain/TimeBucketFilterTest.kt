package com.visualtasks.deck.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale

class TimeBucketFilterTest {

    private data class T(val id: Long, override val dueDate: LocalDate, override val isCompleted: Boolean = false) : Schedulable

    private val iso: WeekFields = WeekFields.ISO // Monday-first
    private val us: WeekFields = WeekFields.of(Locale.US) // Sunday-first
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    private fun ids(tasks: List<T>, bucket: TimeBucket, today: LocalDate, wf: WeekFields = iso) =
        TimeBucketFilter.filter(tasks, bucket, today, wf) { it.id }.map { it.id }

    @Test
    fun today_includesDueTodayAndOverdue_excludesFutureAndCompleted() {
        val today = d(2025, 3, 12)
        val tasks = listOf(
            T(1, today),
            T(2, today.minusDays(1)),
            T(3, today.minusDays(40)),
            T(4, today.plusDays(1)),
            T(5, today, isCompleted = true),
            T(6, today.minusDays(2), isCompleted = true),
        )
        assertEquals(listOf(3L, 2L, 1L), ids(tasks, TimeBucket.TODAY, today))
        assertTrue(TimeBucketFilter.isOverdue(tasks[1], today))
        assertFalse(TimeBucketFilter.isOverdue(tasks[0], today))
        assertFalse(TimeBucketFilter.isOverdue(tasks[5], today))
    }

    @Test
    fun week_isoMondayFirst_runsTodayThroughSunday_excludingOverdue() {
        val wednesday = d(2025, 3, 12)
        assertEquals(DayOfWeek.WEDNESDAY, wednesday.dayOfWeek)
        assertEquals(d(2025, 3, 16), TimeBucketFilter.endOfWeek(wednesday, iso))
        val tasks = listOf(
            T(1, wednesday.minusDays(1)), // overdue -> excluded
            T(2, wednesday),
            T(3, d(2025, 3, 16)), // Sunday -> included
            T(4, d(2025, 3, 17)), // next Monday -> excluded
        )
        assertEquals(listOf(2L, 3L), ids(tasks, TimeBucket.THIS_WEEK, wednesday))
    }

    @Test
    fun week_usSundayFirst_endsSaturday() {
        val wednesday = d(2025, 3, 12)
        assertEquals(d(2025, 3, 15), TimeBucketFilter.endOfWeek(wednesday, us))
        val tasks = listOf(T(1, d(2025, 3, 15)), T(2, d(2025, 3, 16)))
        assertEquals(listOf(1L), ids(tasks, TimeBucket.THIS_WEEK, wednesday, us))
    }

    @Test
    fun week_onLastDayOfWeek_containsOnlyToday() {
        val sunday = d(2025, 3, 16)
        assertEquals(sunday, TimeBucketFilter.endOfWeek(sunday, iso))
        val tasks = listOf(T(1, sunday), T(2, sunday.plusDays(1)))
        assertEquals(listOf(1L), ids(tasks, TimeBucket.THIS_WEEK, sunday))
    }

    @Test
    fun week_spanningMonthAndYearBoundary() {
        val tue = d(2024, 12, 31) // Tuesday
        assertEquals(d(2025, 1, 5), TimeBucketFilter.endOfWeek(tue, iso))
        val tasks = listOf(T(1, d(2025, 1, 3)), T(2, d(2025, 1, 6)))
        assertEquals(listOf(1L), ids(tasks, TimeBucket.THIS_WEEK, tue))
    }

    @Test
    fun month_usesCalendarYearMonth() {
        val today = d(2025, 3, 12)
        val tasks = listOf(
            T(1, d(2025, 3, 1)), // earlier this month (overdue) - still same YearMonth
            T(2, d(2025, 3, 31)),
            T(3, d(2025, 4, 1)),
            T(4, d(2024, 3, 20)), // same month, previous year -> excluded
        )
        assertEquals(listOf(1L, 2L), ids(tasks, TimeBucket.THIS_MONTH, today))
        assertEquals(listOf(3L), ids(tasks, TimeBucket.NEXT_MONTH, today))
    }

    @Test
    fun nextMonth_decemberRollsIntoJanuary() {
        val today = d(2025, 12, 20)
        val tasks = listOf(T(1, d(2026, 1, 1)), T(2, d(2026, 1, 31)), T(3, d(2026, 2, 1)), T(4, d(2025, 12, 31)))
        assertEquals(listOf(1L, 2L), ids(tasks, TimeBucket.NEXT_MONTH, today))
        assertEquals(listOf(4L), ids(tasks, TimeBucket.THIS_MONTH, today))
    }

    @Test
    fun leapYear_februaryBuckets() {
        val today = d(2024, 2, 29)
        val tasks = listOf(T(1, d(2024, 2, 29)), T(2, d(2024, 3, 31)), T(3, d(2024, 3, 1)))
        assertEquals(listOf(1L), ids(tasks, TimeBucket.TODAY, today))
        assertEquals(listOf(1L), ids(tasks, TimeBucket.THIS_MONTH, today))
        assertEquals(listOf(3L, 2L), ids(tasks, TimeBucket.NEXT_MONTH, today))
        // Thursday Feb 29 2024 -> ISO week ends Sunday Mar 3.
        assertEquals(listOf(1L, 3L), ids(tasks, TimeBucket.THIS_WEEK, today))
    }

    @Test
    fun lastDayOfMonth_nextMonthIsFollowingMonth() {
        val today = d(2025, 1, 31)
        val tasks = listOf(T(1, d(2025, 2, 28)), T(2, d(2025, 3, 1)))
        assertEquals(listOf(1L), ids(tasks, TimeBucket.NEXT_MONTH, today))
    }

    @Test
    fun ordering_isByDueDateThenId() {
        val today = d(2025, 3, 12)
        val tasks = listOf(T(9, today), T(3, today), T(5, today.minusDays(3)))
        assertEquals(listOf(5L, 3L, 9L), ids(tasks, TimeBucket.TODAY, today))
    }

    @Test
    fun groupAll_returnsEveryBucket() {
        val today = d(2025, 3, 12)
        val groups = TimeBucketFilter.groupAll(listOf(T(1, today)), today, iso) { it.id }
        assertEquals(TimeBucket.entries.toSet(), groups.keys)
        assertEquals(1, groups.getValue(TimeBucket.TODAY).size)
        assertEquals(1, groups.getValue(TimeBucket.THIS_WEEK).size)
        assertEquals(1, groups.getValue(TimeBucket.THIS_MONTH).size)
        assertEquals(0, groups.getValue(TimeBucket.NEXT_MONTH).size)
    }

    @Test
    fun bucket_storageKeysRoundTripAndCycle() {
        TimeBucket.entries.forEach { assertEquals(it, TimeBucket.fromStorageKey(it.storageKey)) }
        assertEquals(TimeBucket.TODAY, TimeBucket.fromStorageKey("garbage"))
        assertEquals(TimeBucket.TODAY, TimeBucket.fromStorageKey(null))
        assertEquals(TimeBucket.THIS_WEEK, TimeBucket.TODAY.next())
        assertEquals(TimeBucket.TODAY, TimeBucket.NEXT_MONTH.next())
    }
}
