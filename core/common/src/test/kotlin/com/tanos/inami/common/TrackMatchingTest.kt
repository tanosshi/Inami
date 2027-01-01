package com.tanos.inami.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TrackMatchingTest {

    private fun score(title: String, artist: String? = "Sabrina Carpenter", duration: Long = 0L, target: String = "Espresso", targetDuration: Long = 0L) =
        TrackMatching.score(target, "Sabrina Carpenter", targetDuration, title, artist, duration)

    @Test
    fun `sped up and slowed uploads are rejected`() {
        assertNull(score("Espresso (Sped Up)"))
        assertNull(score("espresso - sped up version"))
        assertNull(score("Espresso slowed + reverb"))
        assertNull(score("Espresso (Nightcore)"))
    }

    @Test
    fun `remixes live and covers are rejected unless asked for`() {
        assertNull(score("Espresso (Remix)"))
        assertNull(score("Espresso (Live at the Grammys)"))
        assertNull(score("Espresso - Acoustic"))
        assertNull(score("Espresso cover", artist = "Some Singer"))
        assertNotNull(score("Espresso (Mark Ronson Remix)", target = "Espresso (Mark Ronson Remix)"))
    }

    @Test
    fun `official decorations still match`() {
        assertNotNull(score("Sabrina Carpenter - Espresso (Official Video)"))
        assertNotNull(score("Espresso [Official Audio]"))
        assertNotNull(score("Espresso (Lyrics)", artist = "Sabrina Carpenter - Topic"))
    }

    @Test
    fun `a stripped tag is caught by the length`() {
        assertNull(score("Espresso", duration = 150_000L, targetDuration = 175_000L))
        assertNotNull(score("Espresso", duration = 176_000L, targetDuration = 175_000L))
    }

    @Test
    fun `best prefers the clean recording`() {
        data class Hit(val title: String, val artist: String, val duration: Long)
        val hits = listOf(
            Hit("Espresso (sped up)", "Speed Songs", 150_000L),
            Hit("Espresso", "Sabrina Carpenter - Topic", 175_500L),
            Hit("Espresso (Official Video)", "Sabrina Carpenter", 180_000L),
        )
        val best = TrackMatching.best("Espresso", "Sabrina Carpenter", 175_000L, hits, { it.title }, { it.artist }, { it.duration })
        assertEquals("Espresso", best?.title)
    }

    @Test
    fun `fan re-uploads and previews are rejected`() {
        assertNull(score("Espresso (Official Instrumental) Male Pitch", artist = "TheQueen48"))
        assertNull(score("Espresso Male Pitch", artist = "Sabrina Carpenter"))
        assertNull(score("Espresso", artist = "Kaylee"))
        assertNull(score("Espresso [Edit Audio]"))
        assertNull(score("Espresso", duration = 30_000L))
        assertNotNull(score("Espresso", artist = "SabrinaCarpenterVEVO", duration = 176_000L))
    }

    @Test
    fun `altered uploads are recognised however the tag is written`() {
        listOf(
            "Espresso (𝘀𝗹𝗼𝘄𝗲𝗱)", "Espresso ｓｐｅｄ ｕｐ", "Espresso ꜱʟᴏᴡᴇᴅ", "Espresso s l o w e d", "Espresso spedup", "Espresso slowed+reverb",
            "Espresso 1.25x", "Espresso (0,8x)", "Espresso (slow version)", "Espresso speeded up", "Espresso 432hz",
            "Espresso (acelerada)", "Espresso (ralentizado)", "Espresso (ускоренная)", "Espresso (Hızlandırılmış)", "Espresso (yavaşlatılmış)",
            "Espresso 倍速", "Espresso (ライブ)",
        ).forEach { assertNull(it, score(it)) }
        listOf("Espresso", "Éspresso", "Espresso™", "ＥＳＰＲＥＳＳＯ", "Espresso (2x Platinum)").forEach { assertNotNull(it, score(it)) }
        assertNotNull(score("Slow Down", target = "Slow Down"))
    }

    @Test
    fun `a small change of speed shows in the length`() {
        assertEquals(false, TrackMatching.sameLength(329_240L, 323_840L))
        assertEquals(true, TrackMatching.sameLength(329_240L, 330_000L))
        assertEquals(true, TrackMatching.sameLength(0L, 330_000L))
    }

    @Test
    fun `unrelated titles do not match`() {
        assertNull(score("Please Please Please"))
    }

    @Test
    fun `scrobble titles keep a dash that opens a version`() {
        assertEquals("My Destiny - 2026 Edit", TrackMatching.scrobbleTitle("My Destiny - 2026 Edit", "Delinquent"))
        assertEquals("ステップ！ - GAME VERSION", TrackMatching.scrobbleTitle("ステップ！ - GAME VERSION", "本田未央 (CV: 原 紗友里)"))
        assertEquals("Black Sheep - Brie Larson Vocal Version", TrackMatching.scrobbleTitle("Black Sheep - Brie Larson Vocal Version", "Metric"))
        assertEquals("Espresso", TrackMatching.scrobbleTitle("Sabrina Carpenter - Espresso", "Sabrina Carpenter"))
        assertEquals("Espresso", TrackMatching.scrobbleTitle("Sabrina Carpenter - Espresso [Official Video]"))
    }

    @Test
    fun `other versions are told apart from the recording`() {
        assertEquals(true, TrackMatching.isOtherVersion("Internet Girl", "KATSEYE - INTERNET GIRL (PERFORMANCE)"))
        assertEquals(true, TrackMatching.isOtherVersion("every day", "bo en - every day [8 bit; VRC6]"))
        assertEquals(false, TrackMatching.isOtherVersion("Espresso", "Sabrina Carpenter - Espresso (Official Video)"))
        assertEquals(false, TrackMatching.isOtherVersion("Medley", "Artist - Medley"))
    }

    @Test
    fun `a song named after its artist is not any song of that name`() {
        fun score(title: String, artist: String) = TrackMatching.score("Perfume", "Perfume", 0L, title, artist, 0L)
        assertNull(score("Perfume", "YANG YOSEOP & Cube girls"))
        assertNull(score("Teu Perfume 2", "2ndMoonx"))
        assertNotNull(score("Perfume", "Perfume"))
        assertNotNull(score("Perfume - Perfume", "kscj1126"))
    }
}
