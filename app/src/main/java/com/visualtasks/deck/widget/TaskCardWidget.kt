package com.visualtasks.deck.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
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
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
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
import androidx.glance.text.TextAlign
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
 * Resizable home-screen widget showing one task card for the widget's selected section.
 *
 * Layout: the task photo fills the whole widget (or an accent gradient with the task icon),
 * a gradient scrim keeps text readable, the section chip and index sit on top, round frosted
 * previous/next buttons are vertically centred on the left and right edges, and the round
 * complete button sits bottom-right (top-right on short widgets).
 *
 * Android widgets cannot receive swipe gestures, hence explicit navigation buttons.
 *
 * Data flow: Room (open tasks) + DataStore (this widget's section/index) are combined into a
 * bitmap-free [WidgetSelection] on [Dispatchers.Default]; only when the selection changes is a
 * single bounded RGB_565 hero image (≤ 480 px, ≤ 450 KB) decoded on [Dispatchers.IO].
 */
class TaskCardWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, TALL, LARGE))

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
                val card = selection.card
                val hero = card?.let { images.loadWidgetHero(it.imageName, it.thumbName) }
                WidgetModel(selection, hero)
            }
            .flowOn(Dispatchers.IO)
    }

    companion object {
        private val SMALL = DpSize(140.dp, 110.dp)
        private val WIDE = DpSize(250.dp, 110.dp)
        private val TALL = DpSize(140.dp, 200.dp)
        private val LARGE = DpSize(250.dp, 200.dp)
    }
}

private val White = ColorProvider(Color.White)
private val WhiteSoft = ColorProvider(Color(0xD9FFFFFF))

