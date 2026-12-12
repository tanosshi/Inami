package com.tanos.inami.provider.youtube.data.internal

import com.tanos.inami.data.internal.SoulseekTrackInfo
import com.tanos.inami.data.metadata.CoverMatch
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A search recorded on the emulator (`device-trace-imposter.tsv`): the providers' raw rows, the catalog names the
 * device accepted, and the list it showed. Replaying the raw rows through [SearchPipeline] must show the same list,
 * so these tests prove what the phone shows rather than an approximation of it.
 */
class DeviceSearchReplayTest {

    @Test
    fun `replaying the recorded search shows what the device showed`() {
        val lines = checkNotNull(javaClass.classLoader?.getResource("device-trace-imposter.tsv")).readText()
            .lines().filter(String::isNotBlank).map { it.split('\t') }
        val query = lines.last { it[0] == "QUERY" }[1]
        val raw = lines.filter { it[0] == "RAW" }.mapIndexed { index, row ->
            val backend = StreamSource.valueOf(row[1])
            RemoteTrack(
                sourceId = "$backend:$index",
                sourceUrl = "https://example.test/$backend/$index",
                title = row[2],
                artist = row[3].ifBlank { null },
                durationMs = row[4].toLong(),
                backend = backend,
                viewCount = row[5].toLong(),
                youtubeInfo = row.getOrNull(6)?.takeIf(String::isNotBlank)?.let {
                    YouTubeMusicResultInfo(videoId = it, resultType = row.getOrNull(7)?.ifBlank { null })
                },
            )
        }.groupBy(RemoteTrack::backend)
        val covers = lines.filter { it[0] == "NAME" }.mapNotNull { row ->
            val key = SearchNaming.keyOf(SoulseekTrackInfo(artist = row[2], title = row[3], album = null)) ?: return@mapNotNull null
            key to CoverMatch(artist = row[6], title = row[5], album = null, artworkUrl = "cover", durationMs = row[7].toLong())
        }.toMap()
        val cleaned = raw.mapValues { (_, rows) -> SearchPipeline.cleanProviderRows(query, rows, strict = true, musicOnly = true) }
        val replayed = SearchPipeline.rank(query, cleaned, covers).map { "${it.title} | ${it.artist} | ${it.durationMs} | ${it.backend}" }
        val shown = lines.filter { it[0] == "FINAL" }.map { "${it[2]} | ${it[3]} | ${it[4]} | ${it[5]}" }
        // Android's regex \s also matches Unicode spaces (a hair space in "[ 10 HOURS]"); the JVM's does not.
        val spaces = Regex("[\\s\\p{Z}]+")
        assertEquals(shown.joinToString("\n") { it.replace(spaces, " ") }, replayed.joinToString("\n") { it.replace(spaces, " ") })
    }
}
