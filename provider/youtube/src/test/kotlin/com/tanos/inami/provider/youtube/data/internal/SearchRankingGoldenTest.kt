package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.model.uploaderArtistOrNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real YouTube and SoundCloud answers recorded on 2026-12-12 (`search-golden.tsv`: query, source, title, uploader,
 * seconds, views). Each case names the row a listener expects first, so a ranking tweak that fixes one query
 * cannot quietly break the others.
 */
class SearchRankingGoldenTest {

    private val fixture: Map<String, Map<StreamSource, List<RemoteTrack>>> by lazy { loadFixture() }

    @Test
    fun `popular original beats exact-title uploads`() = assertTop("fallen kingdom") { artistIs("captainsparklez") }

    @Test
    fun `hit songs come from their artist`() {
        assertTop("blinding lights") { artistIs("the weeknd") }
        assertTop("viva la vida") { artistIs("coldplay") }
        assertTop("bohemian rhapsody") { artist.contains("queen") }
        assertTop("mr brightside") { artist.contains("killers") }
    }

    @Test
    fun `artist query leads with that artist`() = assertTop("radiohead") { artistIs("radiohead") }

    @Test
    fun `artist and title query finds that recording`() {
        assertTop("skrillex rumble") { title.contains("rumble") && artist.contains("skrillex") }
        assertTop("gustixa fallen kingdom") { artist.contains("gustixa") }
        assertTop("yoasobi idol") { artist.contains("yoasobi") }
    }

    @Test
    fun `niche upload still wins when the query names it`() = assertTop("takiri fallen kingdom") { artistIs("takiri") }

    @Test
    fun `asked-for versions are not penalised away`() =
        assertTop("levitating remix") { title.contains("levitating") && title.contains("remix") }

    @Test
    fun `version words alone do not pull in other songs`() {
        val query = "ステップ！ - GAME VERSION"
        assertTop(query) { title.startsWith("ステップ") && artist.contains("mio honda") }
        val head = rankLikeTheApp(query).take(5)
        assertTrue(
            "rows without the song name in the top 5: " + head.joinToString { "${it.artist} — ${it.title}" },
            head.all { "ステップ" in "${it.artist} ${it.title}" },
        )
    }

    @Test
    fun `misspelled hit finds its artist and drops talks with music-only on`() {
        val query = "imposter syndrome"
        assertTop(query) { artistIs("sidney gish") && title.contains("syndrome") }
        val head = rankLikeTheApp(query).take(8)
        assertTrue(
            "official \"Impostor Syndrome\" missing from the top 3: " + head.take(3).joinToString { "${it.artist} — ${it.title}" },
            head.take(3).any { it.title == "Impostor Syndrome" && it.artist == "Sidney Gish" },
        )
        assertTrue(
            "talks or credits upside down in the top 8: " + head.joinToString { "${it.artist} — ${it.title}" },
            head.none { it.artist.orEmpty().contains("TED") || it.title.equals("Sidney Gish", ignoreCase = true) },
        )
    }

    private fun rankLikeTheApp(query: String): List<RemoteTrack> =
        SearchResultRanking.rank(query, SearchCreditConsensus.apply(fixture.getValue(query)))

    private class Row(track: RemoteTrack) {
        val title = track.title.lowercase()
        val artist = track.artist.orEmpty().lowercase()
        fun artistIs(name: String) = artist == name || artist.startsWith("$name ") || artist.startsWith("$name,")
    }

    private fun assertTop(query: String, expectation: Row.() -> Boolean) {
        val ranked = rankLikeTheApp(query)
        val top = ranked.first()
        assertTrue(
            "\"$query\" ranked ${top.artist} — ${top.title} first; top 5: " +
                ranked.take(5).joinToString { "${it.artist} — ${it.title}" },
            Row(top).expectation(),
        )
    }

    private fun loadFixture(): Map<String, Map<StreamSource, List<RemoteTrack>>> {
        val lines = checkNotNull(javaClass.classLoader?.getResource("search-golden.tsv")).readText().lines()
        return lines.filter(String::isNotBlank).mapIndexedNotNull { index, line ->
            val (query, source, title, uploader, seconds, views) = line.split('\t').let { it + List(6 - it.size) { "" } }
            val backend = StreamSource.valueOf(source)
            val channel = if (backend == StreamSource.NEWPIPE) uploader.substringBefore(" and ") else uploader
            val raw = RemoteTrack(
                sourceId = "$source:$index",
                sourceUrl = "https://example.test/$source/$index",
                title = title,
                artist = channel.uploaderArtistOrNull(),
                durationMs = ((seconds.toDoubleOrNull() ?: 0.0) * 1000).toLong(),
                backend = backend,
                youtubeInfo = YouTubeMusicResultInfo(videoId = "video$index").takeIf { backend == StreamSource.NEWPIPE },
                viewCount = views.toLongOrNull() ?: 0L,
            )
            if (!MusicResultFilter.isMusic(raw)) return@mapIndexedNotNull null
            val (artist, cleanTitle) = SoulseekMatching.normalizeArtistTitle(raw.artist.orEmpty(), title)
            query to raw.copy(title = cleanTitle.ifBlank { title }, artist = artist.ifBlank { null })
        }.groupBy({ it.first }, { it.second }).mapValues { (_, tracks) -> tracks.groupBy(RemoteTrack::backend) }
    }

    private operator fun <T> List<T>.component6(): T = this[5]
}
