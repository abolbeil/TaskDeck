package com.visualtasks.deck.ui

import androidx.compose.runtime.Immutable
import com.visualtasks.deck.data.CompletionResult
import com.visualtasks.deck.data.TaskEntity
import com.visualtasks.deck.domain.IconPreset
import com.visualtasks.deck.domain.RecurrenceType
import com.visualtasks.deck.domain.TimeBucket
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Immutable, UI-ready projection of a task. Stable keys: [id]. */
@Immutable
data class TaskCardModel(
    val id: Long,
    val title: String,
    val note: String,
    val icon: IconPreset,
    val imageName: String?,
    val dueDate: LocalDate,
    val dueEpochDay: Long,
    val recurrence: RecurrenceType,
    val recurrenceInterval: Int,
    val daysFromToday: Long,
    val isArchived: Boolean,
) {
    val isRecurring: Boolean get() = recurrence.isRecurring

    val isOverdue: Boolean get() = daysFromToday < 0 && !isArchived

    companion object {
        fun from(entity: TaskEntity, today: LocalDate) = TaskCardModel(
            id = entity.id,
            title = entity.title,
            note = entity.note,
            icon = IconPreset.fromKey(entity.iconKey),
            imageName = entity.imageName,
            dueDate = entity.dueDate,
            dueEpochDay = entity.dueEpochDay,
            recurrence = entity.recurrence,
            recurrenceInterval = entity.recurrenceInterval,
            daysFromToday = ChronoUnit.DAYS.between(today, entity.dueDate),
            isArchived = entity.isArchived,
        )
    }
}

@Immutable
data class DeckUiState(
    val today: LocalDate,
    val selectedBucket: TimeBucket,
    val cards: List<TaskCardModel>,
    val counts: Map<TimeBucket, Int>,
    val isLoading: Boolean,
) {
    companion object {
        fun loading(today: LocalDate) = DeckUiState(
            today = today,
            selectedBucket = TimeBucket.TODAY,
            cards = emptyList(),
            counts = TimeBucket.entries.associateWith { 0 },
            isLoading = true,
        )
    }
}

@Immutable
data class CalendarUiState(
    val today: LocalDate,
    val visibleMonth: YearMonth,
    val selectedDate: LocalDate,
    val firstDayOfWeek: DayOfWeek,
    /** epochDay -> number of active tasks due that day, for the visible grid only. */
    val taskCountByEpochDay: Map<Long, Int>,
    val tasksOnSelectedDate: List<TaskCardModel>,
    /** epochDay -> number of completed occurrences, shown greyed out. */
    val completedCountByEpochDay: Map<Long, Int> = emptyMap(),
    val completedOnSelectedDate: List<CompletedEntryModel> = emptyList(),
)

/** A completed occurrence shown greyed out in the calendar. */
@Immutable
data class CompletedEntryModel(
    val historyId: Long,
    val taskId: Long,
    val title: String,
    val icon: IconPreset,
    val imageName: String?,
)

/** Opens the add/edit sheet. [taskId] null = new task (optionally pre-dated). */
@Immutable
data class EditorRequest(val taskId: Long?, val initialDate: LocalDate, val nonce: Long = System.nanoTime())

sealed interface UiEvent {
    data class Completed(val result: CompletionResult) : UiEvent
    data class Archived(val taskId: Long, val title: String) : UiEvent
    data class Restored(val taskId: Long, val title: String) : UiEvent
    data class Skipped(val taskId: Long, val previousDue: LocalDate, val nextDue: LocalDate) : UiEvent
    data class Rescheduled(val snapshot: com.visualtasks.deck.data.ScheduleSnapshot, val newDue: LocalDate) : UiEvent
    data class Message(val messageRes: Int) : UiEvent
    data class Counted(val pluralRes: Int, val count: Int) : UiEvent
}
