package com.visualtasks.deck.data

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.visualtasks.deck.domain.TimeBucket
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.taskDeckPrefs: DataStore<Preferences> by preferencesDataStore(name = "taskdeck_prefs")

/**
 * Per-widget (timeframe + card index) and app-level preferences, stored with Jetpack DataStore.
 * Every read clamps/validates values so a corrupted file can never produce an invalid state.
 */
class WidgetStateStore(context: Context) {

    private val dataStore = context.applicationContext.taskDeckPrefs

    /** [paused]: the user tapped the widget, so auto-play holds on the current card for a while. */
    data class WidgetState(val bucket: TimeBucket = TimeBucket.TODAY, val index: Int = 0, val paused: Boolean = false)

    fun observe(appWidgetId: Int): Flow<WidgetState> =
        dataStore.data.map { readState(it, appWidgetId) }.distinctUntilChanged()

    suspend fun get(appWidgetId: Int): WidgetState = observe(appWidgetId).first()

    /** Atomic read-modify-write. Invalid widget ids are ignored. */
    suspend fun update(appWidgetId: Int, transform: (WidgetState) -> WidgetState): WidgetState? {
        if (!isValidId(appWidgetId)) return null
        var result: WidgetState? = null
        dataStore.edit { prefs ->
            val updated = transform(readState(prefs, appWidgetId)).let { it.copy(index = it.index.coerceAtLeast(0)) }
            prefs[bucketKey(appWidgetId)] = updated.bucket.storageKey
            prefs[indexKey(appWidgetId)] = updated.index
            prefs[pausedKey(appWidgetId)] = updated.paused
            result = updated
        }
        return result
    }

    suspend fun clear(appWidgetIds: IntArray) {
        dataStore.edit { prefs ->
            appWidgetIds.forEach { id ->
                prefs.remove(bucketKey(id))
                prefs.remove(indexKey(id))
                prefs.remove(pausedKey(id))
            }
        }
    }

    /** Removes state of widgets that no longer exist. */
    suspend fun retainOnly(validIds: Set<Int>) {
        dataStore.edit { prefs ->
            prefs.asMap().keys
                .filter { it.name.startsWith(WIDGET_PREFIX) }
                .filter { key -> key.name.substringAfterLast('_').toIntOrNull()?.let { it !in validIds } ?: true }
                .forEach { prefs.remove(it) }
        }
    }

    val appSelectedBucket: Flow<TimeBucket> =
        dataStore.data.map { TimeBucket.fromStorageKey(it[APP_BUCKET]) }.distinctUntilChanged()

    suspend fun setAppSelectedBucket(bucket: TimeBucket) {
        dataStore.edit { it[APP_BUCKET] = bucket.storageKey }
    }

    /** Raw appearance keys; the UI layer maps (and validates) them into theme enums. */
    data class AppearanceKeys(val mode: String?, val palette: String?, val pureBlack: Boolean)

    val appearance: Flow<AppearanceKeys> = dataStore.data
        .map { AppearanceKeys(it[THEME_MODE], it[THEME_PALETTE], it[THEME_PURE_BLACK] ?: false) }
        .distinctUntilChanged()

    suspend fun setAppearance(mode: String, palette: String, pureBlack: Boolean) {
        dataStore.edit {
            it[THEME_MODE] = mode
            it[THEME_PALETTE] = palette
            it[THEME_PURE_BLACK] = pureBlack
        }
    }

    /** Resumes auto-play on every widget. Returns true if any widget was paused. */
    suspend fun resumeAllAutoPlay(): Boolean {
        var changed = false
        dataStore.edit { prefs ->
            prefs.asMap().keys
                .filter { it.name.startsWith(PAUSED_PREFIX) }
                .forEach { key ->
                    @Suppress("UNCHECKED_CAST")
                    val k = key as Preferences.Key<Boolean>
                    if (prefs[k] == true) {
                        prefs[k] = false
                        changed = true
                    }
                }
        }
        return changed
    }

    private fun readState(prefs: Preferences, appWidgetId: Int): WidgetState {
        if (!isValidId(appWidgetId)) return WidgetState()
        return WidgetState(
            bucket = TimeBucket.fromWidgetKey(prefs[bucketKey(appWidgetId)]),
            index = (prefs[indexKey(appWidgetId)] ?: 0).coerceAtLeast(0),
            paused = prefs[pausedKey(appWidgetId)] ?: false,
        )
    }

    companion object {
        private const val WIDGET_PREFIX = "widget_"
        private val APP_BUCKET = stringPreferencesKey("app_selected_bucket")
        private val THEME_MODE = stringPreferencesKey("theme_mode")
        private val THEME_PALETTE = stringPreferencesKey("theme_palette")
        private val THEME_PURE_BLACK = booleanPreferencesKey("theme_pure_black")
        private fun bucketKey(id: Int) = stringPreferencesKey("${WIDGET_PREFIX}bucket_$id")
        private fun indexKey(id: Int) = intPreferencesKey("${WIDGET_PREFIX}index_$id")
        private const val PAUSED_PREFIX = "${WIDGET_PREFIX}paused_"
        private fun pausedKey(id: Int) = booleanPreferencesKey("$PAUSED_PREFIX$id")
        fun isValidId(appWidgetId: Int) = appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && appWidgetId > 0
    }
}
