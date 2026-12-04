package com.visualtasks.deck.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.visualtasks.deck.BuildConfig
import com.visualtasks.deck.domain.IconPreset
import com.visualtasks.deck.domain.RecurrenceType
import com.visualtasks.deck.domain.TaskInputSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * User-initiated, fully offline backup to a file the user picks via the Storage Access
 * Framework (no storage permission, no network).
 *
 * Archive layout (format `taskdeck-backup`, version 1):
 * ```
 * tasks.json      {"format","version","exportedAt"(ISO 8601 instant),"appVersion","tasks":[…]}
 * history.json    {"history":[…]}
 * images/<uuid>.jpg
 * ```
 * Dates are ISO 8601 calendar dates (`2025-03-31`), timestamps ISO 8601 instants (UTC).
 *
 * Import treats the file as hostile input:
 * - only whitelisted entry names are read (`tasks.json`, `history.json`, `images/<uuid>.jpg`),
 *   so there is no path traversal ("zip slip"); everything else is skipped;
 * - entry count, per-entry and total uncompressed sizes are capped (zip-bomb guard);
 * - images are staged in a private cache dir, then decoded with bounds and re-encoded under
 *   new UUID names — original bytes/metadata never reach app storage;
 * - all text is re-sanitised, enums/ranges clamped, unknown ids dropped, ids remapped;
 * - the database change is a single Room transaction (all or nothing).
 */
