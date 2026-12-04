package com.visualtasks.deck.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Proves user data survives the v1 -> v2 (archive) schema upgrade. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val dbName = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    @Test
    fun migrate1To2_keepsTasksAndHistory() = runTest {
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                "INSERT INTO tasks (id, title, note, icon_key, image_name, thumb_name, due_epoch_day, recurrence, " +
                    "recurrence_interval, anchor_day, is_completed, completed_at, created_at, updated_at) " +
                    "VALUES (1, 'Rent', 'note', 'rent', NULL, NULL, 20000, 'monthly', 1, 31, 0, NULL, 1, 1)",
            )
            execSQL(
                "INSERT INTO completion_history (id, task_id, occurrence_epoch_day, completed_at, next_epoch_day) " +
                    "VALUES (1, 1, 19970, 5, 20000)",
            )
            close()
        }

        helper.runMigrationsAndValidate(dbName, 2, true, AppDatabase.MIGRATION_1_2).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .build()
        try {
            val task = db.taskDao().getById(1)!!
            assertEquals("Rent", task.title)
            assertEquals(31, task.anchorDay)
            assertFalse(task.isArchived)
            assertEquals(1, db.taskDao().historyCount())
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }
}
