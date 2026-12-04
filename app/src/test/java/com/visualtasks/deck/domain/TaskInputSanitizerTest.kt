package com.visualtasks.deck.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskInputSanitizerTest {

    @Test
    fun title_stripsControlAndBidiCharacters_andNewlines() {
        assertEquals("Pay rent now", TaskInputSanitizer.sanitizeTitle("  Pay\u0000 rent‮\nnow\u0007 "))
    }

    @Test
    fun title_enforcesMaxLengthInCodePoints_withoutSplittingSurrogates() {
        val emoji = "😀" // 2 UTF-16 units, 1 code point
        val raw = emoji.repeat(TaskInputSanitizer.MAX_TITLE_LENGTH + 10)
        val out = TaskInputSanitizer.sanitizeTitle(raw)
        assertEquals(TaskInputSanitizer.MAX_TITLE_LENGTH, out.codePointCount(0, out.length))
        assertEquals(emoji.repeat(TaskInputSanitizer.MAX_TITLE_LENGTH), out)
    }

    @Test
    fun note_keepsNewlines_dropsCarriageReturns_limitsLength() {
        assertEquals("line1\nline2", TaskInputSanitizer.sanitizeNote("line1\r\nline2\u0001"))
        val long = "a".repeat(TaskInputSanitizer.MAX_NOTE_LENGTH * 2)
        assertEquals(TaskInputSanitizer.MAX_NOTE_LENGTH, TaskInputSanitizer.sanitizeNote(long).length)
    }

    @Test
    fun blankTitle_becomesEmpty() {
        assertEquals("", TaskInputSanitizer.sanitizeTitle(" \u0000\t\n "))
    }

    @Test
    fun recurrence_unknownKeyFallsBackToNone() {
        assertEquals(RecurrenceType.NONE, RecurrenceType.fromStorageKey("'; DROP TABLE tasks;--"))
        RecurrenceType.entries.forEach { assertEquals(it, RecurrenceType.fromStorageKey(it.storageKey)) }
    }
}
