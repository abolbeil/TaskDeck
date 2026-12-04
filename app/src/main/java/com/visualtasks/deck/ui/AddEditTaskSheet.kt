package com.visualtasks.deck.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.visualtasks.deck.R
import com.visualtasks.deck.data.AppGraph
import com.visualtasks.deck.data.ImageStorageManager
import com.visualtasks.deck.data.TaskDraft
import com.visualtasks.deck.data.TaskEntity
import com.visualtasks.deck.domain.IconPreset
import com.visualtasks.deck.domain.RecurrenceCalculator
import com.visualtasks.deck.domain.RecurrenceType
import com.visualtasks.deck.domain.TaskInputSanitizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val MILLIS_PER_DAY = 86_400_000L

/** Material DatePicker works in UTC-midnight millis; epochDay maps to it exactly. */
internal fun LocalDate.toPickerMillis(): Long = toEpochDay() * MILLIS_PER_DAY
internal fun Long.pickerMillisToLocalDate(): LocalDate = LocalDate.ofEpochDay(Math.floorDiv(this, MILLIS_PER_DAY))

/**
 * Full-screen task editor.
 *
 * It is a non-dismissable full-screen dialog (no swipe-to-dismiss, no tap-outside, back gesture
 * intercepted): closing with unsaved input always asks "Discard?" first, so an accidental swipe
 * or back gesture can never wipe what the user typed.
 */
@Composable
fun AddEditTaskSheet(
    request: EditorRequest,
    loadTask: suspend (Long) -> TaskEntity?,
    onDismiss: () -> Unit,
    onSave: (TaskDraft) -> Unit,
    onDelete: (Long) -> Unit,
) {
    Dialog(
        onDismissRequest = { /* Only explicit Close / Save / Discard close the editor. */ },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            val taskId = request.taskId
            if (taskId == null) {
                TaskForm(request = request, existing = null, onSave = onSave, onDelete = onDelete, onCancel = onDismiss)
            } else {
                val loaded by produceState<LoadState>(LoadState.Loading, taskId) {
                    value = loadTask(taskId)?.let { LoadState.Loaded(it) } ?: LoadState.Missing
                }
                when (val l = loaded) {
                    LoadState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    LoadState.Missing -> {
                        // Task vanished (e.g. deleted elsewhere): just close.
                        androidx.compose.runtime.LaunchedEffect(Unit) { onDismiss() }
                    }
                    is LoadState.Loaded -> TaskForm(request = request, existing = l.task, onSave = onSave, onDelete = onDelete, onCancel = onDismiss)
                }
            }
        }
    }
}

private sealed interface LoadState {
    data object Loading : LoadState
    data object Missing : LoadState
    data class Loaded(val task: TaskEntity) : LoadState
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TaskForm(
    request: EditorRequest,
    existing: TaskEntity?,
    onSave: (TaskDraft) -> Unit,
    onDelete: (Long) -> Unit,
    onCancel: () -> Unit,
) {
    val saveKey = request.nonce
    var title by rememberSaveable(saveKey) { mutableStateOf(existing?.title ?: "") }
    var note by rememberSaveable(saveKey) { mutableStateOf(existing?.note ?: "") }
    var iconKey by rememberSaveable(saveKey) { mutableStateOf(IconPreset.fromKey(existing?.iconKey).key) }
    var pendingUri by rememberSaveable(saveKey) { mutableStateOf<Uri?>(null) }
    var removeImage by rememberSaveable(saveKey) { mutableStateOf(false) }
    var dueEpochDay by rememberSaveable(saveKey) {
        mutableLongStateOf(existing?.dueEpochDay ?: request.initialDate.toEpochDay())
    }
    var recurrenceKey by rememberSaveable(saveKey) {
        mutableStateOf((existing?.recurrence ?: RecurrenceType.NONE).storageKey)
    }
    var interval by rememberSaveable(saveKey) { mutableIntStateOf(existing?.recurrenceInterval ?: 2) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showDiscardConfirm by rememberSaveable { mutableStateOf(false) }

    val initialRecurrenceKey = (existing?.recurrence ?: RecurrenceType.NONE).storageKey
    val isDirty = title != (existing?.title ?: "") ||
        note != (existing?.note ?: "") ||
        iconKey != IconPreset.fromKey(existing?.iconKey).key ||
        pendingUri != null ||
        removeImage ||
        dueEpochDay != (existing?.dueEpochDay ?: request.initialDate.toEpochDay()) ||
        recurrenceKey != initialRecurrenceKey ||
        (recurrenceKey == RecurrenceType.CUSTOM_DAYS.storageKey && interval != (existing?.recurrenceInterval ?: 2))
    val requestClose: () -> Unit = {
        if (isDirty) {
            showDiscardConfirm = true
        } else {
            onCancel()
        }
    }
    // Back gesture / back button: never silently discard input.
    BackHandler(enabled = true) { requestClose() }

    val recurrence = RecurrenceType.fromStorageKey(recurrenceKey)
    val dueDate = LocalDate.ofEpochDay(dueEpochDay)
    val existingImage = existing?.imageName?.takeIf { !removeImage }
    val hasPhoto = pendingUri != null || existingImage != null
    val titleValid = TaskInputSanitizer.sanitizeTitle(title).isNotEmpty()

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            pendingUri = uri
            removeImage = false
        }
    }

