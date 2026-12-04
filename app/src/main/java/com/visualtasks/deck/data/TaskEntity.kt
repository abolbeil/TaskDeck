package com.visualtasks.deck.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.visualtasks.deck.domain.RecurrenceType
import com.visualtasks.deck.domain.Schedulable
import java.time.LocalDate

/**
 * A task card. The due date is stored as [LocalDate.toEpochDay] so it is timezone-agnostic:
 * "today" is always resolved against the device's current [java.time.ZoneId.systemDefault].
 *
 * Images are referenced only by an opaque random file name inside app-private
 * `filesDir/task_images/`, never by a content:// or file:// URI.
 */
@Entity(
    tableName = "tasks",
    indices = [Index(value = ["is_completed", "due_epoch_day"])],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "note") val note: String = "",
    @ColumnInfo(name = "icon_key") val iconKey: String? = null,
    @ColumnInfo(name = "image_name") val imageName: String? = null,
    @ColumnInfo(name = "thumb_name") val thumbName: String? = null,
    @ColumnInfo(name = "due_epoch_day") val dueEpochDay: Long,
    @ColumnInfo(name = "recurrence") val recurrence: RecurrenceType = RecurrenceType.NONE,
    @ColumnInfo(name = "recurrence_interval") val recurrenceInterval: Int = 1,
    /** Original day-of-month, used to undo month-end clamping on later months. */
    @ColumnInfo(name = "anchor_day") val anchorDay: Int,
    @ColumnInfo(name = "is_completed") override val isCompleted: Boolean = false,
    @ColumnInfo(name = "completed_at") val completedAtMillis: Long? = null,
    /** Archived cards are hidden from every date section and the widget, but kept and restorable. */
    @ColumnInfo(name = "is_archived", defaultValue = "0") override val isArchived: Boolean = false,
    @ColumnInfo(name = "archived_at") val archivedAtMillis: Long? = null,
    @ColumnInfo(name = "created_at") val createdAtMillis: Long,
    @ColumnInfo(name = "updated_at") val updatedAtMillis: Long,
) : Schedulable {
    override val dueDate: LocalDate get() = LocalDate.ofEpochDay(dueEpochDay)
}
