package com.visualtasks.deck.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.font.FontWeight
import com.visualtasks.deck.R
import com.visualtasks.deck.domain.IconPreset
import com.visualtasks.deck.domain.TimeBucket
import java.time.LocalDate
import kotlin.math.absoluteValue

/** Actions the deck can perform on a card. */
class DeckActions(
    val onComplete: (TaskCardModel) -> Unit,
    val onEdit: (TaskCardModel) -> Unit,
    val onMoveToToday: (TaskCardModel) -> Unit,
    val onReschedule: (TaskCardModel, LocalDate) -> Unit,
    val onSkip: (TaskCardModel) -> Unit,
    val onArchive: (TaskCardModel) -> Unit,
    val onRestore: (TaskCardModel) -> Unit,
    val onDelete: (TaskCardModel) -> Unit,
    val onCopyNote: (TaskCardModel) -> Unit,
)

/** Section tabs + swipeable card deck + per-section actions. */
@Composable
fun HomeDeckScreen(
    state: DeckUiState,
    onSelectBucket: (TimeBucket) -> Unit,
    onAddTask: () -> Unit,
    actions: DeckActions,
    modifier: Modifier = Modifier,
    /** Space kept free at the bottom so a floating "Add task" button never covers the actions. */
    fabClearance: Dp = 0.dp,
) {
    Column(modifier.fillMaxSize()) {
        BucketTabs(state = state, onSelectBucket = onSelectBucket)
        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.cards.isEmpty() -> EmptyDeck(bucket = state.selectedBucket, onAddTask = onAddTask)
            // Re-key per section so each one starts at its first card.
            else -> key(state.selectedBucket) {
                CardDeck(bucket = state.selectedBucket, today = state.today, cards = state.cards, actions = actions, fabClearance = fabClearance)
            }
        }
    }
}

