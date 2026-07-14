package com.tanos.inami.data.impl

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class StrictYouTubeSearchTest {
    @Test
    fun `first three youtube results are always preserved and later results require every token`() {
        val tracks = listOf(
            track("unrelated one"),
            track("unrelated two"),
            track("unrelated three"),
            track("Mix 2024", "Nightcore"),
            track("Nightcore mix", "Someone"),
            track("2024 compilation", "Someone"),
        )

        val filtered = applyStrictYouTubeSearch("nightcore 2024", tracks, enabled = true)

        assertEquals(listOf(tracks[0], tracks[1], tracks[2], tracks[3]), filtered)
    }

    @Test
    fun `query token order does not matter`() {
        val tracks = List(3) { track("free result $it") } + track("2024 nightcore mix")

        assertEquals(4, applyStrictYouTubeSearch("nightcore 2024", tracks, true).size)
    }

    @Test
    fun `disabled strict mode returns all results unchanged`() {
        val tracks = List(6) { track("result $it") }
        assertEquals(tracks, applyStrictYouTubeSearch("missing words", tracks, enabled = false))
    }

    @Test
    fun `enabled music filter keeps songs and drops non songs`() {
        val songByType = track(
            title = "typed song",
            youtubeInfo = YouTubeMusicResultInfo(resultType = "song"),
        )
        val songByCategory = track(
            title = "category song",
            youtubeInfo = YouTubeMusicResultInfo(category = "songs"),
        )
        val videoFallback = track(
            title = "video id only",
            youtubeInfo = YouTubeMusicResultInfo(videoId = "abc123"),
        )
        val video = track(
            title = "video",
            youtubeInfo = YouTubeMusicResultInfo(resultType = "video", category = "videos", videoId = "bad"),
        )
        val unknown = track("unknown")

        val filtered = listOf(songByType, songByCategory, videoFallback, video, unknown)
            .filterYouTubeMusicResults(enabled = true)

        assertEquals(listOf(songByType, songByCategory, videoFallback), filtered)
    }

    @Test
    fun `disabled music filter returns all results unchanged`() {
        val tracks = listOf(
            track("song", youtubeInfo = YouTubeMusicResultInfo(resultType = "song")),
            track("video", youtubeInfo = YouTubeMusicResultInfo(resultType = "video")),
            track("unknown"),
        )

        assertEquals(tracks, tracks.filterYouTubeMusicResults(enabled = false))
    }

    @Test
    fun `soundcloud results bypass youtube-only filters`() {
        val youtube = List(3) { track("free result $it") }
        val soundCloud = track("unrelated soundcloud result", backend = StreamSource.SOUNDCLOUD)

        assertEquals(
            youtube + soundCloud,
            applyStrictYouTubeSearch("missing tokens", youtube + soundCloud, enabled = true),
        )
        assertEquals(listOf(soundCloud), listOf(soundCloud).filterYouTubeMusicResults(enabled = true))
    }

    @Test
    fun `provider results are interleaved within the global limit`() {
        assertEquals(
            listOf("yt-1", "sc-1", "yt-2", "sc-2", "yt-3"),
            roundRobinMerge(
                groups = listOf(listOf("yt-1", "yt-2", "yt-3"), listOf("sc-1", "sc-2", "sc-3")),
                limit = 5,
            ),
        )
    }

    private fun track(
        title: String,
        artist: String? = null,
        youtubeInfo: YouTubeMusicResultInfo? = null,
        backend: StreamSource = StreamSource.NEWPIPE,
    ) = RemoteTrack(
        sourceId = title,
        sourceUrl = "https://youtube.test/$title",
        title = title,
        artist = artist,
        backend = backend,
        youtubeInfo = youtubeInfo,
    )
}
