package com.visualtasks.deck.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One row per completion (one-off or a single occurrence of a recurring task). */
@Entity(
    tableName = "completion_history",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["task_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["task_id"])],
)
data class CompletionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "task_id") val taskId: Long,
    /** The due date of the occurrence that was completed. */
    @ColumnInfo(name = "occurrence_epoch_day") val occurrenceEpochDay: Long,
    @ColumnInfo(name = "completed_at") val completedAtMillis: Long,
    /** For recurring tasks: the due date the task was advanced to (null for one-off). */
    @ColumnInfo(name = "next_epoch_day") val nextEpochDay: Long?,
)

/** Everything needed to atomically undo a completion. */
data class CompletionResult(
    val taskId: Long,
    val historyId: Long,
    val title: String,
    val previousDueEpochDay: Long,
    val nextDueEpochDay: Long?,
) {
    val wasRecurring: Boolean get() = nextDueEpochDay != null
}

/** A completed occurrence joined with its task, for the calendar's greyed-out "done" entries. */
data class CompletedOccurrence(
    val historyId: Long,
    val taskId: Long,
    val occurrenceEpochDay: Long,
    val completedAtMillis: Long,
    val title: String,
    val iconKey: String?,
    val imageName: String?,
)

/** The schedule fields a reschedule changes; used to undo it exactly. */
data class ScheduleSnapshot(
    val taskId: Long,
    val dueEpochDay: Long,
    val anchorDay: Int,
    val isArchived: Boolean,
    val archivedAt: Long?,
)
