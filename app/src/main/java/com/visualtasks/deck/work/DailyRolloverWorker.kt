package com.visualtasks.deck.work

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.visualtasks.deck.data.AppGraph
import com.visualtasks.deck.util.SafeLog
import com.visualtasks.deck.widget.TaskCardWidget
import com.visualtasks.deck.widget.WidgetRefresher
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Lightweight once-a-day maintenance:
 *  1. re-renders widgets so their timeframe buckets roll over to the new day;
 *  2. deletes orphaned image files;
 *  3. drops DataStore state of widgets that were removed.
 *
 * Scheduled as a single unique periodic job (KEEP) through JobScheduler: it runs in a maintenance
 * window, never wakes the device with alarms, and requires battery-not-low.
 */
class DailyRolloverWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return try {
            val repository = AppGraph.repository(context)
            repository.pruneOrphanImages()
            val ids = GlanceAppWidgetManager(context).getGlanceIds(TaskCardWidget::class.java)
                .map { GlanceAppWidgetManager(context).getAppWidgetId(it) }
                .toSet()
            AppGraph.widgetStateStore(context).retainOnly(ids)
            WidgetRefresher.mutex.withLock { TaskCardWidget().updateAll(context) }
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            SafeLog.w(TAG, "Daily rollover failed")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "DailyRollover"
        const val UNIQUE_NAME = "daily_rollover"

        fun schedule(context: Context) {
            val now = ZonedDateTime.now()
            val nextMidnight = LocalDate.now().plusDays(1).atStartOfDay(now.zone).plusMinutes(5)
            val initialDelay = Duration.between(now, nextMidnight).toMillis().coerceAtLeast(0)
            val request = PeriodicWorkRequestBuilder<DailyRolloverWorker>(1, TimeUnit.DAYS, 1, TimeUnit.HOURS)
                .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
