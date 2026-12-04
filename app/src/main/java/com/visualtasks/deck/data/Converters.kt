package com.visualtasks.deck.data

import androidx.room.TypeConverter
import com.visualtasks.deck.domain.RecurrenceType

class Converters {
    @TypeConverter
    fun recurrenceToKey(type: RecurrenceType): String = type.storageKey

    @TypeConverter
    fun keyToRecurrence(key: String?): RecurrenceType = RecurrenceType.fromStorageKey(key)
}
