package com.visualtasks.deck.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.visualtasks.deck.R
import com.visualtasks.deck.data.AppGraph
import com.visualtasks.deck.domain.RecurrenceType
import com.visualtasks.deck.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Resizable home-screen widget showing one task card for the widget's selected timeframe.
 *
 * Data flow: Room (active tasks) + DataStore (this widget's bucket/index) are combined into a
 * bitmap-free [WidgetSelection] on [Dispatchers.Default]; only when the selection actually
 * changes is a single bounded RGB_565 thumbnail decoded on [Dispatchers.IO]. The RemoteViews
 * payload therefore contains at most one ≤ 253 KB bitmap.
 */
class TaskCardWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val modelFlow = modelFlow(context, appWidgetId)
        val initial = modelFlow.first()
        provideContent {
            val model by modelFlow.collectAsState(initial)
            GlanceTheme {
                WidgetContent(model)
            }
        }
    }

    private fun modelFlow(context: Context, appWidgetId: Int): Flow<WidgetModel> {
        val repository = AppGraph.repository(context)
        val store = AppGraph.widgetStateStore(context)
        val images = AppGraph.imageStorage(context)
        return combine(repository.activeTasks, store.observe(appWidgetId)) { tasks, state ->
            WidgetSelector.select(tasks, state.bucket, state.index, repository.today())
        }
            .flowOn(Dispatchers.Default)
            .distinctUntilChanged()
            .map { selection ->
                val thumb = selection.card?.thumbName?.let { images.loadWidgetThumbnail(it) }
                WidgetModel(selection, thumb)
            }
            .flowOn(Dispatchers.IO)
    }

    companion object {
        private val SMALL = DpSize(140.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)
        private val LARGE = DpSize(250.dp, 220.dp)
    }
}

@Composable
private fun WidgetContent(model: WidgetModel) {
    val context = LocalContext.current
    val size = LocalSize.current
    val selection = model.selection
    val card = selection.card
    val compact = size.width < 200.dp
    val tall = size.height >= 200.dp

    val positionParams = actionParametersOf(
        WidgetActionKeys.ShownBucket to selection.bucket.storageKey,
        WidgetActionKeys.ShownIndex to selection.index,
    )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(10.dp),
    ) {
        // Header: timeframe selector + index indicator
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = GlanceModifier
                    .background(GlanceTheme.colors.primary)
                    .cornerRadius(12.dp)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clickable(actionRunCallback<CycleTimeframeAction>(positionParams))
                    .semantics { contentDescription = context.getString(R.string.action_change_timeframe) },
            ) {
                Text(
                    text = context.getString(selection.bucket.widgetLabelRes()) + "  ▸",
                    style = TextStyle(color = GlanceTheme.colors.onPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.defaultWeight())
            if (selection.count > 0) {
                Text(
                    text = context.getString(R.string.card_index, selection.index + 1, selection.count),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                )
            }
        }

        Spacer(GlanceModifier.height(6.dp))

        if (card == null) {
            Box(
                modifier = GlanceModifier.defaultWeight().fillMaxWidth().clickable(actionStartActivity<MainActivity>()),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = context.getString(R.string.widget_empty),
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                )
            }
        } else {
            CardBody(model, card, compact = compact, tall = tall)
        }

        if (card != null) {
            Spacer(GlanceModifier.height(6.dp))
            Controls(selection, card, positionParams)
        }
    }
}

