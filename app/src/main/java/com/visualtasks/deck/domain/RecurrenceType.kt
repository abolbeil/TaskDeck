package com.visualtasks.deck.domain

/**
 * Recurrence rule of a task. Persisted through [storageKey] (never `name()`/`ordinal`)
 * so R8 obfuscation or enum re-ordering can never corrupt stored data.
 */
enum class RecurrenceType(val storageKey: String) {
    NONE("none"),
    DAILY("daily"),
    WEEKLY("weekly"),
    MONTHLY("monthly"),
    YEARLY("yearly"),
    CUSTOM_DAYS("custom_days");

    val isRecurring: Boolean get() = this != NONE

    companion object {
        /** Unknown/malformed keys fall back to [NONE] rather than crashing. */
        fun fromStorageKey(key: String?): RecurrenceType =
            entries.firstOrNull { it.storageKey == key } ?: NONE

        const val MIN_CUSTOM_INTERVAL = 1
        const val MAX_CUSTOM_INTERVAL = 365
    }
}
