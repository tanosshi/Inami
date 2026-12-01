package com.tanos.inami.provider.youtube.data.impl

import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.provider.youtube.data.internal.SponsorSegmentCache
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SponsorCategory
import com.tanos.inami.model.SponsorSegment
import com.tanos.inami.provider.youtube.network.SponsorBlockClient
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SponsorBlockRepositoryImplTest {
    private val song = Song(
        id = -5,
        title = "Song",
        artist = "Artist",
        album = "",
        durationMs = 240_000,
        sourceUri = "https://www.youtube.com/watch?v=abcdefghijk",
        source = SongSource.STREAM,
        streamSourceUrl = "https://www.youtube.com/watch?v=abcdefghijk",
    )
    private val position = MutableStateFlow(PlaybackPositionState())
    private val playback = MutableStateFlow(PlaybackState(currentSong = song))
    private val player = mockk<PlayerController>(relaxed = true) {
        every { state } returns playback
        every { positionState } returns position
    }
    private val settings = mockk<SettingsRepository> { every { observeSettings() } returns flowOf(AppSettings()) }
    private val client = mockk<SponsorBlockClient> {
        coEvery { segments(any(), any()) } returns listOf(SponsorSegment(10_000, 30_000, SponsorCategory.MUSIC_OFFTOPIC))
    }

    private fun TestScope.repository() = SponsorBlockRepositoryImpl(
        player,
        settings,
        SponsorSegmentCache(client, settings, backgroundScope),
        StandardTestDispatcher(testScheduler),
    ).also { it.attach(backgroundScope) }

    private fun TestScope.at(ms: Long) {
        position.value = PlaybackPositionState(positionMs = ms)
        runCurrent()
    }

    @Test
    fun landingInsideTheSegmentAfterASkipDoesNotPinPlayback() = runTest {
        repository()
        runCurrent()
        at(10_200)
        // The stream seek lands on a keyframe before the target, still inside the segment.
        at(28_000)
        at(28_500)
        verify(exactly = 1) { player.seekToExact(30_000) }
    }

    @Test
    fun anOpeningSegmentIsSkippedOnceTheStreamIsResolvedBeforeAnyPositionArrives() = runTest {
        coEvery { client.segments(any(), any()) } returns listOf(SponsorSegment(0, 18_700, SponsorCategory.MUSIC_OFFTOPIC))
        repository()
        runCurrent()
        verify(exactly = 0) { player.seekToExact(any()) }

        playback.value = PlaybackState(currentSong = song.copy(sourceUri = "https://rr1.googlevideo.com/videoplayback?itag=251"))
        runCurrent()

        verify(exactly = 1) { player.seekToExact(18_700) }
        at(200)
        verify(exactly = 1) { player.seekToExact(18_700) }
    }

    @Test
    fun goingBackBeforeTheSegmentSkipsItAgain() = runTest {
        repository()
        runCurrent()
        at(10_200)
        at(31_000)
        at(2_000)
        at(10_100)
        verify(exactly = 2) { player.seekToExact(30_000) }
    }
}
