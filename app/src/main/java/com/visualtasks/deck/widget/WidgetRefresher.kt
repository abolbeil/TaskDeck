package com.visualtasks.deck.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.visualtasks.deck.util.SafeLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coalesces widget refresh requests: any burst of data changes (rapid completes, undo, edits)
 * inside [DEBOUNCE_MS] produces exactly one `updateAll()` pass, executed by a single long-lived
 * consumer coroutine — never overlapping passes.
 *
 * Holds only the application context.
 */
object WidgetRefresher {
    private const val TAG = "WidgetRefresher"
    private const val DEBOUNCE_MS = 400L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val requests = Channel<Context>(Channel.CONFLATED)

    /** Serialises widget state mutations from action callbacks and refresh passes. */
    val mutex = Mutex()

    init {
        scope.launch {
            for (appContext in requests) {
                delay(DEBOUNCE_MS)
                // Drain anything that arrived during the debounce window.
                var latest = appContext
                while (true) latest = requests.tryReceive().getOrNull() ?: break
                try {
                    mutex.withLock { TaskCardWidget().updateAll(latest) }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    SafeLog.w(TAG, "Widget refresh failed")
                }
            }
        }
    }

    fun requestRefresh(context: Context) {
        requests.trySend(context.applicationContext)
    }

    /** Fire-and-forget helper for best-effort background work (e.g. receiver cleanup). */
    fun launchBackground(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                SafeLog.w(TAG, "Background widget task failed")
            }
        }
    }
}
