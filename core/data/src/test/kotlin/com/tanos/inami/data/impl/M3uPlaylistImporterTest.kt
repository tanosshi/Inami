package com.tanos.inami.data.impl

import com.tanos.inami.database.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uPlaylistImporterTest {
    @Test
    fun `imports attached jazz playlist in order and reports the missing track`() {
        val content = checkNotNull(javaClass.getResource("/playlists/jazz.m3u")).readText()
        val library = listOf(
            song(1, "Yen", "datfootdive", "different name [0jcYKVyGF3k].m4a"),
            song(2, "Couldn't Even Look in My Eyes", "datfootdive", "track [nOrjcrJ31WY].m4a"),
            song(3, "Don't Worry", "datfootdive", "track [wCz1HKzppk8].m4a"),
            song(4, "Judgemental", "datfootdive", "track [cnD26we3bOI].m4a"),
            song(5, "Unrequited", "sleepysleepy", "track [sCVrmBH9isY].m4a"),
            song(6, "I Learned", "datfootdive", "track [2mftJhmuRs4].m4a"),
            song(7, "The Pain", "datfootdive", "track [VFjN6I9o7mw].m4a"),
            song(8, "Enemy", "datfootdive", "track [jpwdAIRa7m4].m4a"),
            song(9, "The Day Tokyo-3 Stood Still", "datfootdive", "track [HSIEXI-VomM].m4a"),
            song(10, "Don't Be", "datfootdive"),
            song(11, "I Believed She Felt the Same", "datfootdive"),
            song(12, "I Know", "datfootdive"),
            song(13, "I Never Needed You", "datfootdive"),
            song(14, "I'm So Alone", "datfootdive"),
            song(15, "Kuribu", "datfootdive"),
            song(16, "Love Is Destructive", "datfootdive"),
            song(17, "One More Final I Need You", "datfootdive"),
            song(18, "She Said, Don't Make Others Suffer for Your Personal Hatred", "datfootdive"),
            song(19, "Take Care of Yourself", "datfootdive"),
            song(20, "Why Am I", "datfootdive"),
            song(21, "All the Same", "datfootdive, savethejoy"),
            song(22, "You Will Never", "datfootdive, savethejoy"),
            song(99, "Falsified Memories", "another artist"),
        )

        val result = M3uPlaylistImporter.match(content, library)

        assertEquals(23, result.size)
        assertEquals((1L..22L).toList(), result.mapNotNull { it.song?.id })
        assertEquals("probably jazz/datfootdive, savethejoy - falsify.opus", result.single { it.song == null }.sourceEntry)
    }

    @Test
    fun `matches path-only entries by id metadata and normalized filename`() {
        val library = listOf(
            song(1, "Yen...", "datfootdive", "yen... [0jcYKVyGF3k].m4a"),
            song(2, "Don't Make Others Suffer For Your Personal Hatred", "datfootdive"),
            song(3, "All the Same", "datfootdive, savethejoy"),
        )
        val content = """
            #EXTM3U
            unrelated folders/yen renamed [0jcYKVyGF3k].m4a
            other/datfootdive - She Said, ＂Don't Make Others Suffer For Your Personal Hatred.＂.opus
            anywhere/datfootdive, savethejoy - all the same.opus
        """.trimIndent()

        assertEquals(listOf(1L, 2L, 3L), M3uPlaylistImporter.match(content, library).map { it.song?.id })
    }

    @Test
    fun `uses extinf artist and leaves ambiguous title unmatched`() {
        val library = listOf(
            song(1, "Home", "Artist A"),
            song(2, "Home", "Artist B"),
        )
        val content = """
            #EXTM3U
            #EXTINF:123,Artist B - Home
            old/folder/random-file.mp3
            old/folder/Home.mp3
        """.trimIndent()

        val result = M3uPlaylistImporter.match(content, library)
        assertEquals(2L, result[0].song?.id)
        assertNull(result[1].song)
    }

    @Test
    fun `rejects weak fuzzy guesses`() {
        val result = M3uPlaylistImporter.match("music/sun.opus", listOf(song(1, "Moonlight", "Someone")))
        assertNull(result.single().song)
    }

    @Test
    fun `matches titles written only in non-Latin scripts`() {
        val library = listOf(
            song(1, "夜に駆ける", "YOASOBI"),
            song(2, "紅蓮華", "LiSA"),
            song(3, "봄날", "BTS"),
            song(4, "Кукушка", "Кино"),
        )
        val content = """
            #EXTM3U
            music/紅蓮華.flac
            #EXTINF:200,Кино - Кукушка
            other/track01.mp3
            music/봄날.mp3
            music/夜に駆ける.m4a
            music/存在しない.mp3
        """.trimIndent()

        val result = M3uPlaylistImporter.match(content, library)
        assertEquals(listOf(2L, 4L, 3L, 1L, null), result.map { it.song?.id })
    }

    private fun song(id: Long, title: String, artist: String, displayName: String = "$title.mp3") = SongEntity(
        id = id,
        mediaUri = "content://library/$displayName",
        displayName = displayName,
        title = title,
        artist = artist,
        album = "Album",
        durationMs = 1,
    )
}
