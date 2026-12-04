package com.visualtasks.deck.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.visualtasks.deck.data.AppGraph
import com.visualtasks.deck.work.DailyRolloverWorker

/** The only exported receiver; Glance validates incoming APPWIDGET_* broadcasts itself. */
class TaskCardWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TaskCardWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        DailyRolloverWorker.schedule(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        // Best effort; the daily worker also garbage-collects state of removed widgets.
        val ids = appWidgetIds.copyOf()
        val app = context.applicationContext
        WidgetRefresher.launchBackground { AppGraph.widgetStateStore(app).clear(ids) }
    }
}
