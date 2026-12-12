package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResultRankingTest {

    @Test
    fun `youtube and soundcloud copies merge into the soundcloud row with the fullest credit`() {
        val youtube = track("yt", "Rumble", "Skrillex, Fred again.. & Flowdan", 146_000, StreamSource.NEWPIPE)
        val soundCloud = track("sc", "Rumble", "Skrillex", 147_000, StreamSource.SOUNDCLOUD)

        val ranked = SearchResultRanking.rank(
            "skrillex",
            mapOf(StreamSource.NEWPIPE to listOf(youtube), StreamSource.SOUNDCLOUD to listOf(soundCloud)),
        )

        assertEquals(1, ranked.size)
        assertEquals(StreamSource.SOUNDCLOUD, ranked.single().backend)
        assertEquals("Skrillex, Fred again.. & Flowdan", ranked.single().artist)
    }

    @Test
    fun `feat spelling and noise brackets do not split one song`() {
        val first = track("a", "Bangarang feat. Sirah", "SKRILLEX", 215_000, StreamSource.NEWPIPE)
        val second = track("b", "Bangarang (feat. Sirah) [Official Audio]", "Skrillex", 219_000, StreamSource.NEWPIPE)

        val ranked = SearchResultRanking.rank("skrillex", mapOf(StreamSource.NEWPIPE to listOf(first, second)))

        assertEquals(listOf("a"), ranked.map { it.sourceId })
    }

    @Test
    fun `remixes and different durations stay separate`() {
        val original = track("orig", "Cinema", "Benny Benassi", 180_000, StreamSource.NEWPIPE)
        val remix = track("remix", "Cinema (Skrillex Remix)", "Benny Benassi", 307_000, StreamSource.SOUNDCLOUD)
        val extended = track("ext", "Cinema", "Benny Benassi", 420_000, StreamSource.SOUNDCLOUD)

        val ranked = SearchResultRanking.rank(
            "cinema",
            mapOf(StreamSource.NEWPIPE to listOf(original), StreamSource.SOUNDCLOUD to listOf(remix, extended)),
        )

        assertEquals(setOf("orig", "remix", "ext"), ranked.map { it.sourceId }.toSet())
    }

    @Test
    fun `repeated provider hits and shared soundcloud slugs never produce duplicate rows`() {
        val original = track("beabadoobee-the-way-things-go", "the way things go", "beabadoobee", 160_000, StreamSource.SOUNDCLOUD)
        val reupload = original.copy(sourceUrl = "https://soundcloud.com/fan/beabadoobee-the-way-things-go")

        val ranked = SearchResultRanking.rank(
            "beabadoobee",
            mapOf(StreamSource.SOUNDCLOUD to listOf(original, original, reupload)),
        )

        assertEquals(ranked.size, ranked.distinctBy { it.backend to it.sourceUrl }.size)
        assertEquals(1, ranked.count { it.sourceUrl == original.sourceUrl })
    }

    @Test
    fun `soulseek copies are never merged`() {
        val ranked = SearchResultRanking.rank(
            "rumble",
            mapOf(
                StreamSource.SOULSEEK to listOf(
                    soulseek("one", "Skrillex - Rumble.flac"),
                    soulseek("two", "Skrillex - Rumble.mp3"),
                ),
            ),
        )

        assertEquals(2, ranked.size)
    }

    @Test
    fun `artist matches outrank provider order and live sets sink`() {
        val livestream = track("live", "SKRILLEX (Full Set) @ ACL Festival [Livestream]", "ACL", 5_365_000, StreamSource.NEWPIPE)
        val remixByOther = track("remix", "Cinema (Skrillex Remix)", "Benny Benassi", 307_000, StreamSource.NEWPIPE)
        val song = track("song", "Bangarang", "Skrillex", 215_000, StreamSource.NEWPIPE)

        val ranked = SearchResultRanking.rank(
            "skrillex",
            mapOf(StreamSource.NEWPIPE to listOf(livestream, remixByOther, song)),
        )

        assertEquals("song", ranked.first().sourceId)
        assertEquals("live", ranked.last().sourceId)
    }

    @Test
    fun `repeated soulseek copies of one song do not crowd out other songs`() {
        val copies = (1..5).map { soulseek("peer$it", "Skrillex - Rumble.flac") }
        val other = track("other", "Bangarang", "Skrillex", 215_000, StreamSource.NEWPIPE)

        val ranked = SearchResultRanking.rank(
            "skrillex",
            mapOf(StreamSource.SOULSEEK to copies, StreamSource.NEWPIPE to listOf(other)),
        )

        assertTrue(ranked.indexOfFirst { it.sourceId == "other" } <= 1)
    }

    @Test
    fun `one song credited, sourced and renamed differently is one row`() {
        val ranked = SearchResultRanking.rank(
            "sexy magic",
            mapOf(
                StreamSource.NEWPIPE to listOf(
                    track("plain", "Sexy Magic", "CA7RIEL & Paco Amoroso", 196_000, StreamSource.NEWPIPE),
                    track("sourced", "Sexy Magic (from GTAVI: The Album) (feat. Grand Theft Auto VI)", "CA7RIEL & Paco Amoroso", 196_000, StreamSource.NEWPIPE),
                ),
                StreamSource.SOUNDCLOUD to listOf(
                    track(
                        "label",
                        "Sexy Magic (from GTAVI: The Album)",
                        "CA7RIEL & Paco Amoroso, PinkPantheress, Fred again.., Etienne de Crécy, Grand Theft Auto VI",
                        195_000,
                        StreamSource.SOUNDCLOUD,
                    ),
                ),
            ),
        )

        assertEquals(1, ranked.size)
    }

    private fun track(
        id: String,
        title: String,
        artist: String,
        durationMs: Long,
        backend: StreamSource,
    ) = RemoteTrack(
        sourceId = id,
        sourceUrl = "https://example.test/$id",
        title = title,
        artist = artist,
        durationMs = durationMs,
        backend = backend,
    )

    private fun soulseek(user: String, fileName: String) = RemoteTrack(
        sourceId = "$user:$fileName",
        sourceUrl = "$user:$fileName",
        title = "Rumble",
        artist = "Skrillex",
        durationMs = 146_000,
        backend = StreamSource.SOULSEEK,
        soulseekItem = SoulseekSearchItem(username = user, fileName = fileName, sizeBytes = 1_000_000L),
    )
}
