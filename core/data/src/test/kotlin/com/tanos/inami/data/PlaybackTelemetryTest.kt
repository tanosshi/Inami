package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackTelemetryTest {

    @Test
    fun `disabled Last fm never sends playback data`() = runTest {
        val fixture = fixture(false, UnconfinedTestDispatcher(testScheduler))
        fixture.telemetry.attach(backgroundScope)
        advanceUntilIdle()

        fixture.playThrough(this, 0L..31_000L)

        coVerify(exactly = 0) { fixture.lastFm.updateNowPlaying(any()) }
        coVerify(exactly = 0) { fixture.lastFm.scrobble(any()) }
    }

    @Test
    fun `enabled Last fm sends now playing and completed scrobble`() = runTest {
        val fixture = fixture(true, UnconfinedTestDispatcher(testScheduler))
        fixture.telemetry.attach(backgroundScope)
        advanceUntilIdle()

        fixture.playThrough(this, 0L..31_000L)

        coVerify(exactly = 1) { fixture.lastFm.updateNowPlaying(any()) }
        coVerify(exactly = 1) { fixture.lastFm.scrobble(any()) }
    }

    @Test
    fun `offline mode queues the scrobble but announces nothing`() = runTest {
        val fixture = fixture(true, UnconfinedTestDispatcher(testScheduler), offlineMode = true)
        fixture.telemetry.attach(backgroundScope)
        advanceUntilIdle()

        fixture.playThrough(this, 0L..31_000L)

        coVerify(exactly = 0) { fixture.lastFm.updateNowPlaying(any()) }
        coVerify(exactly = 1) { fixture.lastFm.scrobble(any()) }
        coVerify(exactly = 0) { fixture.lastFm.flushPendingScrobbles() }
    }

    @Test
    fun `seeking ahead does not count as listening`() = runTest {
        val fixture = fixture(true, UnconfinedTestDispatcher(testScheduler))
        fixture.telemetry.attach(backgroundScope)
        advanceUntilIdle()

        fixture.playThrough(this, 0L..2_000L)
        fixture.tick(45_000L)
        fixture.playThrough(this, 45_000L..47_000L)

        coVerify(exactly = 0) { fixture.lastFm.scrobble(any()) }
    }

    @Test
    fun `repeating a track scrobbles each listen`() = runTest {
        val fixture = fixture(true, UnconfinedTestDispatcher(testScheduler))
        fixture.telemetry.attach(backgroundScope)
        advanceUntilIdle()

        fixture.playThrough(this, 0L..58_000L)
        fixture.playThrough(this, 0L..31_000L)

        coVerify(exactly = 2) { fixture.lastFm.scrobble(any()) }
    }

    @Test
    fun `player duration marks persisted play as completed when song duration is unknown`() = runTest {
        val fixture = fixture(false, UnconfinedTestDispatcher(testScheduler))
        fixture.telemetry.attach(backgroundScope)
        advanceUntilIdle()

        fixture.playThrough(this, 0L..31_000L)

        coVerify(exactly = 1) {
            fixture.playStats.record(
                match { event -> event.songId == 1L && event.msPlayed >= 30_000L && event.completed },
            )
        }
    }

    private fun fixture(scrobblingEnabled: Boolean, dispatcher: TestDispatcher, offlineMode: Boolean = false): Fixture {
        val playerState = MutableStateFlow(PlaybackState())
        val positionState = MutableStateFlow(PlaybackPositionState())
        val settings = MutableStateFlow(
            AppSettings(scrobblingEnabled = scrobblingEnabled, networking = NetworkingSettings(offlineMode = offlineMode)),
        )
        val player = mockk<PlayerController> {
            every { state } returns playerState
            every { this@mockk.positionState } returns positionState
        }
        val lastFm = mockk<LastFmRepository>(relaxed = true)
        val playStats = mockk<PlayStatsRepository>(relaxed = true)
        val telemetry = PlaybackTelemetry(
            playerController = player,
            playStatsRepository = javax.inject.Provider { playStats },
            lastFmRepository = javax.inject.Provider { lastFm },
            settingsRepository = mockk {
                every { observeSettings() } returns settings
            },
            telemetryRepository = javax.inject.Provider { mockk(relaxed = true) },
            loveSync = javax.inject.Provider { mockk(relaxed = true) },
            streamedPlays = javax.inject.Provider { mockk(relaxed = true) },
            musicServers = javax.inject.Provider { mockk(relaxed = true) },
            ioDispatcher = dispatcher,
        )
        return Fixture(telemetry, playerState, positionState, lastFm, playStats)
    }

    private data class Fixture(
        val telemetry: PlaybackTelemetry,
        val playerState: MutableStateFlow<PlaybackState>,
        val positionState: MutableStateFlow<PlaybackPositionState>,
        val lastFm: LastFmRepository,
        val playStats: PlayStatsRepository,
    ) {
        fun tick(positionMs: Long) {
            playerState.value = playingState()
            positionState.value = PlaybackPositionState(positionMs = positionMs)
        }

        fun playThrough(scope: TestScope, range: LongRange) {
            var position = range.first
            while (position <= range.last) {
                tick(position)
                scope.advanceUntilIdle()
                position += 500L
            }
        }

        private fun playingState() = PlaybackState(
            currentSong = Song(
                id = 1L,
                title = "Track",
                artist = "Artist",
                album = "Album",
                durationMs = 0L,
                sourceUri = "content://song/1",
            ),
            isPlaying = true,
            durationMs = 60_000L,
        )
    }
}
