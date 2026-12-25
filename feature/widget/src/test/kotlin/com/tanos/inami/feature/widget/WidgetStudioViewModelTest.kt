package com.tanos.inami.feature.widget

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.tanos.inami.feature.widget.data.WidgetStudioRepository
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetFamily
import com.tanos.inami.feature.widget.model.WidgetLayout
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.studio.StudioScreen
import com.tanos.inami.feature.widget.studio.WidgetStudioViewModel
import com.tanos.inami.feature.widget.studio.looksOf
import com.tanos.inami.feature.widget.sync.WidgetSyncEngine
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class WidgetStudioViewModelTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val repository = WidgetStudioRepository(context, appScope)
    private val engine = mockk<WidgetSyncEngine>(relaxed = true) {
        every { snapshot } returns MutableStateFlow(NowPlayingSnapshot())
        every { installedWidgets } returns MutableStateFlow(emptyMap())
    }

    @Before
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @After
    fun tearDown() {
        appScope.cancel()
        Dispatchers.resetMain()
    }

    private fun studio(state: SavedStateHandle = SavedStateHandle()) =
        WidgetStudioViewModel(context, appScope, repository, engine, mockk(relaxed = true), state)

    @Test
    fun `looking at a built-in look in the editor saves no copy`() = runBlocking<Unit> {
        val studio = studio()
        val builtIn = WidgetPresets.defaultFor(WidgetLayout.PIXEL)
        repeat(3) {
            studio.openPreset(builtIn)
            assertEquals(StudioScreen.Editor, studio.screen.value)
            assertTrue(studio.editor.value!!.draft)
            studio.closeEditor()
        }
        delay(SAVE_WAIT_MS)
        assertTrue(repository.snapshot().presets.isEmpty())
        assertNull(studio.pick.value.lookId)
    }

    @Test
    fun `the first change keeps the copy and puts it on the stage`() = runBlocking<Unit> {
        val studio = studio()
        studio.openPreset(WidgetPresets.defaultFor(WidgetLayout.PIXEL))
        studio.edit { it.copy(titleSizeSp = it.titleSizeSp + 1) }
        assertFalse(studio.editor.value!!.draft)
        studio.closeEditor()

        val saved = withTimeout(5_000) { repository.state.first { it.presets.isNotEmpty() } }.presets.single()
        assertFalse(WidgetPresets.isBuiltIn(saved.id))
        assertEquals(saved.id, studio.pick.value.lookId)
        assertEquals(WidgetLayout.PIXEL.family, studio.pick.value.family)
    }

    @Test
    fun `size and look survive the process`() {
        val state = SavedStateHandle()
        val look = WidgetPresets.all.last { it.layout.family == WidgetFamily.SQUARE }
        studio(state).pickLook(look)
        val pick = studio(state).pick.value
        assertEquals(WidgetFamily.SQUARE, pick.family)
        assertEquals(look.id, pick.lookId)
    }

    @Test
    fun `every size has looks and own ones come first`() {
        WidgetFamily.entries.forEach { family ->
            val mine = looksOf(family, emptyList()).first().copy(id = "mine", name = "Mine")
            val looks = looksOf(family, listOf(mine))
            assertEquals("mine", looks.first().id)
            assertTrue(looks.size > 1)
            assertTrue(looks.all { it.layout.family == family })
        }
    }

    private companion object {
        /** Longer than the editor's save delay. */
        const val SAVE_WAIT_MS = 500L
    }
}
