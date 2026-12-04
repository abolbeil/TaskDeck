package com.visualtasks.deck.data

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.visualtasks.deck.domain.RecurrenceType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class TaskBackupManagerTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var images: ImageStorageManager
    private lateinit var backup: TaskBackupManager
    private lateinit var staging: File
    private val now = 1_700_000_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        images = ImageStorageManager(context)
        backup = TaskBackupManager(context, db, images)
        staging = File(context.cacheDir, "test_staging").apply { deleteRecursively(); mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        staging.deleteRecursively()
    }

    private fun entity(title: String, due: LocalDate, recurrence: RecurrenceType = RecurrenceType.NONE) = TaskEntity(
        title = title,
        dueEpochDay = due.toEpochDay(),
        recurrence = recurrence,
        anchorDay = due.dayOfMonth,
        createdAtMillis = now,
        updatedAtMillis = now,
    )

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test
    fun exportThenImport_roundTripsTasksHistoryAndRemapsIds() = runTest {
        val dao = db.taskDao()
        val rentId = dao.insert(entity("Rent", LocalDate.of(2025, 1, 31), RecurrenceType.MONTHLY))
        dao.insert(entity("Water filter", LocalDate.of(2025, 3, 3)))
        dao.completeTask(rentId, LocalDate.of(2025, 2, 1), now)

        val bytes = ByteArrayOutputStream().also { assertEquals(2, backup.writeArchive(it)) }.toByteArray()
        val archive = backup.readArchive(ByteArrayInputStream(bytes), staging)!!
        assertEquals(2, archive.tasks.size)
        assertEquals(1, archive.history.size)

        // Merge doubles the data with fresh ids; history follows the remapped task.
        assertEquals(TaskBackupManager.Result.Imported(2), backup.applyImport(archive, TaskBackupManager.ImportMode.MERGE))
        val all = dao.getAllTasks()
        assertEquals(4, all.size)
        val rents = all.filter { it.title == "Rent" }
        assertEquals(2, rents.size)
        assertEquals(31, rents.last().anchorDay)
        assertEquals(2, dao.historyCount())
        assertNotEquals(rentId, dao.getAllHistory().last().taskId)
    }

    @Test
    fun replace_wipesExistingData() = runTest {
        val dao = db.taskDao()
        dao.insert(entity("Old", LocalDate.of(2025, 1, 1)))
        val archiveBytes = zipOf(
            "tasks.json" to """{"format":"taskdeck-backup","version":1,"tasks":[{"id":5,"title":"New","due":"2025-04-01"}]}""".toByteArray(),
        )
        val archive = backup.readArchive(ByteArrayInputStream(archiveBytes), staging)!!
        backup.applyImport(archive, TaskBackupManager.ImportMode.REPLACE)
        assertEquals(listOf("New"), dao.getAllTasks().map { it.title })
    }

    @Test
    fun hostileEntries_areNeverExtracted() = runTest {
        val bytes = zipOf(
            "../../shared_prefs/evil.xml" to "x".toByteArray(),
            "images/../../databases/evil.jpg" to "x".toByteArray(),
            "/abs/evil" to "x".toByteArray(),
            "tasks.json" to """{"format":"taskdeck-backup","version":1,"tasks":[]}""".toByteArray(),
        )
        val archive = backup.readArchive(ByteArrayInputStream(bytes), staging)!!
        assertTrue(archive.stagedImages.isEmpty())
        assertTrue(archive.tasks.isEmpty())
        assertNull(File(context.filesDir.parentFile, "shared_prefs/evil.xml").takeIf { it.exists() })
        assertNull(File(context.filesDir.parentFile, "databases/evil.jpg").takeIf { it.exists() })
    }

    @Test
    fun notABackup_isRejected() {
        assertNull(backup.readArchive(ByteArrayInputStream(zipOf("tasks.json" to "{}".toByteArray())), staging))
        assertNull(backup.readArchive(ByteArrayInputStream(zipOf("tasks.json" to "not json".toByteArray())), staging))
        assertNull(
            backup.readArchive(
                ByteArrayInputStream(zipOf("tasks.json" to """{"format":"taskdeck-backup","version":99,"tasks":[]}""".toByteArray())),
                staging,
            ),
        )
        assertNull(backup.readArchive(ByteArrayInputStream("plain text".toByteArray()), staging))
    }

    @Test
    fun images_areReEncodedUnderNewNames_andGarbageImagesAreDropped() = runTest {
        val bmp = createBitmap(64, 32, Bitmap.Config.ARGB_8888)
        val jpg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        val good = "0f8fad5b-d9cb-469f-a165-70867728950e.jpg"
        val bad = "1f8fad5b-d9cb-469f-a165-70867728950e.jpg"
        val bytes = zipOf(
            "tasks.json" to """{"format":"taskdeck-backup","version":1,"tasks":[
                {"id":1,"title":"Photo","due":"2025-04-01","image":"$good"},
                {"id":2,"title":"Broken","due":"2025-04-01","image":"$bad"}]}""".toByteArray(),
            "images/$good" to jpg,
            "images/$bad" to "definitely not a jpeg".toByteArray(),
        )
        val archive = backup.readArchive(ByteArrayInputStream(bytes), staging)!!
        backup.applyImport(archive, TaskBackupManager.ImportMode.MERGE)
        val tasks = db.taskDao().getAllTasks().associateBy { it.title }
        val photo = tasks.getValue("Photo")
        assertNotNull(photo.imageName)
        assertNotEquals(good, photo.imageName)
        assertTrue(images.fileFor(photo.imageName!!)!!.exists())
        assertNull(tasks.getValue("Broken").imageName)
        images.deleteImages(photo.imageName, photo.thumbName)
    }
}
