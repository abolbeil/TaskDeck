package com.visualtasks.deck.data

import com.visualtasks.deck.domain.RecurrenceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class BackupSanitizerTest {

    private fun raw(
        id: Long = 7,
        title: String? = "Rent",
        due: String? = "2025-01-31",
        recurrence: String? = "monthly",
        interval: Int = 1,
        anchorDay: Int = 31,
        image: String? = null,
        icon: String? = "rent",
        completed: Boolean = false,
        archived: Boolean = false,
    ) = BackupSanitizer.RawTask(
        id = id, title = title, note = "n", icon = icon, image = image, due = due,
        recurrence = recurrence, interval = interval, anchorDay = anchorDay,
        completed = completed, completedAt = null, archived = archived,
        archivedAt = "2025-01-02T03:04:05Z", createdAt = "2025-01-01T00:00:00Z",
    )

    @Test fun validTask_isKept() {
        val t = BackupSanitizer.task(raw())!!
        assertEquals("Rent", t.title)
        assertEquals(LocalDate.of(2025, 1, 31), t.due)
        assertEquals(RecurrenceType.MONTHLY, t.recurrence)
        assertEquals(31, t.anchorDay)
        assertEquals("rent", t.iconKey)
    }

    @Test fun missingOrBlankTitle_isDropped() {
        assertNull(BackupSanitizer.task(raw(title = null)))
        assertNull(BackupSanitizer.task(raw(title = "‮\u0000  ")))
    }

    @Test fun invalidId_isDropped() = assertNull(BackupSanitizer.task(raw(id = 0)))

    @Test fun invalidOrOutOfRangeDates_areDropped() {
        assertNull(BackupSanitizer.task(raw(due = "2025-02-30")))
        assertNull(BackupSanitizer.task(raw(due = "+999999999-12-31")))
        assertNull(BackupSanitizer.task(raw(due = "1900-01-01")))
        assertNull(BackupSanitizer.task(raw(due = null)))
    }

    @Test fun titleIsSanitisedAndCapped() {
        val t = BackupSanitizer.task(raw(title = "A‮b" + "x".repeat(500)))!!
        assertFalse(t.title.contains('‮'))
        assertEquals(80, t.title.codePointCount(0, t.title.length))
    }

    @Test fun rangesAreClamped_andUnknownEnumsFallBack() {
        val t = BackupSanitizer.task(raw(recurrence = "hourly", interval = 99_999, anchorDay = 77, icon = "../../x"))!!
        assertEquals(RecurrenceType.NONE, t.recurrence)
        assertEquals(RecurrenceType.MAX_CUSTOM_INTERVAL, t.interval)
        assertEquals(31, t.anchorDay) // falls back to the due date's day
        assertNull(t.iconKey)
    }

    @Test fun imageReference_mustBeAUuidJpgName() {
        assertNull(BackupSanitizer.task(raw(image = "../../databases/taskdeck.db"))!!.imageRef)
        assertNull(BackupSanitizer.task(raw(image = "/etc/passwd"))!!.imageRef)
        val ok = "0f8fad5b-d9cb-469f-a165-70867728950e.jpg"
        assertEquals(ok, BackupSanitizer.task(raw(image = ok))!!.imageRef)
    }

    @Test fun completedTask_isNeverArchived() {
        assertFalse(BackupSanitizer.task(raw(completed = true, archived = true))!!.archived)
    }

    @Test fun history_requiresValidDatesAndInstant() {
        assertNotNull(BackupSanitizer.history(1, "2025-01-31", "2025-02-01T10:00:00Z", "2025-02-28"))
        assertNull(BackupSanitizer.history(1, "2025-01-31", "yesterday", null))
        assertNull(BackupSanitizer.history(0, "2025-01-31", "2025-02-01T10:00:00Z", null))
        assertNull(BackupSanitizer.history(1, "bad", "2025-02-01T10:00:00Z", null))
        assertNull(BackupSanitizer.history(1, "2025-01-31", "2025-02-01T10:00:00Z", "bad")!!.next)
    }
}
