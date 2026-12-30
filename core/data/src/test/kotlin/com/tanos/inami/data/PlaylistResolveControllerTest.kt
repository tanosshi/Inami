package com.tanos.inami.data

import com.tanos.inami.common.InamiResult
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlaylistImportItem
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import io.mockk.every
import io.mockk.mockk
import java.util.Optional
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PlaylistResolveControllerTest {
    private val missing = listOf("One", "Two", "Three").map { PlaylistImportItem(sourceEntry = "Artist - $it") }

    /** With no engine turned on every song fails at once, which is all these tests need. */
    private val noEngine = AppSettings()
    private val streaming = mockk<StreamingRepository>()

    private fun TestScope.controller(settings: SettingsRepository) = PlaylistResolveController(
        settings = settings,
        playlists = mockk(relaxed = true),
        youtubeMusic = { mockk(relaxed = true) },
        soulseekSlot = Optional.empty(),
        streaming = { streaming },
        downloads = mockk(relaxed = true),
        library = mockk(relaxed = true),
        metadata = { mockk(relaxed = true) },
        networkGate = mockk(relaxed = true),
        context = mockk(relaxed = true),
        appScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
    )

    @Test
    fun `stopping finishes the current song and keeps the rest for later`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val controller = controller(
            mockk(relaxed = true) {
                every { observeSettings() } returns flow {
                    gate.await()
                    emit(noEngine)
                }
            },
        )
        controller.start(7, missing)
        controller.stop()
        assertTrue((controller.status.value as ResolveStatus.Running).stopping)

        gate.complete(Unit)
        val states = controller.items.value.map { it.state }
        assertTrue(states.first() is ResolveItemState.Failed)
        assertEquals(listOf(ResolveItemState.Stopped, ResolveItemState.Stopped), states.drop(1))
        assertFalse(controller.status.value is ResolveStatus.Running)

        controller.retryUnresolved()
        assertTrue(controller.items.value.all { it.state is ResolveItemState.Failed })
    }

    @Test
    fun `other words search again and a failed search says so`() = runTest {
        val hit = RemoteTrack(
            sourceId = "1", sourceUrl = "https://example.com/1", title = "One", artist = "Artist",
            durationMs = 1_000, thumbnailUrl = null, backend = StreamSource.NEWPIPE,
        )
        every { streaming.search(any()) } returns emptyFlow()
        every { streaming.search("one live") } returns flowOf(InamiResult.Loading, InamiResult.Success(listOf(hit)))
        val controller = controller(mockk(relaxed = true) { every { observeSettings() } returns flowOf(noEngine) })
        controller.start(7, missing)

        controller.openRetryPicker(0)
        assertTrue(controller.retryPicker.value!!.searchFailed)

        controller.searchRetryPicker("  ")
        assertEquals("Artist One", controller.retryPicker.value!!.query)

        controller.searchRetryPicker(" one live ")
        assertEquals(listOf(hit), controller.retryPicker.value!!.candidates)
        assertFalse(controller.retryPicker.value!!.searchFailed)
    }
}
