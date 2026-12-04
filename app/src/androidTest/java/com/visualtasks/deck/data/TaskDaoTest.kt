package com.visualtasks.deck.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.visualtasks.deck.domain.RecurrenceType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class TaskDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: TaskDao
    private val now = 1_700_000_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        dao = db.taskDao()
    }

    @After
    fun tearDown() = db.close()

    private fun task(
        title: String,
        due: LocalDate,
        recurrence: RecurrenceType = RecurrenceType.NONE,
        interval: Int = 1,
    ) = TaskEntity(
        title = title,
        dueEpochDay = due.toEpochDay(),
        recurrence = recurrence,
        recurrenceInterval = interval,
        anchorDay = due.dayOfMonth,
        createdAtMillis = now,
        updatedAtMillis = now,
    )

    @Test
    fun insertAndRead_persistsAllFields() = runTest {
        val due = LocalDate.of(2025, 3, 12)
        val id = dao.insert(task("Gas cylinder", due, RecurrenceType.CUSTOM_DAYS, interval = 45).copy(note = "Call vendor", iconKey = "gas"))
        val loaded = dao.getById(id)!!
        assertEquals("Gas cylinder", loaded.title)
        assertEquals("Call vendor", loaded.note)
        assertEquals("gas", loaded.iconKey)
        assertEquals(due, loaded.dueDate)
        assertEquals(RecurrenceType.CUSTOM_DAYS, loaded.recurrence)
        assertEquals(45, loaded.recurrenceInterval)
        assertFalse(loaded.isCompleted)
    }

    @Test
    fun observeActive_isOrderedByDueDate_andHidesCompleted() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        dao.insert(task("later", today.plusDays(3)))
        dao.insert(task("sooner", today))
        val doneId = dao.insert(task("done", today.minusDays(1)))
        dao.completeTask(doneId, today, now)
        assertEquals(listOf("sooner", "later"), dao.observeActive().first().map { it.title })
    }

    @Test
    fun completeOneOff_marksCompleted_andWritesHistory() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        val id = dao.insert(task("Water bill", today))
        val result = dao.completeTask(id, today, now)!!
        assertFalse(result.wasRecurring)
        val loaded = dao.getById(id)!!
        assertTrue(loaded.isCompleted)
        assertEquals(now, loaded.completedAtMillis)
        val history = dao.getHistoryForTask(id)
        assertEquals(1, history.size)
        assertEquals(today.toEpochDay(), history.single().occurrenceEpochDay)
        assertNull(history.single().nextEpochDay)
    }

    @Test
    fun completeRecurringMonthly_atomicallyAdvancesWithMonthEndClamp() = runTest {
        val jan31 = LocalDate.of(2025, 1, 31)
        val id = dao.insert(task("Rent", jan31, RecurrenceType.MONTHLY))
        val result = dao.completeTask(id, today = jan31, nowMillis = now)!!
        assertTrue(result.wasRecurring)
        val afterFirst = dao.getById(id)!!
        assertFalse(afterFirst.isCompleted)
        assertEquals(LocalDate.of(2025, 2, 28), afterFirst.dueDate)

        // Next completion returns to the 31st thanks to the stored anchor day.
        dao.completeTask(id, today = LocalDate.of(2025, 2, 28), nowMillis = now + 1)
        assertEquals(LocalDate.of(2025, 3, 31), dao.getById(id)!!.dueDate)
        assertEquals(2, dao.getHistoryForTask(id).size)
    }

    @Test
    fun completeRecurring_leapYear() = runTest {
        val jan31 = LocalDate.of(2024, 1, 31)
        val id = dao.insert(task("Filter", jan31, RecurrenceType.MONTHLY))
        dao.completeTask(id, jan31, now)
        assertEquals(LocalDate.of(2024, 2, 29), dao.getById(id)!!.dueDate)
    }

    @Test
    fun completeOverdueDaily_catchesUpToTomorrow() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        val id = dao.insert(task("Medicine", today.minusDays(4), RecurrenceType.DAILY))
        dao.completeTask(id, today, now)
        assertEquals(today.plusDays(1), dao.getById(id)!!.dueDate)
    }

    @Test
    fun staleTap_withOldExpectedDue_isIgnored() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        val id = dao.insert(task("Groceries", today, RecurrenceType.WEEKLY))
        assertNotNull(dao.completeTask(id, today, now, expectedDueEpochDay = today.toEpochDay()))
        // Second tap still carrying the old occurrence must not advance again.
        assertNull(dao.completeTask(id, today, now, expectedDueEpochDay = today.toEpochDay()))
        assertEquals(today.plusWeeks(1), dao.getById(id)!!.dueDate)
        assertEquals(1, dao.getHistoryForTask(id).size)
    }

    @Test
    fun completingCompletedOrMissingTask_returnsNull() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        val id = dao.insert(task("Once", today))
        assertNotNull(dao.completeTask(id, today, now))
        assertNull(dao.completeTask(id, today, now))
        assertNull(dao.completeTask(9999, today, now))
        assertEquals(1, dao.historyCount())
    }

    @Test
    fun undo_restoresPreviousStateAndRemovesHistory() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        val recurringId = dao.insert(task("Vehicle", today, RecurrenceType.YEARLY))
        val oneOffId = dao.insert(task("Once", today))

        val r1 = dao.completeTask(recurringId, today, now)!!
        val r2 = dao.completeTask(oneOffId, today, now)!!
        assertTrue(dao.undoCompletion(r1, now + 5))
        assertTrue(dao.undoCompletion(r2, now + 5))

        assertEquals(today, dao.getById(recurringId)!!.dueDate)
        assertFalse(dao.getById(oneOffId)!!.isCompleted)
        assertNull(dao.getById(oneOffId)!!.completedAtMillis)
        assertEquals(0, dao.historyCount())
    }

    @Test
    fun deleteTask_cascadesHistory() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        val id = dao.insert(task("Rent", today, RecurrenceType.MONTHLY))
        dao.completeTask(id, today, now)
        dao.delete(dao.getById(id)!!)
        assertEquals(0, dao.historyCount())
    }

    @Test
    fun reschedule_updatesDueAndAnchor() = runTest {
        val id = dao.insert(task("Rent", LocalDate.of(2025, 3, 5), RecurrenceType.MONTHLY))
        val newDate = LocalDate.of(2025, 3, 31)
        assertEquals(1, dao.reschedule(id, newDate.toEpochDay(), newDate.dayOfMonth, now))
        val t = dao.getById(id)!!
        assertEquals(newDate, t.dueDate)
        assertEquals(31, t.anchorDay)
    }

    @Test
    fun maliciousLookingTitle_isStoredLiterally_parameterBinding() = runTest {
        val title = "x'); DROP TABLE tasks; --"
        val id = dao.insert(task(title, LocalDate.of(2025, 3, 12)))
        assertEquals(title, dao.getById(id)!!.title)
        assertEquals(1, dao.getActive().size)
    }

    @Test
    fun referencedImageNames_includesImagesAndThumbs() = runTest {
        dao.insert(task("A", LocalDate.of(2025, 3, 12)).copy(imageName = "a.jpg", thumbName = "a_t.jpg"))
        dao.insert(task("B", LocalDate.of(2025, 3, 12)))
        assertEquals(setOf("a.jpg", "a_t.jpg"), dao.getReferencedImageNames().toSet())
    }

    @Test
    fun archive_andRestore() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        val id = dao.insert(task("Old filter", today.minusDays(5)))
        assertEquals(1, dao.setArchived(id, archived = true, archivedAt = now, now = now))
        val archived = dao.getById(id)!!
        assertTrue(archived.isArchived)
        assertEquals(now, archived.archivedAtMillis)
        dao.setArchived(id, archived = false, archivedAt = null, now = now)
        assertFalse(dao.getById(id)!!.isArchived)
    }

    @Test
    fun rescheduleUnarchives() = runTest {
        val id = dao.insert(task("Rent", LocalDate.of(2025, 3, 5)))
        dao.setArchived(id, archived = true, archivedAt = now, now = now)
        dao.reschedule(id, LocalDate.of(2025, 3, 20).toEpochDay(), 20, now)
        assertFalse(dao.getById(id)!!.isArchived)
    }

    @Test
    fun rescheduleUndo_restoresDueAnchorAndArchiveState() = runTest {
        // Month-end anchored task, archived: undo must bring back day-31 anchor and archive flag.
        val due = LocalDate.of(2025, 1, 31)
        val id = dao.insert(task("Rent", due, RecurrenceType.MONTHLY))
        dao.setArchived(id, archived = true, archivedAt = now, now = now)
        val snapshot = dao.rescheduleWithSnapshot(id, LocalDate.of(2025, 2, 10), now)!!
        assertEquals(10, dao.getById(id)!!.anchorDay)
        assertFalse(dao.getById(id)!!.isArchived)
        assertEquals(1, dao.restoreSchedule(snapshot.taskId, snapshot.dueEpochDay, snapshot.anchorDay, snapshot.isArchived, snapshot.archivedAt, now))
        val restored = dao.getById(id)!!
        assertEquals(due, restored.dueDate)
        assertEquals(31, restored.anchorDay)
        assertTrue(restored.isArchived)
        assertEquals(now, restored.archivedAtMillis)
    }

    @Test
    fun skipOccurrence_advancesWithoutHistory_andCanBeUndone() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        val due = today.minusDays(3)
        val id = dao.insert(task("Medicine", due, RecurrenceType.WEEKLY))
        assertEquals(due.toEpochDay(), dao.skipOccurrence(id, today, now, expectedDueEpochDay = due.toEpochDay()))
        assertEquals(due.plusWeeks(1), dao.getById(id)!!.dueDate)
        assertEquals(0, dao.historyCount())
        // Stale second skip is ignored.
        assertNull(dao.skipOccurrence(id, today, now, expectedDueEpochDay = due.toEpochDay()))
        dao.restoreDue(id, due.toEpochDay(), now)
        assertEquals(due, dao.getById(id)!!.dueDate)
    }

    @Test
    fun skipOccurrence_notAllowedForOneOff() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        val id = dao.insert(task("Once", today))
        assertNull(dao.skipOccurrence(id, today, now))
    }

    @Test
    fun completedOccurrences_areQueryableByDateForTheCalendar() = runTest {
        val today = LocalDate.of(2025, 3, 12)
        val oneOff = dao.insert(task("Water bill", today))
        val monthly = dao.insert(task("Rent", today.minusDays(2), RecurrenceType.MONTHLY))
        dao.completeTask(oneOff, today, now)
        dao.completeTask(monthly, today, now)
        val done = dao.observeCompletedBetween(today.minusDays(10).toEpochDay(), today.plusDays(10).toEpochDay()).first()
        assertEquals(listOf("Rent", "Water bill"), done.map { it.title })
        assertEquals(today.minusDays(2).toEpochDay(), done.first().occurrenceEpochDay)
    }
}
