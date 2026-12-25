package com.tanos.inami.feature.library.lastfm

import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.InstalledSources
import com.tanos.inami.model.LastFmAccessState
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.ProfileUiState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmInfoViewModelTest {
    private val withSource = AppSettings(installedSources = InstalledSources(options = setOf(MetadataEnricherOption.TAGS_LAST_FM)))

    @Test
    fun `Last_fm hears nothing without an account or its source`() = runTest {
        assertFalse(allowed(AppSettings(), signedIn = false))
    }

    @Test
    fun `an account or the source is enough`() = runTest {
        assertTrue(allowed(AppSettings(), signedIn = true))
        assertTrue(allowed(withSource, signedIn = false))
    }

    @Test
    fun `the Last_fm switch stops both`() = runTest {
        val off = withSource.copy(networking = withSource.networking.copy(lastFmTrackingEnabled = false))
        assertFalse(allowed(off, signedIn = true))
    }

    @Test
    fun `a key that only scrobbles has nothing to show`() = runTest {
        assertFalse(allowed(withSource, signedIn = true, access = LastFmAccessState(scrobblesOnly = true)))
    }

    private suspend fun allowed(settings: AppSettings, signedIn: Boolean, access: LastFmAccessState = LastFmAccessState()): Boolean = LastFmInfoViewModel(
        lastFmRepository = mockk<LastFmRepository> { every { observeProfile() } returns flowOf(ProfileUiState(isLoggedIn = signedIn)) },
        settingsRepository = mockk<SettingsRepository> { every { observeSettings() } returns flowOf(settings) },
        accessRepository = mockk<LastFmAccessRepository> { every { changes } returns flowOf(access) },
    ).allowed.first()
}
