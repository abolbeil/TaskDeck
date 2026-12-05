package com.visualtasks.deck.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import com.visualtasks.deck.data.AppGraph
import com.visualtasks.deck.data.WidgetStateStore
import com.visualtasks.deck.domain.TimeBucket
import kotlinx.coroutines.sync.withLock

/** Typed keys for widget action parameters. */
object WidgetActionKeys {
    val ShownIndex = ActionParameters.Key<Int>("shown_index")
    val ShownBucket = ActionParameters.Key<String>("shown_bucket")
    val TaskId = ActionParameters.Key<Long>("task_id")
    val ShownDueEpochDay = ActionParameters.Key<Long>("shown_due")
}

/**
 * Shared validation for all widget callbacks. Anything malformed (unknown widget, mismatched
 * timeframe, out-of-range index, unknown task) is ignored and the widget is simply re-rendered
 * from the authoritative Room/DataStore state.
 */
private object WidgetActionGuard {
    suspend fun appWidgetId(context: Context, glanceId: GlanceId): Int? = try {
        GlanceAppWidgetManager(context).getAppWidgetId(glanceId).takeIf { WidgetStateStore.isValidId(it) }
    } catch (_: IllegalArgumentException) {
        null
    }

    /** True when the parameters describe exactly what this widget currently shows. */
    fun matchesShownState(parameters: ActionParameters, state: WidgetStateStore.WidgetState, count: Int): Boolean {
        val shownBucket = parameters[WidgetActionKeys.ShownBucket] ?: return false
        val shownIndex = parameters[WidgetActionKeys.ShownIndex] ?: return false
        if (shownBucket != state.bucket.storageKey) return false
        if (count <= 0 || shownIndex !in 0 until count) return false
        return true
    }
}

private suspend fun navigate(context: Context, glanceId: GlanceId, parameters: ActionParameters, step: Int) {
    val appWidgetId = WidgetActionGuard.appWidgetId(context, glanceId) ?: return
    val store = AppGraph.widgetStateStore(context)
    val repository = AppGraph.repository(context)
    WidgetRefresher.mutex.withLock {
        val state = store.get(appWidgetId)
        val count = WidgetSelector.tasksFor(repository.getActiveTasks(), state.bucket, repository.today()).size
        if (WidgetActionGuard.matchesShownState(parameters, state, count)) {
            val shown = parameters[WidgetActionKeys.ShownIndex] ?: 0
            store.update(appWidgetId) { it.copy(index = Math.floorMod(shown + step, count), paused = true) }
            WidgetAutoPlayResumeWorker.schedule(context)
        }
        TaskCardWidget().update(context, glanceId)
    }
}

class PreviousCardAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        navigate(context, glanceId, parameters, step = -1)
}

class NextCardAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        navigate(context, glanceId, parameters, step = +1)
}

class CycleTimeframeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val appWidgetId = WidgetActionGuard.appWidgetId(context, glanceId) ?: return
        val store = AppGraph.widgetStateStore(context)
        WidgetRefresher.mutex.withLock {
            val shownBucket = parameters[WidgetActionKeys.ShownBucket]
            val current = store.get(appWidgetId)
            // Ignore stale taps that refer to a timeframe the widget no longer shows.
            if (shownBucket == null || shownBucket == current.bucket.storageKey) {
                store.update(appWidgetId) { WidgetStateStore.WidgetState(bucket = it.bucket.nextForWidget(), index = 0, paused = true) }
                WidgetAutoPlayResumeWorker.schedule(context)
            }
            TaskCardWidget().update(context, glanceId)
        }
    }
}

class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val appWidgetId = WidgetActionGuard.appWidgetId(context, glanceId) ?: return
        val taskId = parameters[WidgetActionKeys.TaskId]?.takeIf { it > 0 } ?: return
        val shownDue = parameters[WidgetActionKeys.ShownDueEpochDay] ?: return
        val store = AppGraph.widgetStateStore(context)
        val repository = AppGraph.repository(context)

        // Rapid repeated taps: if another widget mutation is in flight, drop this tap.
        if (!WidgetRefresher.mutex.tryLock()) return
        try {
            val state = store.get(appWidgetId)
            val today = repository.today()
            val list = WidgetSelector.tasksFor(repository.getActiveTasks(), state.bucket, today)
            val shownIndex = parameters[WidgetActionKeys.ShownIndex] ?: -1
            val valid = WidgetActionGuard.matchesShownState(parameters, state, list.size) &&
                list.getOrNull(shownIndex)?.id == taskId
            if (valid) {
                repository.completeTask(taskId, expectedDueEpochDay = shownDue)
                val newCount = WidgetSelector.tasksFor(repository.getActiveTasks(), state.bucket, today).size
                store.update(appWidgetId) {
                    it.copy(index = if (newCount == 0) 0 else shownIndex.coerceIn(0, newCount - 1), paused = true)
                }
                WidgetAutoPlayResumeWorker.schedule(context)
            }
            TaskCardWidget().update(context, glanceId)
        } finally {
            WidgetRefresher.mutex.unlock()
        }
    }
}

/** Helper for the bucket labels used on the widget. */
internal fun TimeBucket.widgetLabelRes(): Int = when (this) {
    TimeBucket.OVERDUE -> com.visualtasks.deck.R.string.bucket_overdue
    TimeBucket.TODAY -> com.visualtasks.deck.R.string.bucket_today_short
    TimeBucket.TOMORROW -> com.visualtasks.deck.R.string.bucket_tomorrow
    TimeBucket.THIS_WEEK -> com.visualtasks.deck.R.string.bucket_week_short
    TimeBucket.NEXT_WEEK -> com.visualtasks.deck.R.string.bucket_next_week
    TimeBucket.THIS_MONTH -> com.visualtasks.deck.R.string.bucket_month_short
    TimeBucket.NEXT_MONTH -> com.visualtasks.deck.R.string.bucket_next_month_short
    TimeBucket.LATER -> com.visualtasks.deck.R.string.bucket_later
    TimeBucket.ARCHIVED -> com.visualtasks.deck.R.string.bucket_archived
}
