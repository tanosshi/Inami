package com.tanos.inami.data

import com.tanos.inami.model.TaildrivePath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaildriveUrisTest {

    private val music = TaildrivePath(listOf("example.ts.net", "nas", "My Music"))

    @Test
    fun `parses typed paths and pasted addresses`() {
        assertEquals(music, TaildriveUris.parse("example.ts.net/nas/My Music"))
        assertEquals(music, TaildriveUris.parse("  /example.ts.net/nas/My Music/  "))
        assertEquals(music, TaildriveUris.parse("http://100.100.100.100:8080/example.ts.net/nas/My%20Music"))
        assertEquals(TaildrivePath.ROOT, TaildriveUris.parse("http://100.100.100.100:8080/"))
        assertNull(TaildriveUris.parse("   "))
    }

    @Test
    fun `urls encode every segment`() {
        assertEquals("http://100.100.100.100:8080/example.ts.net/nas/My%20Music", TaildriveUris.urlOf(music))
        assertEquals("http://100.100.100.100:8080/example.ts.net/nas/My%20Music/", TaildriveUris.urlOf(music, folder = true))
        assertEquals(
            "http://100.100.100.100:8080/example.ts.net/nas/My%20Music/AC%2FDC%20%23%201.flac",
            TaildriveUris.urlOf(music.child("AC/DC # 1.flac")),
        )
    }

    @Test
    fun `recognises taildrive urls only`() {
        assertTrue(TaildriveUris.isTaildrive(TaildriveUris.urlOf(music.child("a.mp3"))))
        assertFalse(TaildriveUris.isTaildrive("http://100.100.100.100:9090/a.mp3"))
        assertFalse(TaildriveUris.isTaildrive("content://media/external/audio/1"))
        assertFalse(TaildriveUris.isTaildrive(null))
    }
}
