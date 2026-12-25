package com.tanos.inami.data.impl

import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.database.TelemetryDao
import com.tanos.inami.model.AppSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TelemetrySwitchTest {
    private val dao = mockk<TelemetryDao>(relaxed = true) { coEvery { flush(any(), any(), any(), any()) } returns emptyList() }
    private val settings = MutableSharedFlow<AppSettings>(replay = 1)

    @Test
    fun `what was counted before the switch was read is not saved when it is off`() = runTest {
        val telemetry = telemetry()
        telemetry.record("app", "foreground")
        settings.emit(AppSettings(telemetryEnabled = false))
        runCurrent()
        telemetry.record("pageOpen", "Home")
        advanceTimeBy(FLUSHED_BY_MS)

        coVerify(exactly = 0) { dao.flush(any(), any(), any(), any()) }
    }

    @Test
    fun `with the switch on the first counts are saved`() = runTest {
        val telemetry = telemetry()
        telemetry.record("app", "foreground")
        settings.emit(AppSettings())
        advanceTimeBy(FLUSHED_BY_MS)

        coVerify(exactly = 1) { dao.flush(match { it.size == 1 }, any(), any(), any()) }
    }

    private fun TestScope.telemetry() = TelemetryRepositoryImpl(
        context = mockk(relaxed = true),
        dao = dao,
        playStatsDao = mockk(relaxed = true),
        songDao = mockk(relaxed = true),
        settingsRepository = {
            mockk<SettingsRepository> {
                every { observeSettings() } returns settings
                every { observeRawPreferences() } returns emptyFlow()
            }
        },
        scope = backgroundScope,
        ioDispatcher = StandardTestDispatcher(testScheduler),
    )

    private companion object {
        const val FLUSHED_BY_MS = 60_000L
    }
}
