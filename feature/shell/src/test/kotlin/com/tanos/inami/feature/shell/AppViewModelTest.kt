package com.tanos.inami.feature.shell

import com.tanos.inami.data.PlaylistOfflineController
import android.util.Log

import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.CrossSyncRepository
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.NoFeatureHealth
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.UserMessages
import com.tanos.inami.data.YouTubeMusicRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.ScanSource
import dagger.Lazy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `two idle hours keep streaming checks without rescanning the library`() = runTest {
        val fixture = fixture()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { fixture.viewModel.settings.collect {} }

        try {
        fixture.viewModel.onFirstFrameRendered()
        runCurrent()
        advanceTimeBy(TWO_HOURS_MS + 1)
        runCurrent()

        coVerify(exactly = 2) {
            fixture.youtubeMusicRepository.onStreamingEngineState(enabled = true)
        }
        coVerify(exactly = 0) { fixture.libraryRepository.rescan(null) }
        verify(exactly = 1) { fixture.libraryRepository.startWatchingForChanges() }
        coVerify(exactly = 1) { fixture.libraryRepository.refreshOnLaunch() }
        } finally { fixture.viewModel.viewModelScope.cancel() }
    }

    @Test
    fun `optional startup work runs independently with one settings snapshot and a timeout`() = runTest {
        val fixture = fixture()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { fixture.viewModel.settings.collect {} }
        val cacheWarmupCancelled = AtomicBoolean(false)
        runCurrent() // Match the UI: the settings screen is ready before its first frame callback.
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        try {
            coEvery { fixture.libraryRepository.refreshOnLaunch() } coAnswers { awaitCancellation() }
            coEvery { fixture.youtubeMusicRepository.warmPlaylistTracksCache() } coAnswers {
                try {
                    awaitCancellation()
                } finally {
                    cacheWarmupCancelled.set(true)
                }
            }

            fixture.viewModel.onFirstFrameRendered()
            runCurrent()

            coVerify(exactly = 1) { fixture.youtubeMusicRepository.warmPlaylistTracksCache() }
            verify(exactly = 1) { fixture.settingsRepository.observeSettings() }

            advanceTimeBy(OPTIONAL_STARTUP_TIMEOUT_MS + 1)
            runCurrent()

            assertTrue(cacheWarmupCancelled.get())
        } finally {
            fixture.viewModel.viewModelScope.cancel()
            unmockkStatic(Log::class)
        }
    }

    @Test
    fun `permission grant still starts a MediaStore scan`() = runTest {
        val fixture = fixture()

        try {
        fixture.viewModel.onAudioPermissionGranted()
        runCurrent()

        coVerify(exactly = 1) { fixture.libraryRepository.onAudioPermissionState(granted = true) }
        coVerify(exactly = 1) { fixture.libraryRepository.rescan(ScanSource.MEDIA_STORE) }
        } finally { fixture.viewModel.viewModelScope.cancel() }
    }

    private fun fixture(): Fixture {
        val settingsRepository = mockk<SettingsRepository> {
            every { observeSettings() } returns MutableStateFlow(AppSettings(streamingEnabled = true))
        }
        val libraryRepository = mockk<LibraryRepository>(relaxed = true) {
            coEvery { refreshOnLaunch() } returns InamiResult.Success(Unit)
            coEvery { rescan(any()) } returns InamiResult.Success(Unit)
        }
        val crossSyncRepository = mockk<CrossSyncRepository>(relaxed = true)
        val youtubeMusicRepository = mockk<YouTubeMusicRepository>(relaxed = true)
        return Fixture(
            settingsRepository = settingsRepository,
            libraryRepository = libraryRepository,
            youtubeMusicRepository = youtubeMusicRepository,
            viewModel = AppViewModel(
                settingsRepository = settingsRepository,
                libraryRepository = Lazy { libraryRepository },
                crossSyncRepository = Lazy { crossSyncRepository },
                youtubeMusicRepository = Lazy { youtubeMusicRepository },
                offlineController = Lazy { mockk<PlaylistOfflineController>(relaxed = true) },
                userMessages = UserMessages(),
                featureHealth = NoFeatureHealth,
                defaultDispatcher = Dispatchers.Main,
            ),
        )
    }

    private data class Fixture(
        val settingsRepository: SettingsRepository,
        val viewModel: AppViewModel,
        val libraryRepository: LibraryRepository,
        val youtubeMusicRepository: YouTubeMusicRepository,
    )

    private companion object {
        const val OPTIONAL_STARTUP_TIMEOUT_MS = 15_000L
        const val TWO_HOURS_MS = 2 * 60 * 60 * 1_000L
    }
}
