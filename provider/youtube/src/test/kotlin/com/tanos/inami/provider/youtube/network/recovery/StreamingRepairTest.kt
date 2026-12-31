package com.tanos.inami.provider.youtube.network.recovery

import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.YtDlpAutoUpdate
import com.tanos.inami.network.StreamingRepairStep
import com.tanos.inami.network.YtDlpAutoResult
import com.tanos.inami.network.YtDlpUpdateState
import com.tanos.inami.network.YtDlpUpdater
import com.tanos.inami.network.http.ConnectivityMonitor
import com.tanos.inami.provider.youtube.network.newpipe.BUNDLED_RECIPE
import com.tanos.inami.provider.youtube.network.newpipe.YouTubeDirectClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StreamingRepairTest {
    private val newer = BUNDLED_RECIPE.copy(revision = BUNDLED_RECIPE.revision + 1)
    private val health = YouTubeHealth { 1_000L }.apply {
        sourceFailed("song", java.io.IOException("refused"))
        songFailed("song")
        queued("song", "inami-lookup:song")
    }
    private val recipes = mockk<YouTubeRecipeStore>(relaxed = true) {
        every { current } returns BUNDLED_RECIPE
        coEvery { newer() } returns newer
    }
    private val direct = mockk<YouTubeDirectClient>(relaxed = true)
    private val trial = mockk<YouTubeTrial>()
    private val updater = mockk<YtDlpUpdater> { every { state } returns MutableStateFlow(YtDlpUpdateState()) }
    private var currentAddress = "inami-lookup:song"
    private val connected = MutableStateFlow(true)
    private val player = mockk<PlayerController>(relaxed = true) {
        every { state } answers { MutableStateFlow(
            PlaybackState(
                currentSong = Song(id = 1, title = "S", artist = "A", album = "", durationMs = 1, sourceUri = "x", source = SongSource.STREAM, streamSourceUrl = currentAddress),
                playbackError = "refused",
            ),
        ) }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a published list that plays the song is adopted and the song starts again`() = runTest {
        coEvery { direct.plays(BUNDLED_RECIPE, "song") } returns false
        coEvery { direct.plays(newer, "song") } returns true
        val repair = repair(YtDlpAutoUpdate.AFTER_FAILURES)

        repair.repair(YouTubeAlarm.SONGS)

        assertEquals(StreamingRepairStep.FIXED, repair.state.value.step)
        verify { recipes.adopt(newer) }
        verify { player.retryCurrent() }
        coVerify(exactly = 0) { updater.updateAutomatically() }
    }

    @Test
    fun `another song's error is not a reason to start music`() = runTest {
        currentAddress = "https://soundcloud.com/a/b"
        coEvery { direct.plays(any(), any()) } returns true
        val repair = repair(YtDlpAutoUpdate.AFTER_FAILURES)

        repair.repair(YouTubeAlarm.SONGS)

        assertEquals(StreamingRepairStep.FIXED, repair.state.value.step)
        verify(exactly = 0) { player.retryCurrent() }
    }

    @Test
    fun `trying again without a connection says so, and works once there is one`() = runTest(UnconfinedTestDispatcher()) {
        coEvery { direct.plays(any(), any()) } returns true
        val repair = repair(YtDlpAutoUpdate.AFTER_FAILURES)
        connected.value = false

        repair.start()
        assertEquals(StreamingRepairStep.FAILED, repair.state.value.step)
        assertEquals("No internet connection", repair.state.value.message)

        connected.value = true
        repair.start()
        assertEquals(StreamingRepairStep.FIXED, repair.state.value.step)
    }

    @Test
    fun `yt-dlp is the next try, and only when automatic updates are on`() = runTest {
        coEvery { direct.plays(any(), any()) } returns false
        coEvery { updater.updateAutomatically() } returns YtDlpAutoResult.UPDATED
        coEvery { trial.toolPlays("song") } returns true

        val off = repair(YtDlpAutoUpdate.OFF)
        off.repair(YouTubeAlarm.SONGS)
        assertEquals(StreamingRepairStep.FAILED, off.state.value.step)
        verify(exactly = 0) { player.retryCurrent() }

        val on = repair(YtDlpAutoUpdate.WEEKLY)
        on.repair(YouTubeAlarm.SONGS)
        assertEquals(StreamingRepairStep.FIXED, on.state.value.step)
        verify(exactly = 0) { recipes.adopt(any()) }
    }

    @Test
    fun `the schedule follows the choice and survives a clock that was turned back`() {
        val day = 24 * 60 * 60_000L
        assertEquals(false, YtDlpAutoUpdate.AFTER_FAILURES.isDue(0, 100 * day))
        assertEquals(false, YtDlpAutoUpdate.DAILY.isDue(day, 2 * day - 1))
        assertEquals(true, YtDlpAutoUpdate.DAILY.isDue(day, 2 * day))
        assertEquals(false, YtDlpAutoUpdate.WEEKLY.isDue(day, 7 * day))
        assertEquals(true, YtDlpAutoUpdate.WEEKLY.isDue(9 * day, day))
    }

    private fun TestScope.repair(mode: YtDlpAutoUpdate) = StreamingRepairImpl(
        context = RuntimeEnvironment.getApplication(),
        settings = mockk<SettingsRepository> {
            every { observeSettings() } returns flowOf(AppSettings(streamingEnabled = true, ytDlpAutoUpdate = mode))
        },
        health = health,
        recipes = recipes,
        direct = direct,
        trial = trial,
        updater = updater,
        connectivity = mockk<ConnectivityMonitor> { every { isConnected } returns connected },
        player = { player },
        appScope = backgroundScope,
    )
}
