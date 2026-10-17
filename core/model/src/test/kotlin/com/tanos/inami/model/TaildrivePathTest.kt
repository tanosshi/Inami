package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaildrivePathTest {

    private fun path(vararg segments: String) = TaildrivePath(segments.toList())

    @Test
    fun `key round-trips and names the share layers`() {
        val song = path("example.ts.net", "nas", "music", "Artist", "Album", "01 Song.flac")

        assertEquals(song, TaildrivePath.fromKey(song.key))
        assertEquals("nas", song.machine)
        assertEquals(listOf("music", "Artist", "Album", "01 Song.flac"), song.pathInShare)
        assertTrue(song.isInsideShare)
        assertFalse(path("example.ts.net", "nas").isInsideShare)
        assertTrue(path("example.ts.net", "nas").isAncestorOf(song))
        assertFalse(song.isAncestorOf(song))
    }

    @Test
    fun `folder kind follows depth`() {
        assertEquals(TaildriveFolderKind.TAILNET, TaildriveFolder(path("t")).kind)
        assertEquals(TaildriveFolderKind.MACHINE, TaildriveFolder(path("t", "nas")).kind)
        assertEquals(TaildriveFolderKind.SHARE, TaildriveFolder(path("t", "nas", "music")).kind)
        assertEquals(TaildriveFolderKind.FOLDER, TaildriveFolder(path("t", "nas", "music", "Albums")).kind)
    }

    @Test
    fun `artist album layout names the song`() {
        val label = path("t", "nas", "music", "Daft Punk", "Discovery", "03 - Digital Love.flac").songLabel()

        assertEquals(TaildriveSongLabel("Digital Love", "Daft Punk", "Discovery"), label)
    }

    @Test
    fun `artist dash title file name wins over folders`() {
        val label = path("t", "nas", "music", "Mixes", "07. Röyksopp - Eple.mp3").songLabel()

        assertEquals(TaildriveSongLabel("Eple", "Röyksopp", "Mixes"), label)
    }

    @Test
    fun `disc folders are skipped`() {
        val label = path("t", "nas", "music", "Pink Floyd", "The Wall", "CD 2", "1-01 Hey You.flac").songLabel()

        assertEquals(TaildriveSongLabel("Hey You", "Pink Floyd", "The Wall"), label)
    }

    @Test
    fun `numbers that belong to the name are kept`() {
        assertEquals("2 Unlimited", path("t", "nas", "music", "2 Unlimited.mp3").songLabel().title)
        assertEquals("10cc", path("t", "nas", "music", "10cc.mp3").songLabel().title)
        assertEquals("1999", path("t", "nas", "music", "1999.mp3").songLabel().title)
    }

    @Test
    fun `songs at the top of a share fall back to the device name`() {
        val label = path("t", "nas", "music", "Song.ogg").songLabel()

        assertEquals(TaildriveSongLabel("Song", "nas", ""), label)
    }
}
