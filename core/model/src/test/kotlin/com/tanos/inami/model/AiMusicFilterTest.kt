package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiMusicFilterTest {
    private val filter = AiMusicFilter(
        listOf(
            AiArtist("Velvet Sundown", channelId = null),
            AiArtist("Kiesza", channelId = null),
            AiArtist("寿司娘", channelId = null),
            AiArtist("Deep Nocter", channelId = LISTED),
            AiArtist("Nova", channelId = LISTED_NOVA),
        ),
    )

    @Test
    fun `a listed channel blocks whatever the name says`() {
        assertTrue(filter.blocks(track("Someone else", LISTED)))
        assertTrue(filter.blocks(track("Nova", LISTED_NOVA)))
    }

    @Test
    fun `another channel clears a name from a list with channels`() {
        assertFalse(filter.blocks(track("Deep Nocter", OTHER)))
        assertTrue(filter.blocks(track("Deep Nocter")))
    }

    @Test
    fun `short names of real artists need a channel`() {
        assertFalse(filter.blocks(track("Nova")))
        assertFalse(filter.blocks(track("Kiesza")))
        assertTrue(filter.blocks(track("寿司娘")))
    }

    @Test
    fun `names match across case, punctuation and shared credits`() {
        assertTrue(filter.blocks(track("velvet  sundown!", OTHER)))
        assertTrue(filter.blocks(track("Adele, Velvet Sundown")))
        assertTrue(filter.blocks(track("Adele feat. Velvet Sundown")))
        assertTrue(filter.blocks(RemoteArtist("1", "Velvet Sundown")))
        assertFalse(filter.blocks(track("Velvet Sundowners")))
        assertFalse(filter.blocks(track(null)))
    }

    @Test
    fun `a video seen under a listed channel stays blocked without it`() {
        assertFalse(filter.blocks(track("Unknown", videoId = VIDEO)))
        assertTrue(filter.blocks(track("Unknown", LISTED, videoId = VIDEO)))
        assertTrue(filter.blocks(track("Unknown", videoId = VIDEO)))
    }

    @Test
    fun `fingerprint follows the lists`() {
        assertEquals(0, AiMusicFilter.Empty.fingerprint)
        assertFalse(AiMusicFilter.Empty.blocks(track("Velvet Sundown", LISTED)))
        val one = listOf(AiArtist("Velvet Sundown", null))
        assertEquals(AiMusicFilter(one).fingerprint, AiMusicFilter(one).fingerprint)
        assertNotEquals(AiMusicFilter(one).fingerprint, filter.fingerprint)
    }

    @Test
    fun `explicit songs are hidden but still play`() {
        val filter = AiMusicFilter(emptyList(), hidesExplicit = true)
        val marked = track("Eminem", videoId = VIDEO).copy(title = "Kill You", explicit = true)
        val upload = track("eminem", videoId = "upload").copy(title = "KILL YOU")
        assertTrue(filter.hides(marked))
        assertFalse(filter.blocks(marked))
        assertFalse(filter.hides(upload))
        filter.learnExplicit(listOf(marked))
        assertTrue(filter.hides(upload))
        assertTrue(filter.hides(marked.copy(explicit = false)))
        assertTrue(filter.hides(track("Someone").copy(title = "Song (Explicit)")))
        assertFalse(filter.hides(track("Someone").copy(title = "Explicit")))
        assertFalse(AiMusicFilter.Empty.hides(marked))
        assertNotEquals(AiMusicFilter.Empty.fingerprint, filter.fingerprint)
    }

    @Test
    fun `a clean version of an explicit song stays`() {
        val filter = AiMusicFilter(emptyList(), hidesExplicit = true)
        val explicit = track("Eminem", videoId = "explicit").copy(title = "Stan", explicit = true)
        val clean = track("Eminem", videoId = "clean").copy(title = "Stan")
        filter.learnExplicit(listOf(explicit, clean))
        assertTrue(filter.hides(explicit.copy(explicit = false)))
        assertFalse(filter.hides(clean))
        assertFalse(filter.hides(track("Eminem", videoId = "edit").copy(title = "Stan (Radio Edit)")))
    }

    @Test
    fun `other videos of an explicit song are hidden with it`() {
        val filter = AiMusicFilter(emptyList(), hidesExplicit = true)
        filter.learnExplicit(
            listOf(
                track("Cardi B, Megan Thee Stallion", videoId = "wap").copy(title = "WAP (feat. Megan Thee Stallion)", explicit = true),
                track("Kendrick Lamar", videoId = "humble").copy(title = "HUMBLE.", explicit = true),
                track("Kendrick Lamar", videoId = "i").copy(title = "i", explicit = true),
            ),
        )
        fun hides(artist: String, title: String) = filter.hides(track(artist).copy(title = title))
        assertTrue(hides("Vietsub", "WAP - Cardi B ft. Megan Thee Stallion | Lyrics Video (E)"))
        assertTrue(hides("Kendrick Lamar", "DNA./HUMBLE."))
        assertFalse(hides("Kendrick Lamar", "All the Stars (i)"))
        assertFalse(hides("Megan Thee Stallion", "Savage"))
        assertFalse(hides("Someone Else", "Humble"))
    }

    @Test
    fun `an explicit song is found without its artist or with a misspelt one`() {
        val filter = AiMusicFilter(emptyList(), hidesExplicit = true)
        filter.learnExplicit(listOf(track("Nicki Minaj", videoId = "explicit").copy(title = "Super Freaky Girl", explicit = true)))
        fun hides(artist: String?, title: String) = filter.hides(track(artist).copy(title = title))
        assertTrue(hides(null, "Super Freaky Girl"))
        assertTrue(hides("Unknown artist", "Super Freaky Girl"))
        assertTrue(hides("Nikki Minaj", "Super Freaky Girl (Romza Bootleg)"))
        assertFalse(hides("Mia Love", "Super Freaky Girl"))
        assertFalse(hides(null, "Freaky Girl"))
    }

    private fun track(artist: String?, vararg channels: String, videoId: String = "$artist ${channels.toList()}") = RemoteTrack(
        sourceId = videoId,
        sourceUrl = "https://music.youtube.com/watch?v=$videoId",
        title = "Song",
        artist = artist,
        backend = StreamSource.NEWPIPE,
        youtubeInfo = YouTubeMusicResultInfo(videoId = videoId, channelIds = channels.toList()),
    )

    private companion object {
        const val VIDEO = "abcdefghijk"
        const val LISTED = "UC--EHQ0X8Ov3xOmDsxGVgAA"
        const val LISTED_NOVA = "UC--QI2H-8rW2yEMZVMruqxQ"
        const val OTHER = "UC--igs9PF4teKwR9UVonlTw"
    }
}
