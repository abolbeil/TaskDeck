package com.visualtasks.deck.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import com.visualtasks.deck.R
import com.visualtasks.deck.data.AppGraph
import com.visualtasks.deck.data.ImageStorageManager
import com.visualtasks.deck.domain.IconPreset
import com.visualtasks.deck.domain.RecurrenceType
import com.visualtasks.deck.domain.TimeBucket
import kotlinx.coroutines.launch

/**
 * A single visual task card. The swipe-up-to-complete gesture animates only a graphics layer
 * (translationY / alpha) so dragging never triggers recomposition.
 */
@Composable
fun TaskCardItem(
    card: TaskCardModel,
    onClick: () -> Unit,
    onSwipeUpComplete: () -> Unit,
    modifier: Modifier = Modifier,
    swipeEnabled: Boolean = true,
    /** Copies the note to the clipboard; shows a small copy icon next to the note when set. */
    onCopyNote: (() -> Unit)? = null,
    /** Content of the slanted corner tab at the card's top-end corner (e.g. a ⋮ menu). */
    cornerAction: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    val thresholdPx = with(density) { 120.dp.toPx() }
    val offsetY = remember(card.id) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val completeLabel = stringResource(R.string.action_complete)

    ElevatedCard(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        modifier = modifier
            .graphicsLayer {
                translationY = offsetY.value
                alpha = 1f - (-offsetY.value / (thresholdPx * 2.5f)).coerceIn(0f, 0.6f)
            }
            // Screen-reader / switch-access alternative to the swipe gesture (WCAG 2.5.1, 2.5.7).
            .semantics {
                if (swipeEnabled) {
                    customActions = listOf(
                        CustomAccessibilityAction(completeLabel) {
                            onSwipeUpComplete()
                            true
                        },
                    )
                }
            }
            .pointerInput(card.id, swipeEnabled) {
                if (!swipeEnabled) return@pointerInput
                detectVerticalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (offsetY.value < -thresholdPx) {
                                onSwipeUpComplete()
                                offsetY.snapTo(0f)
                            } else {
                                offsetY.animateTo(0f, spring())
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offsetY.animateTo(0f, spring()) } },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        // Only upward travel; resist downward pulls.
                        val next = (offsetY.value + dragAmount).coerceIn(-thresholdPx * 2f, 0f)
                        scope.launch { offsetY.snapTo(next) }
                    },
                )
            },
    ) {
      Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TaskVisual(
                imageName = card.imageName,
                icon = card.icon,
                iconSize = 120.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
            )
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (card.note.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(
                            text = card.note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(top = 2.dp),
                        )
                        if (onCopyNote != null) {
                            // Small visible icon, full 48dp touch target.
                            IconButton(onClick = onCopyNote, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_copy),
                                    contentDescription = stringResource(R.string.action_copy_note),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    if (card.isArchived) Tag(text = stringResource(R.string.bucket_archived)) else DueBadge(card.daysFromToday)
                    if (card.recurrence != RecurrenceType.NONE) {
                        Tag(text = stringResource(R.string.recurrence_tag, recurrenceLabel(card.recurrence, card.recurrenceInterval)))
                    }
                }
            }
        }
        if (cornerAction != null) {
            CornerTab(Modifier.align(Alignment.TopEnd)) { cornerAction() }
        }
      }
    }
}

/**
 * Slanted tab in the card's top-end corner: the start edge is cut at an angle, so the action
 * reads as a deliberate "flag" on top of the photo rather than a floating icon. Mirrors in RTL.
 */
private val CornerTabShape = GenericShape { size, layoutDirection ->
    val cut = size.height * 0.55f
    if (layoutDirection == LayoutDirection.Ltr) {
        moveTo(0f, 0f)
        lineTo(size.width, 0f)
        lineTo(size.width, size.height)
        lineTo(cut, size.height)
    } else {
        moveTo(0f, 0f)
        lineTo(size.width, 0f)
        lineTo(size.width - cut, size.height)
        lineTo(0f, size.height)
    }
    close()
}

@Composable
private fun CornerTab(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = CornerTabShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shadowElevation = 6.dp,
        modifier = modifier
            .width(84.dp)
            .height(56.dp),
    ) {
        Box(contentAlignment = Alignment.CenterEnd, modifier = Modifier.padding(end = 4.dp)) { content() }
    }
}

/** Photo (bounded, decoded off-main-thread) or built-in vector icon. */
@Composable
fun TaskVisual(
    imageName: String?,
    icon: IconPreset,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    maxPx: Int = ImageStorageManager.MAX_CARD_PX,
) {
    val bitmap = rememberStoredImage(imageName, maxPx)
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = stringResource(R.string.cd_task_photo),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Image(
                painter = painterResource(icon.drawableRes),
                contentDescription = stringResource(icon.labelRes),
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
fun rememberStoredImage(imageName: String?, maxPx: Int): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, imageName, maxPx) {
        value = imageName?.let { AppGraph.imageStorage(context).loadForDisplay(it, maxPx)?.asImageBitmap() }
    }
    return bitmap
}

@Composable
fun DueBadge(daysFromToday: Long) {
    val overdue = daysFromToday < 0
    val text = when {
        overdue -> stringResource(R.string.overdue_days, -daysFromToday)
        daysFromToday == 0L -> stringResource(R.string.due_today)
        daysFromToday == 1L -> stringResource(R.string.due_tomorrow)
        else -> pluralStringResource(R.plurals.due_in_days, daysFromToday.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), daysFromToday)
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = if (overdue) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        contentColor = if (overdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Text(
            text = if (overdue) stringResource(R.string.overdue_badge, text) else text,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun Tag(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun recurrenceLabel(type: RecurrenceType, interval: Int): String = when (type) {
    RecurrenceType.NONE -> stringResource(R.string.recurrence_none)
    RecurrenceType.DAILY -> stringResource(R.string.recurrence_daily)
    RecurrenceType.WEEKLY -> stringResource(R.string.recurrence_weekly)
    RecurrenceType.MONTHLY -> stringResource(R.string.recurrence_monthly)
    RecurrenceType.YEARLY -> stringResource(R.string.recurrence_yearly)
    RecurrenceType.CUSTOM_DAYS -> pluralStringResource(R.plurals.recurrence_custom_tag, interval, interval)
}

@Composable
fun recurrenceChoiceLabel(type: RecurrenceType): String = when (type) {
    RecurrenceType.CUSTOM_DAYS -> stringResource(R.string.recurrence_custom)
    else -> recurrenceLabel(type, 1)
}

@Composable
fun bucketLabel(bucket: TimeBucket): String = stringResource(
    when (bucket) {
        TimeBucket.OVERDUE -> R.string.bucket_overdue
        TimeBucket.LATER -> R.string.bucket_later
        TimeBucket.ARCHIVED -> R.string.bucket_archived
        TimeBucket.TODAY -> R.string.bucket_today
        TimeBucket.TOMORROW -> R.string.bucket_tomorrow
        TimeBucket.THIS_WEEK -> R.string.bucket_week
        TimeBucket.NEXT_WEEK -> R.string.bucket_next_week
        TimeBucket.THIS_MONTH -> R.string.bucket_month
        TimeBucket.NEXT_MONTH -> R.string.bucket_next_month
    },
)

/** Subtle confirmation haptic (CONFIRM on Android 11+, a light tick before). */
fun View.confirmHaptic() {
    performHapticFeedback(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
    )
}
