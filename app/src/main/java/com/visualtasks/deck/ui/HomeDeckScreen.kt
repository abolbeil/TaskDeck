package com.visualtasks.deck.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.visualtasks.deck.R
import com.visualtasks.deck.domain.IconPreset
import com.visualtasks.deck.domain.TimeBucket
import kotlin.math.absoluteValue

/** Timeframe tabs + swipeable card deck + complete control. */
@Composable
fun HomeDeckScreen(
    state: DeckUiState,
    onSelectBucket: (TimeBucket) -> Unit,
    onComplete: (TaskCardModel) -> Unit,
    onEdit: (TaskCardModel) -> Unit,
    onAddTask: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        BucketTabs(state = state, onSelectBucket = onSelectBucket)
        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.cards.isEmpty() -> EmptyDeck(bucket = state.selectedBucket, onAddTask = onAddTask)
            // Re-key per bucket so each timeframe starts at its first card.
            else -> key(state.selectedBucket) {
                CardDeck(cards = state.cards, onComplete = onComplete, onEdit = onEdit)
            }
        }
    }
}

@Composable
private fun BucketTabs(state: DeckUiState, onSelectBucket: (TimeBucket) -> Unit) {
    val buckets = TimeBucket.entries
    PrimaryScrollableTabRow(
        selectedTabIndex = buckets.indexOf(state.selectedBucket),
        edgePadding = 12.dp,
    ) {
        buckets.forEach { bucket ->
            val count = state.counts[bucket] ?: 0
            Tab(
                selected = bucket == state.selectedBucket,
                onClick = { onSelectBucket(bucket) },
                text = {
                    BadgedBox(
                        badge = {
                            if (count > 0) {
                                Badge(
                                    containerColor = if (bucket == TimeBucket.TODAY && state.cards.any { it.isOverdue } && bucket == state.selectedBucket) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                ) { Text(count.toString()) }
                            }
                        },
                    ) {
                        Text(bucketLabel(bucket), modifier = Modifier.padding(end = if (count > 0) 10.dp else 0.dp))
                    }
                },
            )
        }
    }
}

@Composable
private fun CardDeck(
    cards: List<TaskCardModel>,
    onComplete: (TaskCardModel) -> Unit,
    onEdit: (TaskCardModel) -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { cards.size })
    val view = LocalView.current
    val completeCurrent = {
        cards.getOrNull(pagerState.currentPage.coerceIn(0, (cards.size - 1).coerceAtLeast(0)))?.let {
            view.confirmHaptic()
            onComplete(it)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalPager(
            state = pagerState,
            key = { index -> cards[index].id },
            contentPadding = PaddingValues(horizontal = 36.dp, vertical = 16.dp),
            pageSpacing = 12.dp,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { page ->
            val card = cards[page]
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TaskCardItem(
                card = card,
                onClick = { onEdit(card) },
                onSwipeUpComplete = {
                    view.confirmHaptic()
                    onComplete(card)
                },
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxSize()
                    .graphicsLayer {
                        // Peek effect computed in the draw phase: no recomposition while swiping.
                        val offset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                            .absoluteValue.coerceIn(0f, 1f)
                        val scale = 1f - 0.08f * offset
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.35f * offset
                    },
            )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.card_index, pagerState.currentPage + 1, cards.size),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { completeCurrent() }) {
                Icon(Icons.Filled.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_complete))
            }
        }
        Text(
            text = stringResource(R.string.swipe_up_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
}

@Composable
private fun EmptyDeck(bucket: TimeBucket, onAddTask: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(IconPreset.GENERIC.drawableRes),
            contentDescription = null,
            modifier = Modifier.size(96.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = stringResource(R.string.empty_body, bucketLabel(bucket)),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(24.dp))
        FilledTonalButton(onClick = onAddTask) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.action_add_task))
        }
    }
}
