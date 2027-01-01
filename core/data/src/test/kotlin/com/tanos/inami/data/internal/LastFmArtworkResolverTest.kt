package com.tanos.inami.data.internal

import android.content.Context
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StreamingRepository
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.fetchers.RequestOutcome
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.RemoteTrack
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LastFmArtworkResolverTest {
    @Test
    fun `a cover found after the screen was left is there on return`() = runTest {
        val answer = CompletableDeferred<Unit>()
        val fetcher = mockk<MetadataFetcher> {
            coEvery { withOutcome(any<suspend () -> Any?>()) } coAnswers {
                answer.await()
                RequestOutcome(firstArg<suspend () -> Any?>()(), conclusive = true)
            }
            coEvery { quickTrackCover(any(), any(), any(), any()) } returns COVER
        }
        val catalog = mockk<LastFmCatalogSource> { coEvery { trackInfo(any(), any(), any()) } returns null }
        val settings = mockk<SettingsRepository> { every { observeSettings() } returns flowOf(AppSettings()) }
        val resolver = LastFmArtworkResolver(
            mockk<Context>(relaxed = true), fetcher, catalog, settings, mockk(relaxed = true), { mockk(relaxed = true) }, backgroundScope,
            StandardTestDispatcher(testScheduler),
        )
        val target = CoverTarget("Artist", "Song", null)

        val screen = launch { resolver.resolve(target) }
        runCurrent()
        screen.cancel()
        answer.complete(Unit)
        runCurrent()

        assertEquals(mapOf(target.key to COVER), resolver.cached(listOf(target)))
    }

    @Test
    fun `a song no store sells gets the picture of its upload`() = runTest {
        val fetcher = mockk<MetadataFetcher> {
            coEvery { withOutcome(any<suspend () -> Any?>()) } coAnswers {
                RequestOutcome(firstArg<suspend () -> Any?>()(), conclusive = true)
            }
            coEvery { quickTrackCover(any(), any(), any(), any()) } returns null
            // MusicBrainz is slow or down.
            coEvery { fetchCover(any(), any(), any()) } coAnswers { awaitCancellation() }
        }
        val catalog = mockk<LastFmCatalogSource> { coEvery { trackInfo(any(), any(), any()) } returns null }
        val settings = mockk<SettingsRepository> { every { observeSettings() } returns flowOf(AppSettings()) }
        val streaming = mockk<StreamingRepository> {
            every { isAvailable } returns true
            coEvery { playableTrack(any()) } coAnswers { Result.success(firstArg<RemoteTrack>().copy(thumbnailUrl = COVER)) }
        }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val resolver = LastFmArtworkResolver(
            mockk<Context>(relaxed = true), fetcher, catalog, settings, mockk(relaxed = true), { streaming }, backgroundScope, dispatcher,
        )

        assertEquals(COVER, resolver.resolve(CoverTarget("MONGOPSY", "REVOLUTION.", null)))
        assertTrue(testScheduler.currentTime < 4_000L)
    }

    private companion object {
        const val COVER = "https://img.test/cover.jpg"
    }
}
