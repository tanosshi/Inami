package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UploaderArtistTest {

    @Test
    fun `topic channels read as their artist`() {
        assertEquals("datfootdive", "datfootdive - Topic".uploaderArtistOrNull())
        assertEquals("advelux", "advelux - topic ".uploaderArtistOrNull())
    }

    @Test
    fun `other names keep their dashes and blank names stay empty`() {
        assertEquals("Topic", "Topic".uploaderArtistOrNull())
        assertEquals("Run - DMC", "Run - DMC".uploaderArtistOrNull())
        assertNull("ㅤ".uploaderArtistOrNull())
    }
}
