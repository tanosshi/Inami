package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadNetworkGateTest {
    private val settings = MutableStateFlow(AppSettings(downloadOnWifiOnly = true))
    private val unmetered = MutableStateFlow(false)

    private fun TestScope.gate() = DownloadNetworkGate(
        settingsRepository = mockk { every { observeSettings() } returns settings },
        connectivity = mockk { every { isUnmetered } returns unmetered },
        scope = backgroundScope,
    )

    @Test
    fun `a waiting download goes on with Wi-Fi`() = runTest(UnconfinedTestDispatcher()) {
        val gate = gate()
        assertTrue(gate.mustWaitNow())
        val waiting = launch { gate.awaitAllowed() }
        assertFalse(waiting.isCompleted)
        unmetered.value = true
        assertTrue(waiting.isCompleted)
    }

    @Test
    fun `mobile data is allowed once, until the next Wi-Fi`() = runTest(UnconfinedTestDispatcher()) {
        val gate = gate()
        gate.useMobileData()
        assertFalse(gate.mustWaitNow())
        unmetered.value = true
        unmetered.value = false
        assertTrue(gate.mustWaitNow())
        settings.value = AppSettings(downloadOnWifiOnly = false)
        assertFalse(gate.mustWaitNow())
    }
}