@Composable
private fun BucketTabs(state: DeckUiState, onSelectBucket: (TimeBucket) -> Unit) {
    val buckets = TimeBucket.entries
    PrimaryScrollableTabRow(
        selectedTabIndex = buckets.indexOf(state.selectedBucket),
        edgePadding = 12.dp,
    ) {
        buckets.forEach { bucket ->
            val count = state.counts[bucket] ?: 0
            Tab(
                selected = bucket == state.selectedBucket,
                onClick = { onSelectBucket(bucket) },
                text = {
                    BadgedBox(
                        badge = {
                            if (count > 0) {
                                Badge(
                                    containerColor = when (bucket) {
                                        TimeBucket.OVERDUE -> MaterialTheme.colorScheme.error
                                        TimeBucket.ARCHIVED -> MaterialTheme.colorScheme.outline
                                        else -> MaterialTheme.colorScheme.primary
                                    },
                                    contentColor = when (bucket) {
                                        TimeBucket.OVERDUE -> MaterialTheme.colorScheme.onError
                                        TimeBucket.ARCHIVED -> MaterialTheme.colorScheme.surface
                                        else -> MaterialTheme.colorScheme.onPrimary
                                    },
                                ) { Text(stringResource(R.string.number, count)) }
                            }
                        },
                    ) {
                        Text(bucketLabel(bucket), modifier = Modifier.padding(end = if (count > 0) 10.dp else 0.dp))
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardDeck(
    bucket: TimeBucket,
    today: LocalDate,
    cards: List<TaskCardModel>,
    actions: DeckActions,
    fabClearance: Dp,
) {
    val pagerState = rememberPagerState(pageCount = { cards.size })
    val view = LocalView.current
    val archivedSection = bucket == TimeBucket.ARCHIVED

    var rescheduleTaskId by rememberSaveable { mutableLongStateOf(-1L) }
    var deleteTaskId by rememberSaveable { mutableLongStateOf(-1L) }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalPager(
            state = pagerState,
            key = { index -> cards[index].id },
            contentPadding = PaddingValues(horizontal = 36.dp, vertical = 16.dp),
            pageSpacing = 12.dp,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { page ->
            val card = cards[page]
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                TaskCardItem(
                    card = card,
                    onClick = { actions.onEdit(card) },
                    onSwipeUpComplete = {
                        view.confirmHaptic()
                        actions.onComplete(card)
                    },
                    swipeEnabled = !archivedSection,
                    onCopyNote = { actions.onCopyNote(card) },
                    cornerAction = {
                        CardMenu(
                            card = card,
                            archivedSection = archivedSection,
                            isDueToday = card.dueDate == today,
                            onComplete = {
                                view.confirmHaptic()
                                actions.onComplete(card)
                            },
                            onMoveToToday = { actions.onMoveToToday(card) },
                            onReschedule = { rescheduleTaskId = card.id },
                            onSkip = { actions.onSkip(card) },
                            onArchive = { actions.onArchive(card) },
                            onRestore = { actions.onRestore(card) },
                            onDelete = { deleteTaskId = card.id },
                        )
                    },
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxSize()
                        .graphicsLayer {
                            // Peek effect computed in the draw phase: no recomposition while swiping.
                            val offset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                                .absoluteValue.coerceIn(0f, 1f)
                            val scale = 1f - 0.08f * offset
                            scaleX = scale
                            scaleY = scale
                            alpha = 1f - 0.35f * offset
                        },
                )
            }
        }

        // Footer: position + hint on the start side; the end side is left free for the floating
        // "Add task" button, so nothing is ever hidden under it.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = maxOf(fabClearance, 40.dp))
                .padding(start = 20.dp, end = if (fabClearance > 0.dp) 88.dp else 20.dp, bottom = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.card_index, pagerState.currentPage + 1, cards.size),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(if (archivedSection) R.string.archived_on_hint else R.string.swipe_up_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
        }
    }

    val rescheduleTarget = cards.firstOrNull { it.id == rescheduleTaskId }
    if (rescheduleTarget != null) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = maxOf(rescheduleTarget.dueDate, today).toPickerMillis())
        DatePickerDialog(
            onDismissRequest = { rescheduleTaskId = -1L },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { actions.onReschedule(rescheduleTarget, it.pickerMillisToLocalDate()) }
                    rescheduleTaskId = -1L
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { rescheduleTaskId = -1L }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) { DatePicker(state = pickerState) }
    }

    val deleteTarget = cards.firstOrNull { it.id == deleteTaskId }
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deleteTaskId = -1L },
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteTaskId = -1L
                    actions.onDelete(deleteTarget)
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTaskId = -1L }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun CardMenu(
    card: TaskCardModel,
    archivedSection: Boolean,
    isDueToday: Boolean,
    onComplete: () -> Unit,
    onMoveToToday: () -> Unit,
    onReschedule: () -> Unit,
    onSkip: () -> Unit,
    onArchive: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.action_more),
                modifier = Modifier.size(28.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (archivedSection) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_restore)) },
                    leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                    onClick = { expanded = false; onRestore() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = { expanded = false; onDelete() },
                )
            } else {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_complete), fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { expanded = false; onComplete() },
            )
            HorizontalDivider()
            if (!isDueToday) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_move_today)) },
                    onClick = { expanded = false; onMoveToToday() },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_reschedule)) },
                leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                onClick = { expanded = false; onReschedule() },
            )
            if (card.isRecurring) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_skip)) },
                    onClick = { expanded = false; onSkip() },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_archive)) },
                onClick = { expanded = false; onArchive() },
            )
            }
        }
    }
}

@Composable
private fun EmptyDeck(bucket: TimeBucket, onAddTask: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(IconPreset.GENERIC.drawableRes),
            contentDescription = null,
            modifier = Modifier.size(96.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = if (bucket == TimeBucket.ARCHIVED) {
                stringResource(R.string.archived_on_hint)
            } else {
                stringResource(R.string.empty_body, bucketLabel(bucket))
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (bucket != TimeBucket.ARCHIVED && bucket != TimeBucket.OVERDUE) {
            Spacer(Modifier.height(24.dp))
            FilledTonalButton(onClick = onAddTask) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_add_task))
            }
        }
    }
}
