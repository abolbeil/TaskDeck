package com.visualtasks.deck.data

import android.content.Context
import com.visualtasks.deck.widget.WidgetRefresher

/**
 * Tiny manual dependency container. It only ever stores the *application* context (never an
 * Activity, View or Context of shorter lifetime).
 */
object AppGraph {
    @Volatile private var repository: TaskRepository? = null
    @Volatile private var imageStorage: ImageStorageManager? = null
    @Volatile private var widgetStateStore: WidgetStateStore? = null
    @Volatile private var backupManager: TaskBackupManager? = null

    fun backupManager(context: Context): TaskBackupManager =
        backupManager ?: synchronized(this) {
            backupManager ?: run {
                val app = context.applicationContext
                TaskBackupManager(
                    context = app,
                    database = AppDatabase.get(app),
                    images = imageStorage(app),
                    onDataChanged = { WidgetRefresher.requestRefresh(app) },
                )
            }.also { backupManager = it }
        }

    fun imageStorage(context: Context): ImageStorageManager =
        imageStorage ?: synchronized(this) {
            imageStorage ?: ImageStorageManager(context.applicationContext).also { imageStorage = it }
        }

    fun widgetStateStore(context: Context): WidgetStateStore =
        widgetStateStore ?: synchronized(this) {
            widgetStateStore ?: WidgetStateStore(context.applicationContext).also { widgetStateStore = it }
        }

    fun repository(context: Context): TaskRepository =
        repository ?: synchronized(this) {
            repository ?: run {
                val app = context.applicationContext
                TaskRepository(
                    dao = AppDatabase.get(app).taskDao(),
                    images = imageStorage(app),
                    onDataChanged = { WidgetRefresher.requestRefresh(app) },
                )
            }.also { repository = it }
        }
}