@Composable
private fun WidgetContent(model: WidgetModel) {
    val context = LocalContext.current
    val size = LocalSize.current
    val selection = model.selection
    val card = selection.card
    val short = size.height < 160.dp
    val narrow = size.width < 200.dp
    val openApp: Action = actionStartActivity<MainActivity>()

    val positionParams = actionParametersOf(
        WidgetActionKeys.ShownBucket to selection.bucket.storageKey,
        WidgetActionKeys.ShownIndex to selection.index,
    )
    val completeAction = card?.let {
        actionRunCallback<CompleteTaskAction>(
            actionParametersOf(
                WidgetActionKeys.ShownBucket to selection.bucket.storageKey,
                WidgetActionKeys.ShownIndex to selection.index,
                WidgetActionKeys.TaskId to it.taskId,
                WidgetActionKeys.ShownDueEpochDay to it.dueEpochDay,
            ),
        )
    }

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(24.dp)
            .background(ImageProvider(R.drawable.widget_card_bg)),
    ) {
        // ---- Layer 1: full-bleed photo (or the accent gradient already drawn above) ----
        if (model.hero != null) {
            Image(
                provider = ImageProvider(model.hero),
                contentDescription = context.getString(R.string.cd_task_photo),
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.fillMaxSize().clickable(openApp),
            )
        } else {
            Box(modifier = GlanceModifier.fillMaxSize().clickable(openApp)) {}
        }

        // ---- Layer 2: readability scrim ----
        Box(modifier = GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_scrim))) {}

        // ---- Layer 3: content ----
        Column(modifier = GlanceModifier.fillMaxSize().padding(10.dp)) {
            // Top row: section chip (cycles), index pill / small complete button
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val label = context.getString(selection.bucket.widgetLabelRes())
                val chipText = if (short && selection.count > 0) {
                    label + "  " + context.getString(R.string.card_index, selection.index + 1, selection.count)
                } else {
                    label
                }
                Pill(
                    text = "$chipText  ▾",
                    background = R.drawable.widget_chip_bg,
                    fontSize = 13.sp,
                    bold = true,
                    modifier = GlanceModifier
                        .clickable(actionRunCallback<CycleTimeframeAction>(positionParams))
                        .semantics { contentDescription = context.getString(R.string.action_change_timeframe) },
                )
                Spacer(GlanceModifier.defaultWeight())
                if (short && completeAction != null) {
                    CompleteButton(size = 32.dp, iconSize = 18.dp, action = completeAction)
                } else if (!short && selection.count > 0) {
                    Pill(
                        text = context.getString(R.string.card_index, selection.index + 1, selection.count),
                        background = R.drawable.widget_chip_bg,
                        fontSize = 12.sp,
                        bold = false,
                    )
                }
            }

            // Middle: icon (no photo) and edge-centred navigation buttons
            Box(
                modifier = GlanceModifier.defaultWeight().fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    card == null -> Text(
                        text = context.getString(R.string.widget_empty),
                        style = TextStyle(color = White, fontSize = 15.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
                        modifier = GlanceModifier.padding(horizontal = 8.dp),
                    )
                    model.hero == null -> {
                        val halo = if (short) 40.dp else if (narrow) 64.dp else 84.dp
                        Box(
                            modifier = GlanceModifier.size(halo).background(ImageProvider(R.drawable.widget_icon_halo)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                provider = ImageProvider(card.icon.drawableRes),
                                contentDescription = context.getString(R.string.cd_task_icon),
                                modifier = GlanceModifier.size(halo * 0.62f),
                            )
                        }
                    }
                }
                if (selection.count > 1) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().fillMaxHeight(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NavButton(
                            icon = R.drawable.ic_widget_prev,
                            description = context.getString(R.string.action_previous),
                            action = actionRunCallback<PreviousCardAction>(positionParams),
                            size = if (short) 30.dp else 38.dp,
                        )
                        Spacer(GlanceModifier.defaultWeight())
                        NavButton(
                            icon = R.drawable.ic_widget_next,
                            description = context.getString(R.string.action_next),
                            action = actionRunCallback<NextCardAction>(positionParams),
                            size = if (short) 30.dp else 38.dp,
                        )
                    }
                }
            }

            // Bottom: badges + title (+ complete button on taller widgets)
            if (card != null) {
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        if (!short) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Pill(
                                    text = dueLabel(context, card.daysFromToday),
                                    background = if (card.daysFromToday < 0) R.drawable.widget_badge_overdue_bg else R.drawable.widget_badge_bg,
                                    fontSize = 11.sp,
                                    bold = true,
                                )
                                if (card.recurrence != RecurrenceType.NONE && !narrow) {
                                    Spacer(GlanceModifier.width(6.dp))
                                    Pill(
                                        text = "↻ " + recurrenceLabel(context, card.recurrence, card.interval),
                                        background = R.drawable.widget_badge_bg,
                                        fontSize = 11.sp,
                                        bold = false,
                                    )
                                }
                            }
                            Spacer(GlanceModifier.height(6.dp))
                        }
                        Text(
                            text = card.title,
                            style = TextStyle(
                                color = White,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (short) 14.sp else if (narrow) 16.sp else 20.sp,
                            ),
                            maxLines = if (short) 1 else 2,
                        )
                        if (short) {
                            Text(
                                text = dueLabel(context, card.daysFromToday),
                                style = TextStyle(
                                    color = if (card.daysFromToday < 0) ColorProvider(Color(0xFFFF8A80)) else WhiteSoft,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                    if (!short && completeAction != null) {
                        Spacer(GlanceModifier.width(10.dp))
                        CompleteButton(size = if (narrow) 44.dp else 52.dp, iconSize = if (narrow) 22.dp else 26.dp, action = completeAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(
    text: String,
    background: Int,
    fontSize: TextUnit,
    bold: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    Box(
        modifier = modifier
            .background(ImageProvider(background))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = TextStyle(color = White, fontSize = fontSize, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium),
            maxLines = 1,
        )
    }
}

@Composable
private fun NavButton(icon: Int, description: String, action: Action, size: Dp) {
    Box(
        modifier = GlanceModifier
            .size(size)
            .background(ImageProvider(R.drawable.widget_btn_circle))
            .clickable(action)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = description,
            colorFilter = ColorFilter.tint(White),
            modifier = GlanceModifier.size(size * 0.5f),
        )
    }
}

@Composable
private fun CompleteButton(size: Dp, iconSize: Dp, action: Action) {
    val description = LocalContext.current.getString(R.string.action_complete)
    Box(
        modifier = GlanceModifier
            .size(size)
            .background(ImageProvider(R.drawable.widget_fab_bg))
            .clickable(action)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_check),
            contentDescription = description,
            colorFilter = ColorFilter.tint(White),
            modifier = GlanceModifier.size(iconSize),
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
