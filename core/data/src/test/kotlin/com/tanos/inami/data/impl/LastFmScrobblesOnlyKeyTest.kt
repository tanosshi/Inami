package com.tanos.inami.data.impl

import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmLibraryImporter
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.data.scan.LibraryIndexer
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.LastFmAccessState
import com.tanos.inami.model.LastFmLibraryImport
import com.tanos.inami.model.LastFmPreferences
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.network.LastFmApi
import com.tanos.inami.network.lastfm.LASTFM_PRO_REQUIRED
import com.tanos.inami.network.lastfm.LastFmApiException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** An API key without Last.fm Pro signs in and scrobbles, and is refused everything else. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LastFmScrobblesOnlyKeyTest {

    @Test
    fun `signing in works although nothing about the account can be read`() = runTest {
        val refused = LastFmApiException(LASTFM_PRO_REQUIRED, "user.getInfo", "Pro Required")
        val api = mockk<LastFmApi> {
            coEvery { getSession("token") } returns mockk {
                every { session } returns mockk {
                    every { name } returns "listener"
                    every { key } returns "session"
                }
            }
            coEvery { getUserInfo(any()) } throws refused
        }
        val repository = LastFmRepositoryImpl(
            api = api,
            sessionStore = mockk<LastFmSessionStore>(relaxed = true) { every { profile } returns MutableStateFlow(null) },
            profileCacheStore = mockk(relaxed = true) { every { read(any()) } returns null },
            settingsRepository = mockk(relaxed = true),
            configProvider = mockk(relaxed = true),
            catalog = mockk(relaxed = true),
            artworkResolver = mockk(relaxed = true),
            snapshots = mockk(relaxed = true),
            context = RuntimeEnvironment.getApplication(),
            applicationScope = backgroundScope,
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )

        val result = repository.completeAuth("token")

        val profile = (result as InamiResult.Success).data.profile
        assertEquals("listener", profile.username)
        assertTrue(profile.isLoggedIn)
        assertEquals("nothing was read", 0L, profile.lastUpdatedEpochMillis)
    }

    @Test
    fun `an empty chart leaves the songs brought in before where they are`() = runTest {
        val indexer = mockk<LibraryIndexer>(relaxed = true)
        val lastFm = mockk<LastFmRepository>(relaxed = true) {
            every { observeProfile() } returns flowOf(ProfileUiState(username = "listener", isLoggedIn = true))
            coEvery { topTracks(any(), any()) } returns emptyList()
        }
        val access = mockk<LastFmAccessRepository> { every { changes } returns flowOf(LastFmAccessState(scrobblesOnly = true)) }
        val settings = AppSettings(lastFm = LastFmPreferences(libraryImport = LastFmLibraryImport(enabled = true)))
        val importer = LastFmLibraryImporter(
            settingsRepository = mockk<SettingsRepository>(relaxed = true) { every { observeSettings() } returns flowOf(settings) },
            lastFmRepository = { lastFm },
            lastFmAccess = { access },
            musicRepository = mockk(relaxed = true),
            streamingRepository = mockk(relaxed = true),
            playlistRepository = { mockk(relaxed = true) },
            downloadRepository = { mockk(relaxed = true) },
            downloadFolder = { mockk(relaxed = true) },
            indexer = indexer,
            metadataRepository = { mockk(relaxed = true) },
            context = RuntimeEnvironment.getApplication(),
            ioDispatcher = StandardTestDispatcher(testScheduler),
        )

        assertEquals("asking again soon gets the same answer", LastFmLibraryImporter.Outcome.DONE, importer.runSync(force = true))

        coVerify(exactly = 0) { indexer.removeStreams(any(), any()) }
        assertTrue(importer.status.value.failure.orEmpty().contains("Last.fm Pro"))
    }
}
