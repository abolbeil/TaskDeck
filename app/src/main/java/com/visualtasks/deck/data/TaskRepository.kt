package com.visualtasks.deck.data

import android.net.Uri
import com.visualtasks.deck.domain.IconPreset
import com.visualtasks.deck.domain.RecurrenceCalculator
import com.visualtasks.deck.domain.RecurrenceType
import com.visualtasks.deck.domain.TaskInputSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Clock
import java.time.LocalDate

/** Editor payload. Text is sanitised again in [TaskRepository.saveTask]; never trust the UI. */
data class TaskDraft(
    val id: Long = 0,
    val title: String,
    val note: String = "",
    val iconKey: String? = null,
    /** A freshly picked Photo Picker URI to import (never persisted itself). */
    val newImageUri: Uri? = null,
    val removeImage: Boolean = false,
    val dueDate: LocalDate,
    val recurrence: RecurrenceType = RecurrenceType.NONE,
    val recurrenceInterval: Int = 1,
)

sealed interface SaveResult {
    data class Saved(val id: Long) : SaveResult
    data object InvalidTitle : SaveResult
    data object NotFound : SaveResult
    data object ImageImportFailed : SaveResult
    data object Failed : SaveResult
}

/**
 * Single source of truth for tasks. All work runs on [Dispatchers.IO]; every mutation notifies
 * [onDataChanged] (debounced widget refresh).
 */