    val draft = {
        TaskDraft(
            id = existing?.id ?: 0,
            title = title,
            note = note,
            iconKey = iconKey,
            newImageUri = pendingUri,
            removeImage = removeImage,
            dueDate = dueDate,
            recurrence = recurrence,
            recurrenceInterval = interval,
        )
    }

    Column(Modifier.fillMaxSize()) {
    TopAppBar(
        title = { Text(stringResource(if (existing == null) R.string.sheet_new_task else R.string.sheet_edit_task)) },
        navigationIcon = {
            IconButton(onClick = requestClose) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
            }
        },
        actions = {
            TextButton(enabled = titleValid, onClick = { onSave(draft()) }) {
                Text(stringResource(R.string.action_save))
            }
        },
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {

        OutlinedTextField(
            value = title,
            onValueChange = {
                title = TaskInputSanitizer.limitWhileTyping(it, TaskInputSanitizer.MAX_TITLE_LENGTH, allowNewlines = false)
            },
            label = { Text(stringResource(R.string.field_title)) },
            singleLine = true,
            isError = title.isNotEmpty() && !titleValid,
            supportingText = { Text(stringResource(R.string.char_counter, title.codePointCount(0, title.length), TaskInputSanitizer.MAX_TITLE_LENGTH)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = note,
            onValueChange = {
                note = TaskInputSanitizer.limitWhileTyping(it, TaskInputSanitizer.MAX_NOTE_LENGTH, allowNewlines = true)
            },
            label = { Text(stringResource(R.string.field_note)) },
            minLines = 2,
            maxLines = 5,
            supportingText = { Text(stringResource(R.string.char_counter, note.codePointCount(0, note.length), TaskInputSanitizer.MAX_NOTE_LENGTH)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )

        // ---- Visual ----
        Text(stringResource(R.string.field_visual), style = MaterialTheme.typography.titleSmall)
        if (hasPhoto) {
            PhotoPreview(pendingUri = pendingUri, storedName = existingImage)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text(stringResource(R.string.action_pick_photo)) }
            if (hasPhoto) {
                TextButton(onClick = {
                    pendingUri = null
                    removeImage = existing?.imageName != null
                }) { Text(stringResource(R.string.action_remove_photo)) }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconPreset.entries.forEach { preset ->
                val selected = preset.key == iconKey
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { iconKey = preset.key },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(preset.drawableRes),
                            contentDescription = stringResource(preset.labelRes),
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }
        }

        // ---- Due date ----
        Text(stringResource(R.string.field_due_date), style = MaterialTheme.typography.titleSmall)
        OutlinedButton(onClick = { showDatePicker = true }) {
            Icon(Icons.Filled.DateRange, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(dueDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)))
        }

        // ---- Recurrence ----
        Text(stringResource(R.string.field_repeat), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RecurrenceType.entries.forEach { type ->
                FilterChip(
                    selected = type == recurrence,
                    onClick = { recurrenceKey = type.storageKey },
                    label = { Text(recurrenceChoiceLabel(type)) },
                )
            }
        }
        if (recurrence == RecurrenceType.CUSTOM_DAYS) {
            OutlinedTextField(
                value = interval.toString(),
                onValueChange = { raw ->
                    // Accept any Unicode decimal digits (e.g. Arabic-Indic ٠-٩), normalised to 0-9.
                    val digits = raw.mapNotNull { c -> Character.digit(c, 10).takeIf { it >= 0 } }.take(3)
                    val value = digits.fold(0) { acc, d -> acc * 10 + d }
                    interval = RecurrenceCalculator.clampInterval(if (digits.isEmpty()) RecurrenceType.MIN_CUSTOM_INTERVAL else value)
                },
                label = { Text(stringResource(R.string.field_interval_days)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(220.dp),
            )
        }

        // ---- Actions ----
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (existing != null) {
                TextButton(onClick = { showDeleteConfirm = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_delete))
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = requestClose) { Text(stringResource(R.string.action_cancel)) }
            Button(enabled = titleValid, onClick = { onSave(draft()) }) { Text(stringResource(R.string.action_save)) }
        }
    }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardConfirm = false
                    onCancel()
                }) { Text(stringResource(R.string.action_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) { Text(stringResource(R.string.action_keep_editing)) }
            },
        )
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = dueDate.toPickerMillis())
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { dueEpochDay = it.pickerMillisToLocalDate().toEpochDay() }
                    showDatePicker = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) { DatePicker(state = pickerState) }
    }

    if (showDeleteConfirm && existing != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete(existing.id)
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun PhotoPreview(pendingUri: Uri?, storedName: String?) {
    val context = LocalContext.current
    val stored = rememberStoredImage(if (pendingUri == null) storedName else null, ImageStorageManager.PREVIEW_PX)
    val picked by produceState<ImageBitmap?>(null, pendingUri) {
        value = pendingUri?.let { AppGraph.imageStorage(context).decodePreview(it)?.asImageBitmap() }
    }
    val bitmap = picked ?: stored
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = stringResource(R.string.cd_task_photo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(180.dp),
            )
        } else {
            CircularProgressIndicator()
        }
    }
}
