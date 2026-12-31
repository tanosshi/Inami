package com.tanos.inami.data.internal

import android.content.Context
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.data.metadata.fetchers.RequestOutcome
import com.tanos.inami.model.AppSettings
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
            mockk<Context>(relaxed = true), fetcher, catalog, settings, mockk(relaxed = true), backgroundScope,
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

    private companion object {
        const val COVER = "https://img.test/cover.jpg"
    }
}