class TaskRepository(
    private val dao: TaskDao,
    private val images: ImageStorageManager,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val onDataChanged: () -> Unit = {},
) {
    val activeTasks: Flow<List<TaskEntity>> = dao.observeActive().flowOn(Dispatchers.IO)

    fun completedBetween(start: LocalDate, end: LocalDate): Flow<List<CompletedOccurrence>> =
        dao.observeCompletedBetween(start.toEpochDay(), end.toEpochDay()).flowOn(Dispatchers.IO)

    /** "Today" resolved against the device's current zone at call time. */
    fun today(): LocalDate = LocalDate.now(clock.withZone(java.time.ZoneId.systemDefault()))

    suspend fun getTask(id: Long): TaskEntity? = withContext(Dispatchers.IO) {
        if (id <= 0) null else dao.getById(id)
    }

    suspend fun getActiveTasks(): List<TaskEntity> = withContext(Dispatchers.IO) { dao.getActive() }

    suspend fun saveTask(draft: TaskDraft): SaveResult = withContext(Dispatchers.IO) {
        val title = TaskInputSanitizer.sanitizeTitle(draft.title)
        if (title.isEmpty()) return@withContext SaveResult.InvalidTitle
        val note = TaskInputSanitizer.sanitizeNote(draft.note)
        val existing = if (draft.id > 0) dao.getById(draft.id) ?: return@withContext SaveResult.NotFound else null

        val imported = draft.newImageUri?.let { uri ->
            try {
                images.importFromUri(uri)
            } catch (_: IOException) {
                return@withContext SaveResult.ImageImportFailed
            } catch (_: SecurityException) {
                return@withContext SaveResult.ImageImportFailed
            }
        }
        val keepExistingImage = imported == null && !draft.removeImage
        val imageName = imported?.imageName ?: existing?.imageName?.takeIf { keepExistingImage }
        val thumbName = imported?.thumbName ?: existing?.thumbName?.takeIf { keepExistingImage }

        val now = clock.millis()
        val dueEpochDay = draft.dueDate.toEpochDay()
        val anchorDay = if (existing != null && existing.dueEpochDay == dueEpochDay) existing.anchorDay else draft.dueDate.dayOfMonth
        val recurrence = draft.recurrence
        val interval = if (recurrence == RecurrenceType.CUSTOM_DAYS) RecurrenceCalculator.clampInterval(draft.recurrenceInterval) else 1
        val iconKey = IconPreset.fromKey(draft.iconKey).key

        try {
            val id = if (existing == null) {
                dao.insert(
                    TaskEntity(
                        title = title, note = note, iconKey = iconKey,
                        imageName = imageName, thumbName = thumbName,
                        dueEpochDay = dueEpochDay, recurrence = recurrence, recurrenceInterval = interval,
                        anchorDay = anchorDay, createdAtMillis = now, updatedAtMillis = now,
                    ),
                )
            } else {
                dao.update(
                    existing.copy(
                        title = title, note = note, iconKey = iconKey,
                        imageName = imageName, thumbName = thumbName,
                        dueEpochDay = dueEpochDay, recurrence = recurrence, recurrenceInterval = interval,
                        anchorDay = anchorDay, updatedAtMillis = now,
                    ),
                )
                existing.id
            }
            // The row now points at the new files: the replaced/removed ones are orphans.
            if (existing != null && (imported != null || draft.removeImage)) {
                images.deleteImages(existing.imageName, existing.thumbName)
            }
            onDataChanged()
            SaveResult.Saved(id)
        } catch (e: Exception) {
            if (imported != null) images.deleteImages(imported.imageName, imported.thumbName)
            if (e is kotlinx.coroutines.CancellationException) throw e
            SaveResult.Failed
        }
    }

    suspend fun deleteTask(id: Long): Boolean = withContext(Dispatchers.IO) {
        val task = dao.getById(id) ?: return@withContext false
        val deleted = dao.delete(task) > 0
        if (deleted) {
            images.deleteImages(task.imageName, task.thumbName)
            onDataChanged()
        }
        deleted
    }

    suspend fun completeTask(id: Long, expectedDueEpochDay: Long? = null): CompletionResult? =
        withContext(Dispatchers.IO) {
            if (id <= 0) return@withContext null
            dao.completeTask(id, today(), clock.millis(), expectedDueEpochDay)?.also { onDataChanged() }
        }

    suspend fun undoCompletion(result: CompletionResult): Boolean = withContext(Dispatchers.IO) {
        dao.undoCompletion(result, clock.millis()).also { if (it) onDataChanged() }
    }

    suspend fun reschedule(id: Long, date: LocalDate): ScheduleSnapshot? = withContext(Dispatchers.IO) {
        if (id <= 0) return@withContext null
        dao.rescheduleWithSnapshot(id, date, clock.millis())?.also { onDataChanged() }
    }

    /** Reverts [reschedule]: due date, month-end anchor and archive state. */
    suspend fun restoreSchedule(snapshot: ScheduleSnapshot): Boolean = withContext(Dispatchers.IO) {
        (
            dao.restoreSchedule(
                id = snapshot.taskId,
                epochDay = snapshot.dueEpochDay,
                anchorDay = snapshot.anchorDay,
                archived = snapshot.isArchived,
                archivedAt = snapshot.archivedAt,
                now = clock.millis(),
            ) > 0
            ).also { if (it) onDataChanged() }
    }

    suspend fun setArchived(id: Long, archived: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (id <= 0) return@withContext false
        val now = clock.millis()
        (dao.setArchived(id, archived, if (archived) now else null, now) > 0).also { if (it) onDataChanged() }
    }

    /** @return previous due date (for undo) or null if the task could not be skipped. */
    suspend fun skipOccurrence(id: Long, expectedDueEpochDay: Long? = null): LocalDate? = withContext(Dispatchers.IO) {
        if (id <= 0) return@withContext null
        dao.skipOccurrence(id, today(), clock.millis(), expectedDueEpochDay)
            ?.let { LocalDate.ofEpochDay(it) }
            ?.also { onDataChanged() }
    }

    suspend fun restoreDue(id: Long, date: LocalDate): Boolean = withContext(Dispatchers.IO) {
        (dao.restoreDue(id, date.toEpochDay(), clock.millis()) > 0).also { if (it) onDataChanged() }
    }

    suspend fun pruneOrphanImages(): Int = withContext(Dispatchers.IO) {
        images.pruneOrphans(dao.getReferencedImageNames().toSet(), clock.millis())
    }
}
