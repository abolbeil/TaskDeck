package com.visualtasks.deck.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.visualtasks.deck.data.AppGraph
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

/**
 * Resumes widget auto-play one minute after the user's last tap on a widget.
 * Each tap replaces the pending request, so this runs once per burst of interaction.
 */
class WidgetAutoPlayResumeWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (AppGraph.widgetStateStore(context).resumeAllAutoPlay()) {
            WidgetRefresher.mutex.withLock { TaskCardWidget().updateAll(context) }
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_NAME = "widget_autoplay_resume"
        private const val RESUME_AFTER_SECONDS = 60L

        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<WidgetAutoPlayResumeWorker>()
                .setInitialDelay(RESUME_AFTER_SECONDS, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
