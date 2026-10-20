package com.tanos.inami.database

import com.tanos.inami.model.SongSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DatabaseLogicTest {

    @Test
    fun `type converters cover null empty multiline enum and unknown values`() {
        val converters = InamiTypeConverters()
        listOf(null, emptyList(), listOf("rock"), listOf("rock", "alt pop")).forEach { value ->
            assertEquals(value.orEmpty(), converters.stringToStringList(converters.stringListToString(value)))
        }
        SongSource.entries.forEach { source ->
            assertEquals(source, converters.stringToSongSource(converters.songSourceToString(source)))
        }
        assertNull(converters.stringToSongSource(null))
        assertNull(converters.stringToSongSource("FUTURE_SOURCE"))
    }
}
