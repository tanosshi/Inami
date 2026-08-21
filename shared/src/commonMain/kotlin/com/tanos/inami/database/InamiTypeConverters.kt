package com.tanos.inami.database

import androidx.room.TypeConverter
import com.tanos.inami.model.SongSource

class InamiTypeConverters {

    @TypeConverter
    fun stringListToString(value: List<String>?): String =
        value?.joinToString(separator = LIST_DELIMITER).orEmpty()

    @TypeConverter
    fun stringToStringList(value: String?): List<String> =
        if (value.isNullOrEmpty()) emptyList() else value.split(LIST_DELIMITER)

    @TypeConverter
    fun songSourceToString(source: SongSource?): String? = source?.name

    @TypeConverter
    fun stringToSongSource(value: String?): SongSource? =
        value?.let { runCatching { SongSource.valueOf(it) }.getOrNull() }

    private companion object {
        const val LIST_DELIMITER = "\n"
    }
}
