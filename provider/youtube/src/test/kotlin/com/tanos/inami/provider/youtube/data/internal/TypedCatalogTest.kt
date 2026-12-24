package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypedCatalogTest {

    private val kero = song("ケロ⑨destiny", "Silver Forest", 182)

    @Test
    fun `garbled uploads take the catalog's name and merge`() {
        val ranked = rank(
            "silver forest kero 9 destiny",
            listOf(kero),
            upload("Silver Forest Kero ⑨ Destiny [English Subtitles]", "connieyisello1974", 183),
            upload("ケロ⑨destiny - kero9destiny", "Silver Forest", 183, type = "song"),
            upload("Silver Forest: Kero ⑨ Destiny REVERSED!", "PineappleProducer", 183),
            upload("Silver Forest Kero 9 Destiny", "Remilia Scarlet", 182, StreamSource.SOUNDCLOUD),
        )
        assertEquals("ケロ⑨destiny | Silver Forest", ranked.first())
        assertEquals(1, ranked.count { it == ranked.first() })
        assertTrue(ranked.any { "REVERSED" in it })
    }

    @Test
    fun `the typed reading finds the native title without a catalog`() {
        val ranked = rank(
            "silver forest kero 9 destiny",
            emptyList(),
            upload("Silver Forest Kero 9 Destiny", "Remilia Scarlet", 182, StreamSource.SOUNDCLOUD),
            upload("ケロ⑨destiny - kero9destiny", "Silver Forest", 183, type = "song"),
        )
        assertEquals("ケロ⑨destiny | Silver Forest", ranked.first())
    }

    @Test
    fun `a flipped upload is turned around`() {
        val songs = listOf(song("Catch Catch", "YENA", 180))
        assertEquals("Catch Catch | YENA", named(upload("YENA (Choi Yena) ｜Hup!", "Catch Catch", 185), songs))
        assertEquals("Catch Catch (Live) | YENA", named(upload("YENA (Live)", "Catch Catch", 185), songs))
    }

    @Test
    fun `an act and its self-titled song are not a flip`() {
        val songs = listOf(song("New Jeans", "NewJeans", 109))
        assertEquals("2026 Summer of NewJeans | NewJeans", named(upload("2026 Summer of NewJeans", "NewJeans", 60), songs))
    }

    @Test
    fun `other versions and covers keep their own names`() {
        val magic = listOf(song("Let Me Be With You", "ROUND TABLE featuring Nino", 278))
        val edit = "Let Me Be With You feat. Nino (Plexi. Edit)"
        assertEquals("$edit | ROUND TABLE featuring Nino", named(upload(edit, "ROUND TABLE featuring Nino", 278), magic))
        assertEquals("ケロ⑨destiny | marasy8", named(upload("ケロ⑨destiny", "marasy8", 182), listOf(kero)))
        val cover = SearchPipeline.normalizedDisplay(upload("Kero 9 Destiny (English Cover MV)", "DeltaSilver64", 200))
        assertEquals("Kero 9 Destiny (English Cover)", cover.title)
    }

    @Test
    fun `an official romanized title keeps its spelling`() {
        val ranked = rank(
            "Mariko Goto Mamaku",
            listOf(song("ままく", "Mariko Goto", 200)),
            upload("ままく - Mamaku", "Mariko Goto", 200, type = "song"),
            upload("Mariko Goto Mamaku", "someone", 201, StreamSource.SOUNDCLOUD),
        )
        assertEquals(listOf("Mamaku | Mariko Goto"), ranked)
    }

    @Test
    fun `reordered title words are another song`() {
        val info = SearchNaming.lookupInfo(upload("Dark Woods Circus", "Vocaloid", 239))!!
        assertFalse(TrackNamer.accepts(info, 239, song("Dark Circus Woods", "Echoes of Vocaloid", 238)))
    }

    @Test
    fun `score clips stay out unless asked for`() {
        val clip = upload("Silver Forest - Kero ⑨ Destiny [Klester's Lunatic] FC 99.76% +HD", "ptter", 200)
        assertTrue(MusicResultFilter.apply(listOf(clip), enabled = true, query = "kero 9 destiny").isEmpty())
        assertEquals(1, MusicResultFilter.apply(listOf(clip), enabled = true, query = "kero 9 destiny osu").size)
    }

    private fun named(track: RemoteTrack, songs: List<CoverMatch>) = TypedCatalog.apply(track, songs).let { "${it.title} | ${it.artist}" }

    private fun rank(query: String, songs: List<CoverMatch>, vararg rows: RemoteTrack): List<String> {
        val cleaned = rows.groupBy { it.backend }.mapValues { (_, tracks) ->
            SearchPipeline.cleanProviderRows(query, tracks, strict = true, musicOnly = true)
        }
        return SearchPipeline.rank(query, cleaned, emptyMap(), songs).map { "${it.title} | ${it.artist}" }
    }

    private fun song(title: String, artist: String, seconds: Int) =
        CoverMatch(artist = artist, title = title, album = null, artworkUrl = "cover", durationMs = seconds * 1000L)

    private fun upload(
        title: String,
        artist: String,
        seconds: Int,
        backend: StreamSource = StreamSource.NEWPIPE,
        type: String? = null,
    ) = RemoteTrack(
        sourceId = "$backend:$title",
        sourceUrl = "https://example.com/$title",
        title = title,
        artist = artist,
        durationMs = seconds * 1000L,
        backend = backend,
        youtubeInfo = YouTubeMusicResultInfo(resultType = type, videoId = title).takeIf { backend == StreamSource.NEWPIPE },
    )
}
