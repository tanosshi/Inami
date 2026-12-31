package com.tanos.inami.data.internal

import com.tanos.inami.data.BackupSongRef
import com.tanos.inami.database.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupSongMatcherTest {

    private val library = listOf(
        song(1, "content://media/external/audio/media/11", "01 - Intro.flac", "Intro", "Band A", 61_000),
        song(2, "content://media/external/audio/media/12", "01 - Intro.flac", "Intro", "Band B", 95_000),
        song(3, "content://media/external/audio/media/13", "Unique Song.mp3", "Unique Song", "Band C", 200_000),
    )

    @Test
    fun `exact uri wins`() {
        assertEquals(2L, BackupSongMatcher(library).resolve("content://media/external/audio/media/12"))
    }

    @Test
    fun `legacy paths never match by media id or shared file name`() {
        val matcher = BackupSongMatcher(library)
        assertNull(matcher.resolve("content://media/external/audio/media/13?other-device"))
        assertNull(matcher.resolve("/old/phone/01 - Intro.flac"))
        assertEquals(3L, matcher.resolve("/old/phone/Unique Song.mp3"))
    }

    @Test
    fun `song refs pick the copy with the matching duration`() {
        val path = "content://media/external/audio/media/900"
        val matcher = BackupSongMatcher(
            library,
            listOf(BackupSongRef(path, "01 - Intro.flac", "Intro", "Band B", 94_200)),
        )
        assertEquals(2L, matcher.resolve(path))
    }

    @Test
    fun `the same address on another phone can be another song`() {
        val path = "content://media/external/audio/media/11"
        val moved = BackupSongMatcher(library, listOf(BackupSongRef(path, "Unique Song.mp3", "Unique Song", "Band C", 200_000)))
        assertEquals(3L, moved.resolve(path))
        val samePhone = BackupSongMatcher(library, listOf(BackupSongRef(path, "01 - Intro.flac", "Old title", "Band A", 61_000)))
        assertEquals(1L, samePhone.resolve(path))
    }

    @Test
    fun `song refs fall back to tags and reject a wrong duration`() {
        val renamed = "content://media/external/audio/media/901"
        val wrongLength = "content://media/external/audio/media/902"
        val matcher = BackupSongMatcher(
            library,
            listOf(
                BackupSongRef(renamed, "renamed.flac", "unique song", "band c", 199_000),
                BackupSongRef(wrongLength, "01 - Intro.flac", "Intro", "Band A", 300_000),
            ),
        )
        assertEquals(3L, matcher.resolve(renamed))
        assertNull(matcher.resolve(wrongLength))
    }

    private fun song(id: Long, uri: String, name: String, title: String, artist: String, durationMs: Long) = SongEntity(
        id = id,
        mediaUri = uri,
        displayName = name,
        title = title,
        artist = artist,
        album = "Album",
        durationMs = durationMs,
    )
}
