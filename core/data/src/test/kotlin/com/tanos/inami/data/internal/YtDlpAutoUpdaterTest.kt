package com.tanos.inami.data.internal

import android.util.Log
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.network.YtDlpEngine
import com.tanos.inami.network.YtDlpResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class YtDlpAutoUpdaterTest {

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.i(any(), any()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `extraction failures check for a newer yt-dlp once per interval`() = runTest {
        val engine = engine()
        val settings = settings(MutableStateFlow(AppSettings()))
        val updater = YtDlpAutoUpdater(engine, settings, backgroundScope)

        updater.onExtractionFailed()
        runCurrent()
        updater.onExtractionFailed()
        runCurrent()

        coVerify(exactly = 1) { engine.selfUpdate(any()) }
        coVerify { settings.setYtDlpEngineInfo("2026.08.19", any()) }
    }

    @Test
    fun `offline failures do not use up the check`() = runTest {
        val engine = engine()
        val state = MutableStateFlow(AppSettings(networking = NetworkingSettings(offlineMode = true)))
        val updater = YtDlpAutoUpdater(engine, settings(state), backgroundScope)

        updater.onExtractionFailed()
        runCurrent()
        coVerify(exactly = 0) { engine.selfUpdate(any()) }

        state.value = AppSettings()
        updater.onExtractionFailed()
        runCurrent()
        coVerify(exactly = 1) { engine.selfUpdate(any()) }
    }

    private fun engine(): YtDlpEngine = mockk(relaxed = true) {
        coEvery { selfUpdate(any()) } returns YtDlpResult.Ok("DONE")
        coEvery { version() } returns "2026.08.19"
    }

    private fun settings(state: MutableStateFlow<AppSettings>): SettingsRepository = mockk(relaxed = true) {
        every { observeSettings() } returns state
    }
}