class TaskBackupManager(
    context: Context,
    private val database: AppDatabase,
    private val images: ImageStorageManager,
    private val clock: Clock = Clock.systemUTC(),
    private val onDataChanged: () -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val dao get() = database.taskDao()

    enum class ImportMode { MERGE, REPLACE }

    sealed interface Result {
        data class Exported(val taskCount: Int) : Result
        data class Imported(val taskCount: Int) : Result
        data object InvalidFile : Result
        data object Failed : Result
    }

    // ------------------------------------------------------------------------------ export

    suspend fun export(target: Uri): Result = withContext(Dispatchers.IO) {
        try {
            val stream = appContext.contentResolver.openOutputStream(target, "wt") ?: return@withContext Result.Failed
            stream.use { Result.Exported(writeArchive(it)) }
        } catch (_: IOException) {
            Result.Failed
        } catch (_: SecurityException) {
            Result.Failed
        }
    }

    /** Writes the archive and returns the number of tasks exported. */
    internal suspend fun writeArchive(out: OutputStream): Int {
        val (tasks, history) = database.withTransaction { dao.getAllTasks() to dao.getAllHistory() }
        ZipOutputStream(out.buffered()).use { zip ->
            val taskArray = JSONArray()
            val exportedImages = mutableSetOf<String>()
            for (t in tasks) {
                val image = t.imageName?.takeIf { images.fileFor(it)?.exists() == true }
                if (image != null) exportedImages += image
                taskArray.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("title", t.title)
                        .put("note", t.note)
                        .put("icon", t.iconKey ?: JSONObject.NULL)
                        .put("image", image ?: JSONObject.NULL)
                        .put("due", t.dueDate.toString())
                        .put("recurrence", t.recurrence.storageKey)
                        .put("interval", t.recurrenceInterval)
                        .put("anchorDay", t.anchorDay)
                        .put("completed", t.isCompleted)
                        .put("completedAt", t.completedAtMillis?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
                        .put("archived", t.isArchived)
                        .put("archivedAt", t.archivedAtMillis?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
                        .put("createdAt", Instant.ofEpochMilli(t.createdAtMillis).toString())
                        .put("updatedAt", Instant.ofEpochMilli(t.updatedAtMillis).toString()),
                )
            }
            val root = JSONObject()
                .put("format", FORMAT)
                .put("version", VERSION)
                .put("exportedAt", Instant.now(clock).toString())
                .put("appVersion", BuildConfig.VERSION_NAME)
                .put("tasks", taskArray)
            zip.putEntry(TASKS_JSON, root.toString(1).toByteArray(Charsets.UTF_8))

            val historyArray = JSONArray()
            for (h in history) {
                historyArray.put(
                    JSONObject()
                        .put("taskId", h.taskId)
                        .put("occurrence", LocalDate.ofEpochDay(h.occurrenceEpochDay).toString())
                        .put("completedAt", Instant.ofEpochMilli(h.completedAtMillis).toString())
                        .put("next", h.nextEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: JSONObject.NULL),
                )
            }
            zip.putEntry(HISTORY_JSON, JSONObject().put("history", historyArray).toString(1).toByteArray(Charsets.UTF_8))

            for (name in exportedImages) {
                val file = images.fileFor(name) ?: continue
                zip.putNextEntry(ZipEntry(IMAGES_DIR + name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return tasks.size
    }

    private fun ZipOutputStream.putEntry(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    // ------------------------------------------------------------------------------ import

    suspend fun import(source: Uri, mode: ImportMode): Result = withContext(Dispatchers.IO) {
        val staging = File(appContext.cacheDir, "import_" + UUID.randomUUID()).apply { mkdirs() }
        try {
            val stream = appContext.contentResolver.openInputStream(source) ?: return@withContext Result.InvalidFile
            val archive = stream.use { readArchive(it, staging) } ?: return@withContext Result.InvalidFile
            applyImport(archive, mode)
        } catch (_: IOException) {
            Result.InvalidFile
        } catch (_: SecurityException) {
            Result.Failed
        } finally {
            staging.deleteRecursively()
        }
    }

    internal class Archive(val tasks: List<BackupTask>, val history: List<BackupHistory>, val stagedImages: Map<String, File>)

    /** Parses and validates an archive. Returns null if it is not a TaskDeck backup. */
    internal fun readArchive(input: InputStream, staging: File): Archive? {
        var tasksJson: String? = null
        var historyJson: String? = null
        val staged = mutableMapOf<String, File>()
        var entries = 0
        var totalBytes = 0L
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > MAX_ENTRIES) throw IOException("Too many entries")
                val name = entry.name
                when {
                    entry.isDirectory -> Unit
                    name == TASKS_JSON && tasksJson == null -> {
                        val bytes = zip.readCapped(MAX_JSON_BYTES)
                        totalBytes += bytes.size
                        tasksJson = bytes.toString(Charsets.UTF_8)
                    }
                    name == HISTORY_JSON && historyJson == null -> {
                        val bytes = zip.readCapped(MAX_JSON_BYTES)
                        totalBytes += bytes.size
                        historyJson = bytes.toString(Charsets.UTF_8)
                    }
                    IMAGE_ENTRY.matches(name) -> {
                        val fileName = name.removePrefix(IMAGES_DIR)
                        if (fileName !in staged && staged.size < MAX_IMAGES) {
                            // Staged under a fresh random name; the entry name is only a lookup key.
                            val target = File(staging, UUID.randomUUID().toString())
                            totalBytes += zip.copyCapped(target, MAX_IMAGE_BYTES)
                            staged[fileName] = target
                        }
                    }
                    else -> Unit // unknown entries are ignored, never extracted
                }
                if (totalBytes > MAX_TOTAL_BYTES) throw IOException("Archive too large")
                zip.closeEntry()
            }
        }
        val root = tasksJson?.let { parseObject(it) } ?: return null
        if (root.optString("format") != FORMAT) return null
        val version = root.optInt("version", -1)
        if (version < 1 || version > VERSION) return null

        val taskArray = root.optJSONArray("tasks") ?: return null
        val tasks = (0 until minOf(taskArray.length(), MAX_TASKS)).mapNotNull { i ->
            taskArray.optJSONObject(i)?.let { BackupSanitizer.task(it.toRaw()) }
        }.distinctBy { it.sourceId }
        val historyArray = historyJson?.let { parseObject(it) }?.optJSONArray("history") ?: JSONArray()
        val history = (0 until minOf(historyArray.length(), MAX_HISTORY)).mapNotNull { i ->
            historyArray.optJSONObject(i)?.let { o ->
                BackupSanitizer.history(
                    taskId = o.optLong("taskId", -1),
                    occurrence = o.optStringOrNull("occurrence"),
                    completedAt = o.optStringOrNull("completedAt"),
                    next = o.optStringOrNull("next"),
                )
            }
        }
        return Archive(tasks, history, staged)
    }

    internal suspend fun applyImport(archive: Archive, mode: ImportMode): Result {
        // 1) Re-encode referenced images (outside the transaction: slow I/O).
        val newImages = mutableMapOf<String, ImageStorageManager.StoredImage>()
        for (task in archive.tasks) {
            val ref = task.imageRef ?: continue
            if (ref in newImages) continue
            val file = archive.stagedImages[ref] ?: continue
            images.importFromFile(file)?.let { newImages[ref] = it }
        }
        // Several tasks may point at one image file: give each extra task its own copy so that
        // deleting one task can never delete another task's photo.
        val usedOnce = mutableSetOf<String>()

        val previousImageNames: List<String>
        val imported: Int
        val createdFiles = mutableListOf<String>()
        newImages.values.forEach { createdFiles += it.imageName; createdFiles += it.thumbName }
        try {
            val result = database.withTransaction {
                val oldNames = if (mode == ImportMode.REPLACE) dao.getReferencedImageNames() else emptyList()
                if (mode == ImportMode.REPLACE) dao.deleteAllTasks()
                val idMap = HashMap<Long, Long>()
                val now = clock.millis()
                for (task in archive.tasks) {
                    var stored = task.imageRef?.let { newImages[it] }
                    if (stored != null && !usedOnce.add(task.imageRef!!)) {
                        stored = archive.stagedImages[task.imageRef]?.let { images.importFromFile(it) }
                        stored?.let { createdFiles += it.imageName; createdFiles += it.thumbName }
                    }
                    val newId = dao.insert(
                        TaskEntity(
                            title = task.title,
                            note = task.note,
                            iconKey = task.iconKey,
                            imageName = stored?.imageName,
                            thumbName = stored?.thumbName,
                            dueEpochDay = task.due.toEpochDay(),
                            recurrence = task.recurrence,
                            recurrenceInterval = task.interval,
                            anchorDay = task.anchorDay,
                            isCompleted = task.completed,
                            completedAtMillis = task.completedAtMillis,
                            isArchived = task.archived,
                            archivedAtMillis = task.archivedAtMillis,
                            createdAtMillis = task.createdAtMillis ?: now,
                            updatedAtMillis = now,
                        ),
                    )
                    idMap[task.sourceId] = newId
                }
                val history = archive.history.mapNotNull { h ->
                    val taskId = idMap[h.sourceTaskId] ?: return@mapNotNull null
                    CompletionHistoryEntity(
                        taskId = taskId,
                        occurrenceEpochDay = h.occurrence.toEpochDay(),
                        completedAtMillis = h.completedAtMillis,
                        nextEpochDay = h.next?.toEpochDay(),
                    )
                }
                if (history.isNotEmpty()) dao.insertAllHistory(history)
                oldNames to archive.tasks.size
            }
            previousImageNames = result.first
            imported = result.second
        } catch (e: Exception) {
            // Transaction rolled back: remove the images we just created.
            images.deleteImages(*createdFiles.toTypedArray())
            if (e is kotlinx.coroutines.CancellationException) throw e
            return Result.Failed
        }
        // Unused re-encoded images (e.g. referenced by no surviving task) and, on replace, the
        // previous photos are deleted only after the commit.
        if (previousImageNames.isNotEmpty()) images.deleteImages(*previousImageNames.toTypedArray())
        onDataChanged()
        return Result.Imported(imported)
    }

    companion object {
        const val FORMAT = "taskdeck-backup"
        const val VERSION = 1
        const val MIME_TYPE = "application/zip"
        internal const val TASKS_JSON = "tasks.json"
        internal const val HISTORY_JSON = "history.json"
        internal const val IMAGES_DIR = "images/"
        private val IMAGE_ENTRY = Regex("^images/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg$")

        const val MAX_TASKS = 5_000
        const val MAX_HISTORY = 100_000
        const val MAX_IMAGES = MAX_TASKS
        const val MAX_ENTRIES = MAX_IMAGES + 16
        const val MAX_JSON_BYTES = 16L * 1024 * 1024
        const val MAX_IMAGE_BYTES = 12L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 512L * 1024 * 1024

        private fun parseObject(text: String): JSONObject? = try {
            JSONObject(text)
        } catch (_: JSONException) {
            null
        }

        private fun JSONObject.optStringOrNull(key: String): String? =
            if (isNull(key) || !has(key)) null else opt(key) as? String

        private fun JSONObject.toRaw() = BackupSanitizer.RawTask(
            id = optLong("id", -1),
            title = opt("title") as? String,
            note = opt("note") as? String,
            icon = optStringOrNull("icon"),
            image = optStringOrNull("image"),
            due = optStringOrNull("due"),
            recurrence = optStringOrNull("recurrence"),
            interval = optInt("interval", 1),
            anchorDay = optInt("anchorDay", -1),
            completed = optBoolean("completed", false),
            completedAt = optStringOrNull("completedAt"),
            archived = optBoolean("archived", false),
            archivedAt = optStringOrNull("archivedAt"),
            createdAt = optStringOrNull("createdAt"),
        )

        /** Reads the current entry fully, failing if it is larger than [max] once inflated. */
        private fun InputStream.readCapped(max: Long): ByteArray {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = read(buf)
                if (n < 0) break
                total += n
                if (total > max) throw IOException("Entry too large")
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        private fun InputStream.copyCapped(target: File, max: Long): Long {
            val buf = ByteArray(16 * 1024)
            var total = 0L
            FileOutputStream(target).use { out ->
                while (true) {
                    val n = read(buf)
                    if (n < 0) break
                    total += n
                    if (total > max) throw IOException("Entry too large")
                    out.write(buf, 0, n)
                }
            }
            return total
        }
    }
}

/** A task from a backup after validation; ready to insert. */
internal data class BackupTask(
    val sourceId: Long,
    val title: String,
    val note: String,
    val iconKey: String?,
    val imageRef: String?,
    val due: LocalDate,
    val recurrence: RecurrenceType,
    val interval: Int,
    val anchorDay: Int,
    val completed: Boolean,
    val completedAtMillis: Long?,
    val archived: Boolean,
    val archivedAtMillis: Long?,
    val createdAtMillis: Long?,
)

internal data class BackupHistory(
    val sourceTaskId: Long,
    val occurrence: LocalDate,
    val completedAtMillis: Long,
    val next: LocalDate?,
)

/**
 * Pure validation/clamping of backup records (no Android dependencies, unit-tested).
 * Anything that cannot be made valid is dropped rather than "fixed" into surprising data.
 */
internal object BackupSanitizer {

    /** Dates outside this window are rejected (keeps epoch-day math and recurrence sane). */
    val MIN_DATE: LocalDate = LocalDate.of(1970, 1, 1)
    val MAX_DATE: LocalDate = LocalDate.of(2199, 12, 31)
    private val IMAGE_NAME = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg$")

    data class RawTask(
        val id: Long,
        val title: String?,
        val note: String?,
        val icon: String?,
        val image: String?,
        val due: String?,
        val recurrence: String?,
        val interval: Int,
        val anchorDay: Int,
        val completed: Boolean,
        val completedAt: String?,
        val archived: Boolean,
        val archivedAt: String?,
        val createdAt: String?,
    )

    fun task(raw: RawTask): BackupTask? {
        if (raw.id <= 0) return null
        val title = TaskInputSanitizer.sanitizeTitle(raw.title ?: return null)
        if (title.isEmpty()) return null
        val due = date(raw.due) ?: return null
        val recurrence = RecurrenceType.fromStorageKey(raw.recurrence)
        val icon = raw.icon?.takeIf { key -> IconPreset.entries.any { it.key == key } }
        return BackupTask(
            sourceId = raw.id,
            title = title,
            note = TaskInputSanitizer.sanitizeNote(raw.note.orEmpty()),
            iconKey = icon,
            imageRef = raw.image?.takeIf { IMAGE_NAME.matches(it) },
            due = due,
            recurrence = recurrence,
            interval = raw.interval.coerceIn(RecurrenceType.MIN_CUSTOM_INTERVAL, RecurrenceType.MAX_CUSTOM_INTERVAL),
            anchorDay = if (raw.anchorDay in 1..31) raw.anchorDay else due.dayOfMonth,
            completed = raw.completed,
            completedAtMillis = if (raw.completed) instant(raw.completedAt) else null,
            archived = raw.archived && !raw.completed,
            archivedAtMillis = if (raw.archived) instant(raw.archivedAt) else null,
            createdAtMillis = instant(raw.createdAt),
        )
    }

    fun history(taskId: Long, occurrence: String?, completedAt: String?, next: String?): BackupHistory? {
        if (taskId <= 0) return null
        val day = date(occurrence) ?: return null
        val at = instant(completedAt) ?: return null
        return BackupHistory(taskId, day, at, date(next))
    }

    fun date(text: String?): LocalDate? {
        if (text == null || text.length > 10) return null
        return try {
            LocalDate.parse(text).takeIf { !it.isBefore(MIN_DATE) && !it.isAfter(MAX_DATE) }
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun instant(text: String?): Long? {
        if (text == null || text.length > 40) return null
        return try {
            Instant.parse(text).toEpochMilli().takeIf { it in 0..MAX_DATE.toEpochDay() * 86_400_000L }
        } catch (_: DateTimeParseException) {
            null
        } catch (_: ArithmeticException) {
            null
        }
    }
}
