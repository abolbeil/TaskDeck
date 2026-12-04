package com.visualtasks.deck.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.res.pluralStringResource
import com.visualtasks.deck.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/**
 * Month calendar: inspect any date, see how many tasks fall on each day, reschedule tasks or
 * add a new one directly on the selected date.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScheduleScreen(
    state: CalendarUiState,
    onSelectDate: (LocalDate) -> Unit,
    onShiftMonth: (Long) -> Unit,
    onEdit: (TaskCardModel) -> Unit,
    onAddOnDate: (LocalDate) -> Unit,
    onReschedule: (TaskCardModel, LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var rescheduleTaskId by rememberSaveable { mutableLongStateOf(-1L) }
    val weeks = remember(state.visibleMonth, state.firstDayOfWeek) { monthGrid(state.visibleMonth, state.firstDayOfWeek) }
    val locale = Locale.getDefault()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onShiftMonth(-1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.action_previous_month))
                }
                Text(
                    text = state.visibleMonth.format(
                        DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMMyyyy"), locale),
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onShiftMonth(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.action_next_month))
                }
            }
        }
        item(key = "weekdays") {
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(vertical = 4.dp)) {
                for (i in 0 until 7) {
                    Text(
                        text = state.firstDayOfWeek.plus(i.toLong()).getDisplayName(TextStyle.SHORT_STANDALONE, locale),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        items(weeks, key = { it.first().toEpochDay() }) { week ->
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                week.forEach { date ->
                    DayCell(
                        date = date,
                        inMonth = YearMonth.from(date) == state.visibleMonth,
                        isToday = date == state.today,
                        isSelected = date == state.selectedDate,
                        taskCount = state.taskCountByEpochDay[date.toEpochDay()] ?: 0,
                        doneCount = state.completedCountByEpochDay[date.toEpochDay()] ?: 0,
                        isPast = date.isBefore(state.today),
                        onClick = { onSelectDate(date) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        item(key = "selected-title") {
            Row(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.calendar_tasks_on,
                        state.selectedDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { onAddOnDate(state.selectedDate) }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.calendar_add_on_day))
                }
            }
        }
        if (state.tasksOnSelectedDate.isEmpty() && state.completedOnSelectedDate.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = stringResource(R.string.calendar_no_tasks),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(vertical = 16.dp),
                )
            }
        } else {
            items(state.tasksOnSelectedDate, key = { "task-${it.id}" }) { card ->
                ListItem(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onEdit(card) },
                    leadingContent = {
                        TaskVisual(
                            imageName = card.imageName,
                            icon = card.icon,
                            iconSize = 32.dp,
                            maxPx = 160,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
                        )
                    },
                    headlineContent = { Text(card.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        val recurrence = if (card.recurrence.isRecurring) {
                            stringResource(R.string.recurrence_tag, recurrenceLabel(card.recurrence, card.recurrenceInterval))
                        } else {
                            null
                        }
                        val overdue = if (card.isOverdue) stringResource(R.string.overdue) else null
                        Text(
                            text = when {
                                overdue != null && recurrence != null -> stringResource(R.string.label_separator, overdue, recurrence)
                                else -> overdue ?: recurrence ?: ""
                            },
                            color = if (card.isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailingContent = {
                        TextButton(onClick = { rescheduleTaskId = card.id }) {
                            Text(stringResource(R.string.action_reschedule))
                        }
                    },
                )
            }
        }
        items(state.completedOnSelectedDate, key = { "done-${it.historyId}" }) { entry ->
            ListItem(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .alpha(0.55f),
                leadingContent = {
                    TaskVisual(
                        imageName = entry.imageName,
                        icon = entry.icon,
                        iconSize = 32.dp,
                        maxPx = 160,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                },
                headlineContent = {
                    Text(
                        text = entry.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = TextDecoration.LineThrough,
                    )
                },
                supportingContent = { Text(stringResource(R.string.calendar_done)) },
                trailingContent = {
                    Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.calendar_done))
                },
            )
        }
    }

    val rescheduleTarget = state.tasksOnSelectedDate.firstOrNull { it.id == rescheduleTaskId }
    if (rescheduleTarget != null) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = rescheduleTarget.dueDate.toPickerMillis())
        DatePickerDialog(
            onDismissRequest = { rescheduleTaskId = -1L },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { onReschedule(rescheduleTarget, it.pickerMillisToLocalDate()) }
                    rescheduleTaskId = -1L
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { rescheduleTaskId = -1L }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) { DatePicker(state = pickerState) }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    taskCount: Int,
    doneCount: Int,
    isPast: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    // One spoken label per cell: "Tuesday, 4 March 2025, today, 2 tasks due, 1 task done".
    val parts = buildList {
        add(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)))
        if (isToday) add(stringResource(R.string.cd_calendar_today))
        if (taskCount > 0) add(pluralStringResource(R.plurals.cd_tasks_due, taskCount, taskCount))
        if (doneCount > 0) add(pluralStringResource(R.plurals.cd_tasks_done, doneCount, doneCount))
    }
    val description = parts.reduce { acc, s -> stringResource(R.string.cd_calendar_day, acc, s) }
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .padding(2.dp)
            .clip(RoundedCornerShape(12.dp))
            .selectable(selected = isSelected, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                selected = isSelected
                role = Role.Button
                onClick { onClick(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = when {
                isSelected -> colors.primary
                else -> colors.surface.copy(alpha = 0f)
            },
            border = if (isToday && !isSelected) BorderStroke(1.5.dp, colors.primary) else null,
            modifier = Modifier.size(36.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.number, date.dayOfMonth),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isSelected -> colors.onPrimary
                        !inMonth -> colors.onSurface.copy(alpha = 0.38f)
                        else -> colors.onSurface
                    },
                )
            }
        }
        if (taskCount > 0 || doneCount > 0) {
            val open = minOf(taskCount, 3)
            val done = minOf(doneCount, 3 - open)
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp),
            ) {
                repeat(open) {
                    Box(
                        Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (isPast) colors.error else colors.tertiary),
                    )
                }
                // Completed occurrences: muted grey dots.
                repeat(done) {
                    Box(
                        Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(colors.onSurface.copy(alpha = 0.3f)),
                    )
                }
            }
        }
    }
}

/** 6 rows × 7 days, starting on the locale's first day of week. */
private fun monthGrid(month: YearMonth, firstDayOfWeek: DayOfWeek): List<List<LocalDate>> {
    val first = month.atDay(1)
    val shift = ((first.dayOfWeek.value - firstDayOfWeek.value) + 7) % 7
    val start = first.minusDays(shift.toLong())
    return (0 until 6).map { w -> (0 until 7).map { d -> start.plusDays((w * 7 + d).toLong()) } }
}

