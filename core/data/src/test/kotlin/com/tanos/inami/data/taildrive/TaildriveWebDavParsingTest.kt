package com.tanos.inami.data.taildrive

import com.tanos.inami.model.TaildrivePath
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaildriveWebDavParsingTest {

    private val base = "http://100.100.100.100:8080/example.ts.net/nas/music/".toHttpUrl()

    @Test
    fun `parses folders and files from a multistatus reply`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/example.ts.net/nas/music/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status></D:propstat>
              </D:response>
              <D:response>
                <D:href>/example.ts.net/nas/music/Daft%20Punk/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status></D:propstat>
              </D:response>
              <D:response>
                <D:href>http://100.100.100.100:8080/example.ts.net/nas/music/01%20One%20More%20Time.flac</D:href>
                <D:propstat>
                  <D:prop>
                    <D:resourcetype/>
                    <D:getcontentlength>31457280</D:getcontentlength>
                    <D:getcontenttype>audio/flac</D:getcontenttype>
                    <D:getlastmodified>Mon, 12 Jan 2026 10:00:00 GMT</D:getlastmodified>
                  </D:prop>
                  <D:status>HTTP/1.1 200 OK</D:status>
                </D:propstat>
                <D:propstat>
                  <D:prop><D:getcontentlength>999</D:getcontentlength></D:prop>
                  <D:status>HTTP/1.1 404 Not Found</D:status>
                </D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()

        val entries = parseMultiStatus(xml.byteInputStream(), base)

        assertEquals(3, entries.size)
        val folder = entries[1]
        assertEquals(TaildrivePath(listOf("example.ts.net", "nas", "music", "Daft Punk")), folder.path)
        assertTrue(folder.isFolder)
        val song = entries[2]
        assertEquals("01 One More Time.flac", song.path.name)
        assertFalse(song.isFolder)
        assertEquals(31_457_280L, song.sizeBytes)
        assertEquals("audio/flac", song.mimeType)
        assertEquals(1_768_212_000_000L, song.modifiedAtMillis)
    }

    @Test
    fun `accepts other namespace prefixes and missing props`() {
        val xml = """
            <multistatus xmlns="DAV:"><response><href>Song.mp3</href>
              <propstat><prop><resourcetype/></prop><status>HTTP/1.1 200 OK</status></propstat>
            </response></multistatus>
        """.trimIndent()

        val entry = parseMultiStatus(xml.byteInputStream(), base).single()

        assertEquals("Song.mp3", entry.path.name)
        assertEquals(-1L, entry.sizeBytes)
        assertNull(entry.mimeType)
    }

    @Test
    fun `audio covers and sidecars`() {
        assertTrue(TaildriveFiles.isAudio("a.FLAC", null))
        assertTrue(TaildriveFiles.isAudio("noext", "audio/mpeg"))
        assertFalse(TaildriveFiles.isAudio("list.m3u", "audio/x-mpegurl"))
        assertFalse(TaildriveFiles.isAudio("cover.jpg", "image/jpeg"))

        assertEquals("Cover.JPG", TaildriveFiles.pickCover(listOf("back.jpg", "Cover.JPG", "folder.png")))
        assertEquals("scan.png", TaildriveFiles.pickCover(listOf("scan.png", "song.flac")))
        assertNull(TaildriveFiles.pickCover(listOf("a.png", "b.png")))

        val songs = setOf("01 song")
        assertTrue(TaildriveFiles.isLyricsSidecar("anything.lrc", songs))
        assertTrue(TaildriveFiles.isLyricsSidecar("01 Song.txt", songs))
        assertFalse(TaildriveFiles.isLyricsSidecar("notes.txt", songs))
    }

    @Test
    fun `names are stored the way shared storage keeps them`() {
        assertEquals("AC_DC_ Live_.flac", TaildriveFiles.safeName("AC/DC: Live?.flac"))
        assertEquals("_", TaildriveFiles.safeName("  "))
    }

    @Test
    fun `natural order sorts track numbers by value`() {
        val sorted = listOf("10 Ten", "2 Two", "1 One", "b", "A").sortedWith(TaildriveFiles.naturalOrder)

        assertEquals(listOf("1 One", "2 Two", "10 Ten", "A", "b"), sorted)
    }
}
