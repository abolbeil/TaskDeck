package com.visualtasks.deck.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.visualtasks.deck.domain.RecurrenceCalculator
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * All SQL is static and parameterised with `:named` bind arguments — no string concatenation.
 */
@Dao
abstract class TaskDao {

    /** All open (not completed) tasks, including archived ones; buckets decide what to show. */
    @Query("SELECT * FROM tasks WHERE is_completed = 0 ORDER BY due_epoch_day ASC, id ASC")
    abstract fun observeActive(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE is_completed = 0 ORDER BY due_epoch_day ASC, id ASC")
    abstract suspend fun getActive(): List<TaskEntity>

    @Query("UPDATE tasks SET is_archived = :archived, archived_at = :archivedAt, updated_at = :now WHERE id = :id AND is_completed = 0")
    abstract suspend fun setArchived(id: Long, archived: Boolean, archivedAt: Long?, now: Long): Int

    /** Moves the due date without touching the month-end anchor (used to undo a skip). */
    @Query("UPDATE tasks SET due_epoch_day = :epochDay, updated_at = :now WHERE id = :id AND is_completed = 0")
    abstract suspend fun restoreDue(id: Long, epochDay: Long, now: Long): Int

    @Query(
        "SELECT * FROM tasks WHERE is_completed = 0 AND due_epoch_day BETWEEN :startEpochDay AND :endEpochDay " +
            "ORDER BY due_epoch_day ASC, id ASC",
    )
    abstract fun observeActiveBetween(startEpochDay: Long, endEpochDay: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    abstract suspend fun getById(id: Long): TaskEntity?

    @Query("SELECT image_name FROM tasks WHERE image_name IS NOT NULL UNION SELECT thumb_name FROM tasks WHERE thumb_name IS NOT NULL")
    abstract suspend fun getReferencedImageNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(task: TaskEntity): Long

    // ---- Backup / restore ----

    @Query("SELECT * FROM tasks ORDER BY id ASC")
    abstract suspend fun getAllTasks(): List<TaskEntity>

    @Query("SELECT * FROM completion_history ORDER BY id ASC")
    abstract suspend fun getAllHistory(): List<CompletionHistoryEntity>

    /** Deletes every task; history rows go with them via `ON DELETE CASCADE`. */
    @Query("DELETE FROM tasks")
    abstract suspend fun deleteAllTasks(): Int

    @Insert
    abstract suspend fun insertAllHistory(entries: List<CompletionHistoryEntity>)

    @Update
    abstract suspend fun update(task: TaskEntity): Int

    @Delete
    abstract suspend fun delete(task: TaskEntity): Int

    @Query("UPDATE tasks SET due_epoch_day = :epochDay, anchor_day = :anchorDay, is_archived = 0, archived_at = NULL, updated_at = :now WHERE id = :id AND is_completed = 0")
    abstract suspend fun reschedule(id: Long, epochDay: Long, anchorDay: Int, now: Long): Int

    @Query("UPDATE tasks SET due_epoch_day = :epochDay, anchor_day = :anchorDay, is_archived = :archived, archived_at = :archivedAt, updated_at = :now WHERE id = :id AND is_completed = 0")
    abstract suspend fun restoreSchedule(id: Long, epochDay: Long, anchorDay: Int, archived: Boolean, archivedAt: Long?, now: Long): Int

    /**
     * Atomically moves a task to [date] (resetting the month-end anchor and un-archiving it) and
     * returns a snapshot of the previous schedule so that Undo restores it exactly.
     */
    @Transaction
    open suspend fun rescheduleWithSnapshot(id: Long, date: LocalDate, nowMillis: Long): ScheduleSnapshot? {
        val task = getById(id) ?: return null
        if (task.isCompleted) return null
        val snapshot = ScheduleSnapshot(
            taskId = id,
            dueEpochDay = task.dueEpochDay,
            anchorDay = task.anchorDay,
            isArchived = task.isArchived,
            archivedAt = task.archivedAtMillis,
        )
        if (reschedule(id, date.toEpochDay(), date.dayOfMonth, nowMillis) == 0) return null
        return snapshot
    }

    @Query("UPDATE tasks SET is_completed = :completed, completed_at = :completedAt, due_epoch_day = :dueEpochDay, updated_at = :now WHERE id = :id")
    abstract suspend fun setCompletionState(id: Long, completed: Boolean, completedAt: Long?, dueEpochDay: Long, now: Long): Int

    @Insert
    abstract suspend fun insertHistory(entry: CompletionHistoryEntity): Long

    @Query("DELETE FROM completion_history WHERE id = :historyId")
    abstract suspend fun deleteHistory(historyId: Long): Int

    @Query("SELECT * FROM completion_history WHERE task_id = :taskId ORDER BY completed_at DESC, id DESC")
    abstract suspend fun getHistoryForTask(taskId: Long): List<CompletionHistoryEntity>

    @Query(
        "SELECT h.id AS historyId, h.task_id AS taskId, h.occurrence_epoch_day AS occurrenceEpochDay, " +
            "h.completed_at AS completedAtMillis, t.title AS title, t.icon_key AS iconKey, t.image_name AS imageName " +
            "FROM completion_history h INNER JOIN tasks t ON t.id = h.task_id " +
            "WHERE h.occurrence_epoch_day BETWEEN :startEpochDay AND :endEpochDay " +
            "ORDER BY h.occurrence_epoch_day ASC, h.completed_at ASC",
    )
    abstract fun observeCompletedBetween(startEpochDay: Long, endEpochDay: Long): Flow<List<CompletedOccurrence>>

    @Query("SELECT COUNT(*) FROM completion_history")
    abstract suspend fun historyCount(): Int

    /**
     * Atomically completes a task:
     * - writes a [CompletionHistoryEntity];
     * - one-off tasks are marked completed;
     * - recurring tasks are advanced to their next occurrence strictly after [today].
     *
     * @param expectedDueEpochDay if non-null, the occurrence the caller displayed; completion is
     * refused when the task has since moved (prevents double-advancing a recurring task).
     * @return null if the task does not exist, is already completed or has moved on
     * (idempotent against double taps from the widget and the app).
     */
    @Transaction
    open suspend fun completeTask(
        id: Long,
        today: LocalDate,
        nowMillis: Long,
        expectedDueEpochDay: Long? = null,
    ): CompletionResult? {
        val task = getById(id) ?: return null
        if (task.isCompleted) return null
        // Stale-tap guard: a second tap on the same (already advanced) occurrence is ignored.
        if (expectedDueEpochDay != null && task.dueEpochDay != expectedDueEpochDay) return null
        val next = RecurrenceCalculator.nextOccurrenceAfter(
            current = task.dueDate,
            today = today,
            type = task.recurrence,
            interval = task.recurrenceInterval,
            anchorDay = task.anchorDay,
        )
        val historyId = insertHistory(
            CompletionHistoryEntity(
                taskId = id,
                occurrenceEpochDay = task.dueEpochDay,
                completedAtMillis = nowMillis,
                nextEpochDay = next?.toEpochDay(),
            ),
        )
        if (next == null) {
            setCompletionState(id, completed = true, completedAt = nowMillis, dueEpochDay = task.dueEpochDay, now = nowMillis)
        } else {
            setCompletionState(id, completed = false, completedAt = null, dueEpochDay = next.toEpochDay(), now = nowMillis)
        }
        return CompletionResult(
            taskId = id,
            historyId = historyId,
            title = task.title,
            previousDueEpochDay = task.dueEpochDay,
            nextDueEpochDay = next?.toEpochDay(),
        )
    }

    /**
     * Skips the current occurrence of a recurring task (no completion is logged) and moves it to
     * the next occurrence strictly after [today].
     * @return the previous due epoch day (for undo), or null if not applicable.
     */
    @Transaction
    open suspend fun skipOccurrence(id: Long, today: LocalDate, nowMillis: Long, expectedDueEpochDay: Long? = null): Long? {
        val task = getById(id) ?: return null
        if (task.isCompleted || task.isArchived || !task.recurrence.isRecurring) return null
        if (expectedDueEpochDay != null && task.dueEpochDay != expectedDueEpochDay) return null
        val next = RecurrenceCalculator.nextOccurrenceAfter(
            current = task.dueDate,
            today = today,
            type = task.recurrence,
            interval = task.recurrenceInterval,
            anchorDay = task.anchorDay,
        ) ?: return null
        restoreDue(id, next.toEpochDay(), nowMillis)
        return task.dueEpochDay
    }

    /** Atomically reverts [completeTask]. Returns false if the task was deleted meanwhile. */
    @Transaction
    open suspend fun undoCompletion(result: CompletionResult, nowMillis: Long): Boolean {
        getById(result.taskId) ?: return false
        deleteHistory(result.historyId)
        setCompletionState(
            id = result.taskId,
            completed = false,
            completedAt = null,
            dueEpochDay = result.previousDueEpochDay,
            now = nowMillis,
        )
        return true
    }
}
