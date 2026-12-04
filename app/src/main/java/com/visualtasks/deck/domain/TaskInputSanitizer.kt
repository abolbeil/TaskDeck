package com.visualtasks.deck.domain

/**
 * Normalises user-entered text before it touches the database or the widget:
 * - strips ASCII/Unicode control characters (and bidi override characters that can be used
 *   to spoof text direction), keeping line breaks only where allowed;
 * - collapses surrounding whitespace;
 * - enforces hard maximum lengths (counted in code points, never splitting surrogate pairs).
 */
object TaskInputSanitizer {
    const val MAX_TITLE_LENGTH = 80
    const val MAX_NOTE_LENGTH = 500
    private const val MAX_NOTE_LINES = 12

    private val BIDI_CONTROLS = setOf(
        0x202A, 0x202B, 0x202C, 0x202D, 0x202E, // LRE RLE PDF LRO RLO
        0x2066, 0x2067, 0x2068, 0x2069,         // LRI RLI FSI PDI
        0x200E, 0x200F,                         // LRM RLM
        0xFEFF,                                 // BOM / zero-width no-break space
    )

    fun sanitizeTitle(raw: String): String =
        truncate(clean(raw, allowNewlines = false).trim(), MAX_TITLE_LENGTH).trim()

    fun sanitizeNote(raw: String): String {
        val cleaned = clean(raw, allowNewlines = true)
            .lineSequence()
            .map { it.trimEnd() }
            .take(MAX_NOTE_LINES)
            .joinToString("\n")
            .trim()
        return truncate(cleaned, MAX_NOTE_LENGTH).trim()
    }

    /** Live-typing variant used by text fields: enforces limits without trimming the caret's whitespace. */
    fun limitWhileTyping(raw: String, max: Int, allowNewlines: Boolean): String =
        truncate(clean(raw, allowNewlines), max)

    private fun clean(raw: String, allowNewlines: Boolean): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            i += Character.charCount(cp)
            when {
                cp == '\n'.code && allowNewlines -> sb.append('\n')
                cp == '\r'.code -> if (allowNewlines) Unit else sb.append(' ')
                cp == '\t'.code || cp == '\n'.code -> sb.append(' ')
                Character.isISOControl(cp) -> Unit
                cp in BIDI_CONTROLS -> Unit
                Character.getType(cp) == Character.UNASSIGNED.toInt() -> Unit
                Character.getType(cp) == Character.PRIVATE_USE.toInt() -> Unit
                Character.getType(cp) == Character.SURROGATE.toInt() -> Unit // lone surrogate
                else -> sb.appendCodePoint(cp)
            }
        }
        return sb.toString()
    }

    private fun truncate(text: String, maxCodePoints: Int): String {
        if (text.codePointCount(0, text.length) <= maxCodePoints) return text
        val end = text.offsetByCodePoints(0, maxCodePoints)
        return text.substring(0, end)
    }
}
