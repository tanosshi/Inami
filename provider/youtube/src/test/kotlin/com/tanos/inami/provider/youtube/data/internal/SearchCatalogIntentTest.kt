package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchCatalogIntentTest {

    @Test
    fun `a video both searches return takes the catalog credit and keeps its regular place`() {
        val regular = listOf(video("v0", "Not Just a Machine - Kara ((From \"Detroit:Become Human\" Soundtrack))", "Philip Sheppard", 54_000))
        val songs = listOf(song("v0", "Not Just a Machine - Kara ((From \"Detroit:Become Human\" Soundtrack))", "Philip Sheppard", 54_000))

        val merged = SearchPipeline.withCatalogSongs(regular, songs)

        assertEquals(1, merged.size)
        val info = merged.single().youtubeInfo!!
        assertEquals("song", info.resultType)
        assertEquals(0, info.catalogRank)
        assertEquals(0, info.videoRank)
    }

    @Test
    fun `catalog song titles keep their dash and lose doubled brackets`() {
        val shown = SearchPipeline.normalizedDisplay(
            song("a", "Dark Night - Kara ((From \"Detroit:Become Human\" Soundtrack))", "Philip Sheppard", 312_000),
            "dark night kara",
        )

        assertEquals("Dark Night - Kara (From \"Detroit:Become Human\" Soundtrack)", shown.title)
        assertEquals("Philip Sheppard", shown.artist)
    }

    @Test
    fun `a translated tail gives way to the native title but a romanization stays`() {
        val translated = song("a", "魔理沙は大変なものを盗んでいきました - Marisa Stole Precious Thing", "IOSYS", 242_000)
        val romanized = song("b", "ままく - Mamaku", "Mariko Goto", 187_000)

        assertEquals("魔理沙は大変なものを盗んでいきました", SearchPipeline.normalizedDisplay(translated, "marisa stole the precious thing").title)
        assertEquals("Mamaku", SearchPipeline.normalizedDisplay(romanized, "mariko goto mamaku").title)
        assertEquals("ままく", SearchPipeline.normalizedDisplay(romanized, "ままく").title)
    }

    @Test
    fun `a member channel naming its band credits the band`() {
        val shown = SearchPipeline.normalizedDisplay(video("a", "夕方のピアノ　神聖かまってちゃん", "大島亮介（神聖かまってちゃん）", 214_000))

        assertEquals("神聖かまってちゃん", shown.artist)
        assertEquals("夕方のピアノ", shown.title)
    }

    @Test
    fun `the catalog top song wins a lyric query when regular youtube agrees`() {
        val ranked = rank(
            "and im going back to 505",
            regular = listOf(
                video("v0", "505", "Arctic Monkeys", 252_000, views = 30_000_000),
                video("v1", "i'm going back to 505", "aeris", 253_000, views = 4_500_000),
            ),
            songs = listOf(song("s0", "505", "Arctic Monkeys", 254_000)),
            soundCloud = listOf(cloud("c0", "im going back to 505", "pxxy", 130_000)),
        )

        assertEquals("505", ranked.first().title)
    }

    @Test
    fun `the catalog top song alone is not trusted`() {
        val ranked = rank(
            "and im going back to 505",
            regular = listOf(video("v0", "i'm going back to 505", "aeris", 253_000)),
            songs = listOf(song("s0", "Window Shopper", "50 Cent", 191_000)),
            soundCloud = emptyList(),
        )

        assertEquals("i'm going back to 505", ranked.first().title)
    }

    @Test
    fun `a row spelling out artist and title beats the artist's fallback hit`() {
        val ranked = rank(
            "snafu why as soon as we become so close",
            regular = listOf(video("v0", "blooming", "snafu", 262_000, views = 2_000_000)),
            songs = listOf(song("s0", "blooming", "snafu", 262_000)),
            soundCloud = listOf(cloud("c0", "Why As Soon As We Become So Close", "Snafu", 151_000)),
        )

        assertEquals("Why As Soon As We Become So Close", ranked.first().title)
    }

    @Test
    fun `strict search lets only the catalog top song through without the typed words`() {
        val rows = SearchPipeline.withCatalogSongs(
            listOf("a", "b", "c", "d").map { video(it, "and you don't seem to understand $it", "x", 200_000) },
            listOf(song("s0", "Duvet", "bôa", 204_000), song("s1", "Sailor Song", "Gigi Perez", 212_000)),
        )

        val kept = SearchPipeline.cleanProviderRows("and you don't seem to understand", rows, strict = true, musicOnly = true)

        assertEquals(listOf("Duvet"), kept.filter { it.youtubeInfo?.catalogRank != null }.map { it.title })
        assertNull(kept.firstOrNull { it.title == "Sailor Song" })
    }

    @Test
    fun `decorative bylines, spaced underscores and em dash credits read cleanly`() {
        assertEquals("repeat", SearchPipeline.normalizedDisplay(cloud("a", "repeat by ɖʝ ʐʊք ʀǟɨɨɨ", "DJ ZUP RAIii", 92_000)).title)
        val underscored = SearchPipeline.normalizedDisplay(cloud("b", "DJ ZUP RAIii _ Тараканы в моей коже", "namebyJuzo", 109_000))
        assertEquals("DJ ZUP RAIii" to "Тараканы в моей коже", underscored.artist to underscored.title)
        val dashed = SearchPipeline.normalizedDisplay(video("c", "губам — DJ ZUP RAIii", "zenin", 69_000))
        assertEquals("DJ ZUP RAIii" to "губам", dashed.artist to dashed.title)
    }

    private fun rank(query: String, regular: List<RemoteTrack>, songs: List<RemoteTrack>, soundCloud: List<RemoteTrack>): List<RemoteTrack> {
        val youtube = SearchPipeline.cleanProviderRows(query, SearchPipeline.withCatalogSongs(regular, songs), strict = true, musicOnly = true)
        val cloud = SearchPipeline.cleanProviderRows(query, soundCloud, strict = true, musicOnly = true)
        return SearchPipeline.rank(query, mapOf(StreamSource.NEWPIPE to youtube, StreamSource.SOUNDCLOUD to cloud), emptyMap())
    }

    private fun video(id: String, title: String, artist: String, durationMs: Long, views: Long = 0) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://youtube.test/watch?v=$id",
        title = title,
        artist = artist,
        durationMs = durationMs,
        backend = StreamSource.NEWPIPE,
        viewCount = views,
        youtubeInfo = YouTubeMusicResultInfo(videoId = id),
    )

    private fun song(id: String, title: String, artist: String, durationMs: Long) =
        video(id, title, artist, durationMs).let { it.copy(youtubeInfo = it.youtubeInfo!!.copy(resultType = "song")) }

    private fun cloud(id: String, title: String, artist: String, durationMs: Long) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://soundcloud.test/$id",
        title = title,
        artist = artist,
        durationMs = durationMs,
        backend = StreamSource.SOUNDCLOUD,
    )
}
