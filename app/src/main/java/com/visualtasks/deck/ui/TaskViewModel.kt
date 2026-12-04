package com.visualtasks.deck.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.visualtasks.deck.R
import com.visualtasks.deck.data.AppGraph
import com.visualtasks.deck.data.CompletedOccurrence
import com.visualtasks.deck.data.CompletionResult
import com.visualtasks.deck.data.SaveResult
import com.visualtasks.deck.data.TaskBackupManager
import com.visualtasks.deck.data.TaskDraft
import com.visualtasks.deck.data.TaskEntity
import com.visualtasks.deck.domain.IconPreset
import com.visualtasks.deck.domain.TimeBucket
import com.visualtasks.deck.domain.TimeBucketFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Holds no Activity/View references. All bucket filtering/sorting runs on
 * [Dispatchers.Default]; all persistence goes through the repository on [Dispatchers.IO].
 */
class TaskViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppGraph.repository(application)
    private val prefs = AppGraph.widgetStateStore(application)
    private val backup = AppGraph.backupManager(application)

    /** Null until the stored preference has been read (avoids a light/dark flash at start). */
    val appearance: StateFlow<AppearanceSettings?> = prefs.appearance
        .map { keys ->
            AppearanceSettings(
                mode = ThemeMode.fromStorageKey(keys.mode),
                palette = ThemePalette.fromStorageKey(keys.palette),
                pureBlack = keys.pureBlack,
            )
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setAppearance(settings: AppearanceSettings) {
        viewModelScope.launch {
            prefs.setAppearance(settings.mode.storageKey, settings.palette.storageKey, settings.pureBlack)
        }
    }

    private val _backupBusy = MutableStateFlow(false)
    /** True while an export/import runs (drives a progress indicator; blocks re-entry). */
    val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()

    private val today = MutableStateFlow(repository.today())
    private val selectedBucket = MutableStateFlow(TimeBucket.TODAY)
    private val calendarMonth = MutableStateFlow(YearMonth.from(today.value))
    private val calendarSelectedDate = MutableStateFlow(today.value)

    private val _editor = MutableStateFlow<EditorRequest?>(null)
    val editor: StateFlow<EditorRequest?> = _editor.asStateFlow()

    private val eventChannel = Channel<UiEvent>(Channel.BUFFERED)
    val events: Flow<UiEvent> = eventChannel.receiveAsFlow()

    /** Ids with a completion in flight: prevents double-advancing on rapid taps. */
    private val completing = mutableSetOf<Long>()

    private val weekFields: WeekFields get() = WeekFields.of(Locale.getDefault())

    val deckState: StateFlow<DeckUiState> =
        combine(repository.activeTasks, today, selectedBucket) { tasks, day, bucket ->
            buildDeckState(tasks, day, bucket)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeckUiState.loading(today.value))

    @OptIn(ExperimentalCoroutinesApi::class)
    private val completedInGrid: Flow<List<CompletedOccurrence>> = calendarMonth.flatMapLatest { month ->
        repository.completedBetween(gridStart(month), gridEnd(month))
    }

    val calendarState: StateFlow<CalendarUiState> =
        combine(repository.activeTasks, today, calendarMonth, calendarSelectedDate, completedInGrid) { tasks, day, month, selected, done ->
            buildCalendarState(tasks, day, month, selected, done)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                CalendarUiState(
                    today = today.value,
                    visibleMonth = calendarMonth.value,
                    selectedDate = calendarSelectedDate.value,
                    firstDayOfWeek = weekFields.firstDayOfWeek,
                    taskCountByEpochDay = emptyMap(),
                    tasksOnSelectedDate = emptyList(),
                ),
            )

    init {
        viewModelScope.launch { selectedBucket.value = prefs.appSelectedBucket.first() }
        // Midnight rollover while the UI is alive: one suspended delay, no polling, no alarms.
        viewModelScope.launch {
            while (true) {
                val now = ZonedDateTime.now()
                val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                delay(Duration.between(now, nextMidnight).toMillis().coerceAtLeast(1_000) + 1_000)
                refreshToday()
            }
        }
    }

    /** Called on resume, so time-zone / date changes while backgrounded are picked up. */
    fun refreshToday() {
        val newToday = repository.today()
        if (newToday != today.value) today.value = newToday
    }

    fun selectBucket(bucket: TimeBucket) {
        if (selectedBucket.value == bucket) return
        selectedBucket.value = bucket
        viewModelScope.launch { prefs.setAppSelectedBucket(bucket) }
    }

    fun complete(card: TaskCardModel) {
        synchronized(completing) { if (!completing.add(card.id)) return }
        viewModelScope.launch {
            try {
                repository.completeTask(card.id, expectedDueEpochDay = card.dueEpochDay)
                    ?.let { eventChannel.send(UiEvent.Completed(it)) }
            } finally {
                synchronized(completing) { completing.remove(card.id) }
            }
        }
    }

    fun undo(result: CompletionResult) {
        viewModelScope.launch { repository.undoCompletion(result) }
    }

    fun openNewTask(date: LocalDate? = null) {
        _editor.value = EditorRequest(taskId = null, initialDate = date ?: today.value)
    }

    fun openEditTask(taskId: Long) {
        _editor.value = EditorRequest(taskId = taskId, initialDate = today.value)
    }

    fun closeEditor() {
        _editor.value = null
    }

    suspend fun loadTask(id: Long): TaskEntity? = repository.getTask(id)

    fun save(draft: TaskDraft) {
        viewModelScope.launch {
            when (repository.saveTask(draft)) {
                is SaveResult.Saved -> {
                    _editor.value = null
                    eventChannel.send(UiEvent.Message(R.string.task_saved))
                }
                SaveResult.ImageImportFailed -> eventChannel.send(UiEvent.Message(R.string.image_import_failed))
                SaveResult.InvalidTitle -> eventChannel.send(UiEvent.Message(R.string.title_required))
                SaveResult.NotFound, SaveResult.Failed -> eventChannel.send(UiEvent.Message(R.string.task_save_failed))
            }
        }
    }

    fun delete(taskId: Long) {
        viewModelScope.launch {
            if (repository.deleteTask(taskId)) {
                _editor.value = null
                eventChannel.send(UiEvent.Message(R.string.task_deleted))
            }
        }
    }

    /** Reschedules (and un-archives) a card; offers undo for deck actions. */
    fun reschedule(taskId: Long, date: LocalDate) {
        viewModelScope.launch {
            val snapshot = repository.reschedule(taskId, date) ?: return@launch
            if (snapshot.dueEpochDay != date.toEpochDay() || snapshot.isArchived) {
                eventChannel.send(UiEvent.Rescheduled(snapshot, date))
            }
        }
    }

    fun moveToToday(card: TaskCardModel) = reschedule(card.id, today.value)

    fun undoReschedule(event: UiEvent.Rescheduled) {
        viewModelScope.launch { repository.restoreSchedule(event.snapshot) }
    }

    fun archive(card: TaskCardModel) {
        viewModelScope.launch {
            if (repository.setArchived(card.id, archived = true)) eventChannel.send(UiEvent.Archived(card.id, card.title))
        }
    }

    fun restore(card: TaskCardModel) {
        viewModelScope.launch {
            if (repository.setArchived(card.id, archived = false)) eventChannel.send(UiEvent.Restored(card.id, card.title))
        }
    }

    fun setArchived(taskId: Long, archived: Boolean) {
        viewModelScope.launch { repository.setArchived(taskId, archived) }
    }

    fun skip(card: TaskCardModel) {
        viewModelScope.launch {
            val previous = repository.skipOccurrence(card.id, expectedDueEpochDay = card.dueEpochDay) ?: return@launch
            val next = repository.getTask(card.id)?.dueDate ?: return@launch
            eventChannel.send(UiEvent.Skipped(card.id, previous, next))
        }
    }

    fun undoSkip(event: UiEvent.Skipped) {
        viewModelScope.launch { repository.restoreDue(event.taskId, event.previousDue) }
    }

    fun exportBackup(target: Uri) = runBackup { backup.export(target) }

    fun importBackup(source: Uri, mode: TaskBackupManager.ImportMode) = runBackup { backup.import(source, mode) }

    private fun runBackup(block: suspend () -> TaskBackupManager.Result) {
        if (!_backupBusy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                val event = when (val result = block()) {
                    is TaskBackupManager.Result.Exported -> UiEvent.Counted(R.plurals.export_done, result.taskCount)
                    is TaskBackupManager.Result.Imported -> UiEvent.Counted(R.plurals.import_done, result.taskCount)
                    TaskBackupManager.Result.InvalidFile -> UiEvent.Message(R.string.import_invalid)
                    TaskBackupManager.Result.Failed -> UiEvent.Message(R.string.export_failed)
                }
                eventChannel.send(event)
            } finally {
                _backupBusy.value = false
            }
        }
    }

    fun selectCalendarDate(date: LocalDate) {
        calendarSelectedDate.value = date
        val month = YearMonth.from(date)
        if (month != calendarMonth.value) calendarMonth.value = month
    }

    fun shiftCalendarMonth(delta: Long) {
        val month = calendarMonth.value.plusMonths(delta)
        calendarMonth.value = month
        val selected = calendarSelectedDate.value
        calendarSelectedDate.value = month.atDay(minOf(selected.dayOfMonth, month.lengthOfMonth()))
    }

    // ---------------------------------------------------------------------------------------

    private fun buildDeckState(tasks: List<TaskEntity>, day: LocalDate, bucket: TimeBucket): DeckUiState {
        val groups = TimeBucketFilter.groupAll(tasks, day, weekFields) { it.id }
        return DeckUiState(
            today = day,
            selectedBucket = bucket,
            cards = groups.getValue(bucket).map { TaskCardModel.from(it, day) },
            counts = groups.mapValues { it.value.size },
            isLoading = false,
        )
    }

    private fun buildCalendarState(
        tasks: List<TaskEntity>,
        day: LocalDate,
        month: YearMonth,
        selected: LocalDate,
        done: List<CompletedOccurrence>,
    ): CalendarUiState {
        // Grid covers up to 6 weeks around the month; count every active task in that span.
        val gridStart = gridStart(month).toEpochDay()
        val gridEnd = gridEnd(month).toEpochDay()
        val counts = HashMap<Long, Int>()
        val selectedEpoch = selected.toEpochDay()
        val onSelected = ArrayList<TaskCardModel>()
        for (task in tasks) {
            if (task.isArchived) continue
            val e = task.dueEpochDay
            if (e in gridStart..gridEnd) counts[e] = (counts[e] ?: 0) + 1
            if (e == selectedEpoch) onSelected += TaskCardModel.from(task, day)
        }
        return CalendarUiState(
            today = day,
            visibleMonth = month,
            selectedDate = selected,
            firstDayOfWeek = weekFields.firstDayOfWeek,
            taskCountByEpochDay = counts,
            tasksOnSelectedDate = onSelected,
            completedCountByEpochDay = done.groupingBy { it.occurrenceEpochDay }.eachCount(),
            completedOnSelectedDate = done.filter { it.occurrenceEpochDay == selectedEpoch }.map {
                CompletedEntryModel(it.historyId, it.taskId, it.title, IconPreset.fromKey(it.iconKey), it.imageName)
            },
        )
    }

    private fun gridStart(month: YearMonth): LocalDate = month.atDay(1).minusDays(7)
    private fun gridEnd(month: YearMonth): LocalDate = month.atEndOfMonth().plusDays(14)
}
