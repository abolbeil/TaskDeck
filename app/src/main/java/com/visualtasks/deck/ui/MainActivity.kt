package com.visualtasks.deck.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.visualtasks.deck.R
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class MainActivity : ComponentActivity() {

    private val viewModel: TaskViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            TaskDeckTheme {
                TaskDeckRoot(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshToday()
    }
}

private enum class Destination { DECK, CALENDAR }

private enum class LayoutClass { COMPACT, MEDIUM, EXPANDED }

/**
 * Adaptive shell:
 * - compact (< 600dp): bottom navigation bar, one pane;
 * - medium (600–840dp, e.g. unfolded foldables / small tablets): navigation rail;
 * - expanded (>= 840dp, tablets / landscape foldables): deck and calendar side by side.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskDeckRoot(viewModel: TaskViewModel) {
    val deckState by viewModel.deckState.collectAsStateWithLifecycle()
    val calendarState by viewModel.calendarState.collectAsStateWithLifecycle()
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    var destination by rememberSaveable { mutableStateOf(Destination.DECK) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            // Show each message without blocking the collector; newer replaces older.
            snackbarHostState.currentSnackbarData?.dismiss()
            scope.launch {
                when (event) {
                    is UiEvent.Completed -> {
                        val r = event.result
                        val message = r.nextDueEpochDay?.let {
                            context.getString(
                                R.string.completed_recurring_snackbar,
                                r.title,
                                LocalDate.ofEpochDay(it).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                            )
                        } ?: context.getString(R.string.completed_snackbar, r.title)
                        val result = snackbarHostState.showSnackbar(
                            message = message,
                            actionLabel = context.getString(R.string.action_undo),
                            withDismissAction = true,
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undo(r)
                    }
                    is UiEvent.Archived -> {
                        val result = snackbarHostState.showSnackbar(
                            message = context.getString(R.string.archived_snackbar, event.title),
                            actionLabel = context.getString(R.string.action_undo),
                            withDismissAction = true,
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.setArchived(event.taskId, archived = false)
                    }
                    is UiEvent.Restored -> {
                        val result = snackbarHostState.showSnackbar(
                            message = context.getString(R.string.restored_snackbar, event.title),
                            actionLabel = context.getString(R.string.action_undo),
                            withDismissAction = true,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.setArchived(event.taskId, archived = true)
                    }
                    is UiEvent.Skipped -> {
                        val result = snackbarHostState.showSnackbar(
                            message = context.getString(R.string.skipped_snackbar, event.nextDue.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))),
                            actionLabel = context.getString(R.string.action_undo),
                            withDismissAction = true,
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoSkip(event)
                    }
                    is UiEvent.Rescheduled -> {
                        val message = if (event.newDue == deckState.today) {
                            context.getString(R.string.moved_today_snackbar)
                        } else {
                            context.getString(R.string.rescheduled_snackbar, event.newDue.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
                        }
                        val result = snackbarHostState.showSnackbar(
                            message = message,
                            actionLabel = context.getString(R.string.action_undo),
                            withDismissAction = true,
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoReschedule(event)
                    }
                    is UiEvent.Message -> snackbarHostState.showSnackbar(context.getString(event.messageRes))
                }
            }
        }
    }

    BackHandler(enabled = destination != Destination.DECK) { destination = Destination.DECK }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = when {
            maxWidth >= 840.dp -> LayoutClass.EXPANDED
            maxWidth >= 600.dp -> LayoutClass.MEDIUM
            else -> LayoutClass.COMPACT
        }

        val deckActions = remember(viewModel) {
            DeckActions(
                onComplete = viewModel::complete,
                onEdit = { viewModel.openEditTask(it.id) },
                onMoveToToday = viewModel::moveToToday,
                onReschedule = { card, date -> viewModel.reschedule(card.id, date, card.dueDate) },
                onSkip = viewModel::skip,
                onArchive = viewModel::archive,
                onRestore = viewModel::restore,
                onDelete = { viewModel.delete(it.id) },
            )
        }
        val deck: @Composable (Modifier) -> Unit = { m ->
            HomeDeckScreen(
                state = deckState,
                onSelectBucket = viewModel::selectBucket,
                onAddTask = { viewModel.openNewTask() },
                actions = deckActions,
                modifier = m,
            )
        }
        val calendar: @Composable (Modifier) -> Unit = { m ->
            CalendarScheduleScreen(
                state = calendarState,
                onSelectDate = viewModel::selectCalendarDate,
                onShiftMonth = viewModel::shiftCalendarMonth,
                onEdit = { viewModel.openEditTask(it.id) },
                onAddOnDate = { viewModel.openNewTask(it) },
                onReschedule = { card, date -> viewModel.reschedule(card.id, date) },
                modifier = m,
            )
        }

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(title = { Text(stringResource(R.string.app_name)) })
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (layout != LayoutClass.COMPACT || destination == Destination.DECK) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            val calendarVisible = layout == LayoutClass.EXPANDED || destination == Destination.CALENDAR
                            viewModel.openNewTask(if (calendarVisible) calendarState.selectedDate else null)
                        },
                        icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        text = { Text(stringResource(R.string.action_add_task)) },
                    )
                }
            },
            bottomBar = {
                if (layout == LayoutClass.COMPACT) {
                    NavigationBar {
                        NavItems(destination) { destination = it }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                when (layout) {
                    LayoutClass.COMPACT -> when (destination) {
                        Destination.DECK -> deck(Modifier.fillMaxSize())
                        Destination.CALENDAR -> calendar(Modifier.fillMaxSize())
                    }
                    LayoutClass.MEDIUM -> Row(Modifier.fillMaxSize()) {
                        NavigationRail {
                            RailItems(destination) { destination = it }
                        }
                        when (destination) {
                            Destination.DECK -> deck(Modifier.weight(1f))
                            Destination.CALENDAR -> calendar(Modifier.weight(1f))
                        }
                    }
                    LayoutClass.EXPANDED -> Row(Modifier.fillMaxSize()) {
                        deck(Modifier.weight(1.1f).fillMaxHeight())
                        VerticalDivider()
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.weight(1f).fillMaxHeight()) {
                            calendar(Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }

    editor?.let { request ->
        AddEditTaskSheet(
            request = request,
            loadTask = viewModel::loadTask,
            onDismiss = viewModel::closeEditor,
            onSave = viewModel::save,
            onDelete = viewModel::delete,
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NavItems(current: Destination, onSelect: (Destination) -> Unit) {
    NavigationBarItem(
        selected = current == Destination.DECK,
        onClick = { onSelect(Destination.DECK) },
        icon = { Icon(Icons.Filled.Home, contentDescription = null) },
        label = { Text(stringResource(R.string.nav_deck)) },
    )
    NavigationBarItem(
        selected = current == Destination.CALENDAR,
        onClick = { onSelect(Destination.CALENDAR) },
        icon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
        label = { Text(stringResource(R.string.nav_calendar)) },
    )
}

@Composable
private fun RailItems(current: Destination, onSelect: (Destination) -> Unit) {
    NavigationRailItem(
        selected = current == Destination.DECK,
        onClick = { onSelect(Destination.DECK) },
        icon = { Icon(Icons.Filled.Home, contentDescription = null) },
        label = { Text(stringResource(R.string.nav_deck)) },
    )
    NavigationRailItem(
        selected = current == Destination.CALENDAR,
        onClick = { onSelect(Destination.CALENDAR) },
        icon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
        label = { Text(stringResource(R.string.nav_calendar)) },
    )
}
