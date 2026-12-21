package com.tanos.inami.feature.library.playlist

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SpotifyImportTrack
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyTrackMatchingTest {
    @Test
    fun `same title alone is rejected`() {
        val track = track("Song", "Artist", 0)

        assertEquals(0, spotifyMatchScore(candidate("Song", "Karaoke Hits", 0), track))
    }

    @Test
    fun `artist match survives a leading article`() {
        val title = "There Is a Light That Never Goes Out - 2011 Remaster"
        val score = spotifyMatchScore(
            candidate(title, "The Smiths", 244_500),
            track(title, "The Smiths", 244_000),
        )

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `close duration carries an unknown artist`() {
        val score = spotifyMatchScore(candidate("Song", null, 181_000), track("Song", "Artist", 180_000))

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `short artist names still match exactly`() {
        val score = spotifyMatchScore(candidate("Song", "AC/DC", 0), track("Song", "AC/DC", 0))

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `a longer unrelated title is rejected`() {
        val score = spotifyMatchScore(candidate("Another Song", "Artist", 180_000), track("Song", "Artist", 180_000))

        assertEquals(0, score)
    }

    @Test
    fun `remaster suffix does not hide the song`() {
        val score = spotifyMatchScore(
            candidate("Dreams", "Fleetwood Mac", 257_000),
            track("Dreams - 2004 Remaster", "Fleetwood Mac", 257_800),
        )

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `artist prefixes far apart are rejected`() {
        val score = spotifyMatchScore(candidate("Song", "Radio", 0), track("Song", "Radiohead", 0))

        assertEquals(0, score)
    }

    @Test
    fun `artist tokens do not match inside longer words`() {
        val score = spotifyMatchScore(candidate("Song", "Aphex Twin", 0), track("Song", "A\$AP Rocky", 0))

        assertEquals(0, score)
    }

    @Test
    fun `bracketed edition text is ignored`() {
        val score = spotifyMatchScore(
            candidate("Song (Official Video)", "Artist", 180_000),
            track("Song", "Artist", 180_000),
        )

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `native title before a romanized one matches`() {
        val wanted = track("モニタリング (feat. 初音ミク)", "DECO*27, Hatsune Miku", 176_800)

        assertTrue(spotifyMatchScore(candidate("モニタリング - Monitoring (feat. Hatsune Miku)", "DECO*27 & Hatsune Miku", 177_000), wanted) >= SPOTIFY_MATCH_THRESHOLD)
        assertTrue(spotifyMatchScore(candidate("ごめんね ごめんね - Gomennne Gomennne (feat. Hatsune Miku)", "KIKUO & Hatsune Miku", 286_000), track("ごめんね ごめんね", "Kikuo", 286_000)) >= SPOTIFY_MATCH_THRESHOLD)
        assertTrue(spotifyMatchScore(candidate("ラビットホール - Rabbit Hole", "DECO*27 & Hatsune Miku", 159_000), track("ラビットホール (feat. 初音ミク)", "DECO*27, Hatsune Miku", 159_000)) >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `unbracketed featuring credit is ignored`() {
        val score = spotifyMatchScore(candidate("Song feat. Guest", "Artist", 180_000), track("Song", "Artist", 180_000))

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `hiragana and katakana spellings match`() {
        val score = spotifyMatchScore(candidate("ゴメンネ", "Kikuo", 0), track("ごめんね", "Kikuo", 0))

        assertTrue(score >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `covers and alternate versions are rejected unless asked for`() {
        val wanted = track("Amanojaku", "164", 188_300)

        assertEquals(0, spotifyMatchScore(candidate("天ノ弱 (Cover) - Amanojaku (Cover)", "yukimi", 186_000), wanted))
        assertEquals(0, spotifyMatchScore(candidate("天ノ弱 -うぃんぐPiano Ver.- - Amanojaku -Wing Piano Ver.-", "Akie", 274_000), wanted))
        assertEquals(0, spotifyMatchScore(candidate("Song (Nightcore)", "Artist", 180_000), track("Song", "Artist", 180_000)))
        assertTrue(spotifyMatchScore(candidate("Song (Live)", "Artist", 180_000), track("Song - Live", "Artist", 180_000)) >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `same artist and length vouch for a title in another script`() {
        val wanted = track("Amanojaku", "164", 188_300)

        assertTrue(spotifyMatchScore(candidate("天ノ弱", "164", 187_000), wanted) >= SPOTIFY_MATCH_THRESHOLD)
        assertEquals(0, spotifyMatchScore(candidate("天ノ弱", "164", 200_000), wanted))
        assertTrue(
            spotifyMatchScore(
                candidate("Monitoring (feat. Hatsune Miku)", "DECO*27 & Hatsune Miku", 177_000),
                track("モニタリング (feat. 初音ミク)", "DECO*27, Hatsune Miku", 176_800),
            ) >= SPOTIFY_MATCH_THRESHOLD,
        )
        assertEquals(0, spotifyMatchScore(candidate("夏の終わり - Natsu no Owari", "Amanojaku", 188_000), wanted))
    }

    @Test
    fun `search query keeps the lead artist and a clean title`() {
        assertEquals("DECO*27 モニタリング", spotifySearchQuery(track("モニタリング (feat. 初音ミク)", "DECO*27, Hatsune Miku", 0)))
    }

    @Test
    fun `top result romanized in title and artist matches at the same length only`() {
        val wanted = track("5拍子", "ミドリ", 278_000)
        val romanized = candidate("Gobyoushi", "Midori", 278_500)
        assertTrue(spotifyMatchScore(romanized, wanted, standsOut = true) >= SPOTIFY_MATCH_THRESHOLD)
        assertEquals(0, spotifyMatchScore(romanized, wanted, standsOut = false))
        assertEquals(0, spotifyMatchScore(candidate("Gobyoushi", "Midori", 240_000), wanted, standsOut = true))
        assertEquals(0, spotifyMatchScore(candidate("Seishun Sanka", "Harukamirai", 278_000), wanted, standsOut = false))
    }

    @Test
    fun `stray latin in a japanese name does not hide its script`() {
        val wanted = track("黄色いバカンス", "桃月学園1年C組 feat. 片桐姫子", 277_000)
        val offered = candidate("Kiiroi Vacances", "Momotsuki Gakuen 1 Nen C Gumi feat. Himeko Katagiri", 278_000)
        assertTrue(spotifyMatchScore(offered, wanted, standsOut = true) >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `shared english half of a mixed title counts`() {
        val wanted = track("悲しみがとまらない\u3000I CAN'T STOP THE LONELINESS", "Anri", 263_000)
        val offered = candidate("Kanashimi ga Tomaranai I CAN'T STOP THE LONELINESS", "悲しみがとまらない", 267_000)
        assertTrue(spotifyMatchScore(offered, wanted, standsOut = true) >= SPOTIFY_MATCH_THRESHOLD)
    }

    @Test
    fun `act glued to the front of an upload title still matches`() {
        val wanted = track("GAME", "Perfume", 306_000)
        assertTrue(spotifyMatchScore(candidate("Perfume-GAME", "Miss Turbofox", 307_000), wanted, upload = true) >= SPOTIFY_MATCH_THRESHOLD)
        assertEquals(0, spotifyMatchScore(candidate("Perfume-GAME", "Miss Turbofox", 337_000), wanted, upload = true))
    }

    @Test
    fun `censored letters and articles do not split one title`() {
        val wanted = track("BLOWING MY FUCKING HEAD OFF WITH A M80", "slippymudman", 134_000)
        val upload = candidate("BLOWING MY F*CKING HEAD OFF WITH AN M80", "slippymudman", 135_000)
        assertTrue(spotifyMatchScore(upload, wanted, upload = true) >= SPOTIFY_MATCH_THRESHOLD)
        assertEquals(0, spotifyMatchScore(candidate("BLOWING MY HEAD OFF", "slippymudman", 135_000), wanted, upload = true))
    }

    @Test
    fun `uploads need the song's length`() {
        val wanted = track("am i overreacting", "hkmori", 176_000)
        assertEquals(0, spotifyMatchScore(candidate("Am I Overreacting", "Hkmori", 101_000), wanted, upload = true))
        assertTrue(spotifyMatchScore(candidate("am i overreacting", "hkmori", 179_000), wanted, upload = true) >= SPOTIFY_MATCH_THRESHOLD)
        assertTrue(spotifyMatchScore(candidate("hkmori", "am i overreacting", 177_000), wanted, upload = true) >= SPOTIFY_MATCH_THRESHOLD)
        assertEquals(0, spotifyMatchScore(candidate("hkmori", "am i overreacting", 177_000), wanted, upload = false))
    }

    @Test
    fun `only result at the song's length may vouch for another script`() = kotlinx.coroutines.runBlocking {
        val wanted = track("watashi no nusubito", "Ichiko Aoba", 311_000)
        val native = candidate("私の盗人 - remastered", "青葉市子", 312_000)
        val alone = SpotifyTrackMatcher(
            searchSongs = { _, _ -> Result.success(listOf(candidate("裸足の庭", "Ichiko Aoba", 206_000), native)) },
            searchVideos = { _, _ -> Result.success(emptyList()) },
        )
        assertEquals(312_000L, alone.match(wanted).getOrThrow()?.durationMs)
        val crowded = SpotifyTrackMatcher(
            searchSongs = { _, _ -> Result.success(listOf(candidate("hello", "Ichiko Aoba", 246_000), candidate("別の曲", "誰か", 311_500), native)) },
            searchVideos = { _, _ -> Result.success(emptyList()) },
        )
        assertEquals(null, crowded.match(wanted).getOrThrow())
    }

    @Test
    fun `matcher keeps spotify names and falls back to uploads`() = kotlinx.coroutines.runBlocking {
        val wanted = track("NO TIME FOR VENOM!", "QIREXX", 172_000)
        val matcher = SpotifyTrackMatcher(
            searchSongs = { _, _ -> Result.success(emptyList()) },
            searchVideos = { _, _ -> Result.success(listOf(candidate("NO TIME FOR VENOM!", "QIREXX", 174_000))) },
        )
        val match = matcher.match(wanted).getOrThrow()!!
        assertEquals("NO TIME FOR VENOM!", match.title)
        assertEquals("QIREXX", match.artist)
        assertTrue(match.namedByCatalog)
    }

    private fun track(title: String, artist: String, durationMs: Long) =
        SpotifyImportTrack(uri = "spotify:track:abc", title = title, artist = artist, durationMs = durationMs)

    private fun candidate(title: String, artist: String?, durationMs: Long) = RemoteTrack(
        sourceId = "video",
        sourceUrl = "https://music.youtube.com/watch?v=video",
        title = title,
        artist = artist,
        durationMs = durationMs,
        backend = StreamSource.NEWPIPE,
    )
}