@Composable
private fun ColumnScope.CardBody(model: WidgetModel, card: WidgetCard, compact: Boolean, tall: Boolean) {
    val context = LocalContext.current
    val visualSize = when {
        tall -> 96.dp
        compact -> 44.dp
        else -> 60.dp
    }
    val imageProvider = model.thumbnail?.let { ImageProvider(it) } ?: ImageProvider(card.icon.drawableRes)
    val isPhoto = model.thumbnail != null

    Row(
        modifier = GlanceModifier
            .defaultWeight()
            .fillMaxWidth()
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .size(visualSize)
                .background(GlanceTheme.colors.secondaryContainer)
                .cornerRadius(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = imageProvider,
                contentDescription = context.getString(if (isPhoto) R.string.cd_task_photo else R.string.cd_task_icon),
                contentScale = if (isPhoto) ContentScale.Crop else ContentScale.Fit,
                modifier = if (isPhoto) GlanceModifier.size(visualSize).cornerRadius(14.dp) else GlanceModifier.size(visualSize * 0.7f),
            )
        }
        Spacer(GlanceModifier.width(8.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = card.title,
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Bold, fontSize = if (compact) 14.sp else 16.sp),
                maxLines = if (tall) 3 else 2,
            )
            Text(
                text = dueLabel(context, card.daysFromToday),
                style = TextStyle(
                    color = if (card.daysFromToday < 0) GlanceTheme.colors.error else GlanceTheme.colors.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            if (card.recurrence != RecurrenceType.NONE && !compact) {
                Text(
                    text = "↻ " + recurrenceLabel(context, card.recurrence, card.interval),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Controls(selection: WidgetSelection, card: WidgetCard, positionParams: ActionParameters) {
    val context = LocalContext.current
    val completeParams = actionParametersOf(
        WidgetActionKeys.ShownBucket to selection.bucket.storageKey,
        WidgetActionKeys.ShownIndex to selection.index,
        WidgetActionKeys.TaskId to card.taskId,
        WidgetActionKeys.ShownDueEpochDay to card.dueEpochDay,
    )
    val navEnabled = selection.count > 1
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlButton(
            icon = R.drawable.ic_widget_prev,
            description = context.getString(R.string.action_previous),
            background = GlanceTheme.colors.secondaryContainer,
            tint = if (navEnabled) GlanceTheme.colors.onSecondaryContainer else ColorProvider(Color(0x66888888)),
            modifier = if (navEnabled) GlanceModifier.clickable(actionRunCallback<PreviousCardAction>(positionParams)) else GlanceModifier,
        )
        Spacer(GlanceModifier.width(12.dp))
        ControlButton(
            icon = R.drawable.ic_widget_check,
            description = context.getString(R.string.action_complete),
            background = GlanceTheme.colors.primary,
            tint = GlanceTheme.colors.onPrimary,
            modifier = GlanceModifier.clickable(actionRunCallback<CompleteTaskAction>(completeParams)),
            wide = true,
        )
        Spacer(GlanceModifier.width(12.dp))
        ControlButton(
            icon = R.drawable.ic_widget_next,
            description = context.getString(R.string.action_next),
            background = GlanceTheme.colors.secondaryContainer,
            tint = if (navEnabled) GlanceTheme.colors.onSecondaryContainer else ColorProvider(Color(0x66888888)),
            modifier = if (navEnabled) GlanceModifier.clickable(actionRunCallback<NextCardAction>(positionParams)) else GlanceModifier,
        )
    }
}

@Composable
private fun ControlButton(
    icon: Int,
    description: String,
    background: ColorProvider,
    tint: ColorProvider,
    modifier: GlanceModifier,
    wide: Boolean = false,
) {
    Box(
        modifier = modifier
            .width(if (wide) 64.dp else 40.dp)
            .height(36.dp)
            .background(background)
            .cornerRadius(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = description,
            colorFilter = ColorFilter.tint(tint),
            modifier = GlanceModifier.size(20.dp),
        )
    }
}

internal fun dueLabel(context: Context, daysFromToday: Long): String = when {
    daysFromToday < 0 -> context.getString(R.string.overdue_days, -daysFromToday)
    daysFromToday == 0L -> context.getString(R.string.due_today)
    daysFromToday == 1L -> context.getString(R.string.due_tomorrow)
    else -> context.resources.getQuantityString(R.plurals.due_in_days, daysFromToday.toQuantity(), daysFromToday)
}

internal fun recurrenceLabel(context: Context, type: RecurrenceType, interval: Int): String = when (type) {
    RecurrenceType.NONE -> context.getString(R.string.recurrence_none)
    RecurrenceType.DAILY -> context.getString(R.string.recurrence_daily)
    RecurrenceType.WEEKLY -> context.getString(R.string.recurrence_weekly)
    RecurrenceType.MONTHLY -> context.getString(R.string.recurrence_monthly)
    RecurrenceType.YEARLY -> context.getString(R.string.recurrence_yearly)
    RecurrenceType.CUSTOM_DAYS -> context.resources.getQuantityString(R.plurals.recurrence_custom_tag, interval, interval)
}

private fun Long.toQuantity(): Int = coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
