package com.visualtasks.deck.widget

import android.graphics.Bitmap
import com.visualtasks.deck.data.TaskEntity
import com.visualtasks.deck.domain.IconPreset
import com.visualtasks.deck.domain.RecurrenceType
import com.visualtasks.deck.domain.TimeBucket
import com.visualtasks.deck.domain.TimeBucketFilter
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale

/** Lightweight, bitmap-free description of what a widget instance should show. */
data class WidgetSelection(
    val bucket: TimeBucket,
    val index: Int,
    val count: Int,
    val today: LocalDate,
    val card: WidgetCard?,
)

data class WidgetCard(
    val taskId: Long,
    val title: String,
    val dueEpochDay: Long,
    val daysFromToday: Long,
    val recurrence: RecurrenceType,
    val interval: Int,
    val icon: IconPreset,
    val imageName: String?,
    val thumbName: String?,
)

/**
 * Selection + bounded RGB_565 hero image. When [slides] has more than one entry the widget
 * auto-plays through them (each slide is a complete card with its own index and actions).
 */
class WidgetModel(val selection: WidgetSelection, val hero: Bitmap?, val slides: List<WidgetModel> = emptyList())

object WidgetSelector {
    fun tasksFor(tasks: List<TaskEntity>, bucket: TimeBucket, today: LocalDate): List<TaskEntity> =
        TimeBucketFilter.filter(tasks, bucket, today, WeekFields.of(Locale.getDefault())) { it.id }

    /**
     * Up to [max] consecutive selections starting at the stored index (wrapping around), used as
     * auto-play slides. Each one carries its real index so taps on a slide act on that card.
     */
    fun slides(tasks: List<TaskEntity>, bucket: TimeBucket, storedIndex: Int, today: LocalDate, max: Int): List<WidgetSelection> {
        val list = tasksFor(tasks, bucket, today)
        if (list.size < 2) return emptyList()
        val start = storedIndex.coerceIn(0, list.lastIndex)
        return (0 until minOf(max, list.size)).map { offset -> selectFrom(list, bucket, (start + offset) % list.size, today) }
    }

    fun select(tasks: List<TaskEntity>, bucket: TimeBucket, storedIndex: Int, today: LocalDate): WidgetSelection =
        selectFrom(tasksFor(tasks, bucket, today), bucket, storedIndex, today)

    private fun selectFrom(list: List<TaskEntity>, bucket: TimeBucket, storedIndex: Int, today: LocalDate): WidgetSelection {
        val index = if (list.isEmpty()) 0 else storedIndex.coerceIn(0, list.lastIndex)
        val task = list.getOrNull(index)
        return WidgetSelection(
            bucket = bucket,
            index = index,
            count = list.size,
            today = today,
            card = task?.let {
                WidgetCard(
                    taskId = it.id,
                    title = it.title,
                    dueEpochDay = it.dueEpochDay,
                    daysFromToday = ChronoUnit.DAYS.between(today, it.dueDate),
                    recurrence = it.recurrence,
                    interval = it.recurrenceInterval,
                    icon = IconPreset.fromKey(it.iconKey),
                    imageName = it.imageName,
                    thumbName = it.thumbName,
                )
            },
        )
    }
}
