package com.visualtasks.deck.ui

import android.os.Bundle
import android.os.Build
import android.content.ClipboardManager
import android.content.ClipData
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.activity.SystemBarStyle
import android.graphics.Color
import com.visualtasks.deck.data.TaskBackupManager
import com.visualtasks.deck.BuildConfig
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.net.Uri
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
import androidx.compose.ui.platform.LocalResources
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
            // Render once the stored theme is known (DataStore read takes a few ms), so the
            // app never flashes the wrong light/dark colours on start.
            val appearance = viewModel.appearance.collectAsStateWithLifecycle().value ?: return@setContent
            val dark = when (appearance.mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Keep status/navigation bar icons readable when light/dark is forced in the app.
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_NAV_SCRIM, DARK_NAV_SCRIM) { dark },
                )
            }
            TaskDeckTheme(settings = appearance) {
                TaskDeckRoot(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshToday()
    }
}

// Same scrims androidx.activity uses for its default edge-to-edge navigation bar.
private val LIGHT_NAV_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_NAV_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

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
    val resources = LocalResources.current
    val backupBusy by viewModel.backupBusy.collectAsStateWithLifecycle()
    var menuOpen by remember { mutableStateOf(false) }
    var pendingImport by rememberSaveable { mutableStateOf<Uri?>(null) }
    var confirmReplace by rememberSaveable { mutableStateOf<Uri?>(null) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showTheme by rememberSaveable { mutableStateOf(false) }
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()

    // Storage Access Framework: the user picks the file; no storage permission is needed.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(TaskBackupManager.MIME_TYPE),
    ) { uri -> uri?.let(viewModel::exportBackup) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingImport = uri
    }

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
                    is UiEvent.Counted -> snackbarHostState.showSnackbar(
                        resources.getQuantityString(event.pluralRes, event.count, event.count),
                    )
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
                onReschedule = { card, date -> viewModel.reschedule(card.id, date) },
                onSkip = viewModel::skip,
                onArchive = viewModel::archive,
                onRestore = viewModel::restore,
                onDelete = { viewModel.delete(it.id) },
                onCopyNote = { card ->
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText(card.title, card.note))
                    // Android 13+ shows its own "copied" confirmation.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.note_copied)) }
                    }
                },
            )
        }
        val deck: @Composable (Modifier) -> Unit = { m ->
            HomeDeckScreen(
                state = deckState,
                onSelectBucket = viewModel::selectBucket,
                onAddTask = { viewModel.openNewTask() },
                actions = deckActions,
                modifier = m,
                // The FAB floats over the deck's bottom-right corner except on the expanded
                // two-pane layout, where it sits over the calendar pane.
                fabClearance = if (layout == LayoutClass.EXPANDED) 0.dp else 72.dp,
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
                Column {
                    CenterAlignedTopAppBar(
                        title = { Text(stringResource(R.string.app_name)) },
                        actions = {
                            Box {
                                IconButton(onClick = { menuOpen = true }) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_export)) },
                                        enabled = !backupBusy,
                                        onClick = {
                                            menuOpen = false
                                            exportLauncher.launch("TaskDeck-backup-${LocalDate.now()}.zip")
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_import)) },
                                        enabled = !backupBusy,
                                        onClick = {
                                            menuOpen = false
                                            importLauncher.launch(arrayOf(TaskBackupManager.MIME_TYPE, "application/octet-stream"))
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_theme)) },
                                        onClick = {
                                            menuOpen = false
                                            showTheme = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_about)) },
                                        onClick = {
                                            menuOpen = false
                                            showAbout = true
                                        },
                                    )
                                }
                            }
                        },
                    )
                    if (backupBusy) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = context.getString(R.string.backup_working) },
                        )
                    }
                }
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

    pendingImport?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.import_mode_title)) },
            text = { Text(stringResource(R.string.import_mode_body)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    viewModel.importBackup(uri, TaskBackupManager.ImportMode.MERGE)
                }) { Text(stringResource(R.string.import_merge)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingImport = null }) { Text(stringResource(R.string.action_cancel)) }
                    TextButton(onClick = {
                        pendingImport = null
                        confirmReplace = uri
                    }) { Text(stringResource(R.string.import_replace)) }
                }
            },
        )
    }
    confirmReplace?.let { uri ->
        AlertDialog(
            onDismissRequest = { confirmReplace = null },
            title = { Text(stringResource(R.string.import_replace_confirm_title)) },
            text = { Text(stringResource(R.string.import_replace_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReplace = null
                    viewModel.importBackup(uri, TaskBackupManager.ImportMode.REPLACE)
                }) { Text(stringResource(R.string.import_replace), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplace = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
    if (showTheme) {
        ThemeDialog(
            current = appearance ?: AppearanceSettings(),
            onChange = viewModel::setAppearance,
            onDismiss = { showTheme = false },
        )
    }
    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text(stringResource(R.string.about_title)) },
            text = {
                Text(
                    text = stringResource(R.string.about_body, BuildConfig.VERSION_NAME),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) { Text(stringResource(R.string.action_close)) }
            },
        )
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
