package com.tanos.inami.feature.shell.settings

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.LastFmImportEstimate
import com.tanos.inami.data.LastFmImportNetworkPolicy
import com.tanos.inami.feature.shell.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LastFmHistorySettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun prepareUsesConnectedUsernameAndDetectsMeteredCellularConnection() = runTest {
        val repository = repository()
        val context = meteredCellularContext()
        coEvery { repository.prepareFullImport(USERNAME) } returns LastFmImportEstimate(
            username = USERNAME,
            reportedScrobbles = 50_000,
            estimatedRequests = 250,
            estimatedStoredBytes = 8_000_000,
        )
        val viewModel = LastFmHistorySettingsViewModel(repository, context)

        viewModel.prepare(USERNAME)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.confirmationVisible)
        assertTrue(viewModel.uiState.value.metered)
        assertEquals("Mobile data (metered)", viewModel.uiState.value.connectionLabel)
        assertEquals(250, viewModel.uiState.value.estimate?.estimatedRequests)
        assertFalse(viewModel.uiState.value.preparing)
        coVerify(exactly = 1) { repository.prepareFullImport(USERNAME) }
    }

    @Test
    fun waitForWifiSchedulesUnmeteredImport() = runTest {
        val repository = repository()
        val viewModel = LastFmHistorySettingsViewModel(repository, meteredCellularContext())

        viewModel.start(USERNAME, LastFmImportNetworkPolicy.UNMETERED)
        advanceUntilIdle()

        coVerify(exactly = 1) {
            repository.startFullImport(USERNAME, LastFmImportNetworkPolicy.UNMETERED)
        }
    }

    private fun repository(): LastFmHistoryRepository = mockk(relaxed = true) {
        every { importState } returns MutableStateFlow(LastFmHistoryImportState.NotDownloaded)
    }

    private fun meteredCellularContext(): Context {
        val network = mockk<Network>()
        val capabilities = mockk<NetworkCapabilities> {
            every { hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) } returns true
            every { hasTransport(NetworkCapabilities.TRANSPORT_WIFI) } returns false
            every { hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) } returns false
            every { hasTransport(NetworkCapabilities.TRANSPORT_VPN) } returns false
        }
        val connectivity = mockk<ConnectivityManager> {
            every { activeNetwork } returns network
            every { getNetworkCapabilities(network) } returns capabilities
            every { isActiveNetworkMetered } returns true
        }
        return mockk {
            every { getSystemService(ConnectivityManager::class.java) } returns connectivity
        }
    }

    private companion object {
        const val USERNAME = "tanosshi"
    }
}
