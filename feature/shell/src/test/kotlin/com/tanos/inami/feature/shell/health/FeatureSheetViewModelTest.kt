package com.tanos.inami.feature.shell.health

import androidx.lifecycle.SavedStateHandle
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.FeatureDestination
import com.tanos.inami.data.FeatureHealth
import com.tanos.inami.data.FeaturePrompt
import com.tanos.inami.data.PromptMoment
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.health.FeatureSwitches
import com.tanos.inami.data.health.SourceChoice
import com.tanos.inami.data.health.SourceSetup
import com.tanos.inami.model.AccountService
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FolderState
import com.tanos.inami.model.Need
import com.tanos.inami.model.SourceKind
import com.tanos.inami.model.StreamLikeDownloadSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.Optional
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FeatureSheetViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val prompts = MutableSharedFlow<FeaturePrompt>()
    private val missing = MutableStateFlow<List<Need>>(emptyList())
    private val online = MutableStateFlow(true)
    private val settings = mockk<SettingsRepository>(relaxed = true) {
        every { observeSettings() } returns MutableStateFlow(AppSettings(streamingEnabled = true))
    }
    private val folder = mockk<DownloadFolderAccess>(relaxed = true)
    private val health = mockk<FeatureHealth>(relaxed = true) {
        every { prompts } returns this@FeatureSheetViewModelTest.prompts
        every { missing(any()) } returns this@FeatureSheetViewModelTest.missing
    }
    private val lrclib = choice("lrclib", recommended = true)
    private val netease = choice("netease", recommended = false)
    private val sources = mockk<SourceSetup>(relaxed = true) {
        every { online } returns this@FeatureSheetViewModelTest.online
        coEvery { choices(any()) } returns Result.success(listOf(lrclib, netease))
    }
    private var applied = 0

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) =
        FeatureSheetViewModel(health, sources, FeatureSwitches(settings, Optional.empty()), folder, settings, saved)

    private fun choice(id: String, recommended: Boolean) = SourceChoice(
        id = id, name = id, description = "", hosts = emptyList(), recommended = recommended, contactsYouTube = false,
        installed = null, available = null,
    )

    private suspend fun ask(id: FeatureId, vararg needs: Need, moment: PromptMoment = PromptMoment.SWITCH) {
        missing.value = needs.toList()
        prompts.emit(FeaturePrompt(id, needs.toList(), moment) { applied++ })
    }

    @Test
    fun `recommended sources are ticked and the switch turns on after they are added`() = runTest(dispatcher) {
        val viewModel = viewModel()
        ask(FeatureId.ONLINE_LYRICS, Need.Source(SourceKind.LYRICS))
        assertEquals(setOf("lrclib"), viewModel.state.value?.picked)
        coEvery { sources.enable(any(), any()) } answers { missing.value = emptyList(); Result.success(Unit) }
        viewModel.confirmSources()
        coVerify { sources.enable(SourceKind.LYRICS, listOf(lrclib)) }
        assertNull(viewModel.state.value)
        assertEquals(1, applied)
    }

    @Test
    fun `a failed source keeps the sheet and the switch off`() = runTest(dispatcher) {
        val viewModel = viewModel()
        ask(FeatureId.ONLINE_LYRICS, Need.Source(SourceKind.LYRICS))
        coEvery { sources.enable(any(), any()) } returns Result.failure(UserFacingException("No connection"))
        viewModel.confirmSources()
        assertEquals("No connection", viewModel.state.value?.error)
        assertEquals(false, viewModel.state.value?.busy)
        assertEquals(0, applied)
    }

    @Test
    fun `a download that lacks Soulseek can come from YouTube instead`() = runTest(dispatcher) {
        val viewModel = viewModel()
        ask(FeatureId.LIKE_DOWNLOADS, Need.SignIn(AccountService.SOULSEEK), moment = PromptMoment.USE)
        assertEquals(true, viewModel.state.value?.canUseYouTube)
        coEvery { settings.setStreamLikeDownloadSource(any()) } answers { missing.value = emptyList() }
        viewModel.useYouTubeForDownloads()
        coVerify { settings.setStreamLikeDownloadSource(StreamLikeDownloadSource.YOUTUBE_MUSIC) }
        assertEquals(1, applied)

        ask(FeatureId.SOULSEEK, Need.SignIn(AccountService.SOULSEEK))
        assertEquals(false, viewModel.state.value?.canUseYouTube)
        viewModel.leaveFor()
        verify { health.open(FeatureDestination.SOULSEEK) }
    }

    @Test
    fun `closing the sheet changes nothing`() = runTest(dispatcher) {
        val viewModel = viewModel()
        ask(FeatureId.COMMENTS, Need.Source(SourceKind.COMMENTS))
        viewModel.dismiss()
        assertNull(viewModel.state.value)
        assertEquals(0, applied)
        verify(exactly = 0) { health.notNow(any()) }
    }

    @Test
    fun `two missing steps are asked one after the other`() = runTest(dispatcher) {
        val viewModel = viewModel()
        val folderNeed = Need.DownloadFolder(FolderState.NOT_CHOSEN)
        ask(FeatureId.YOUTUBE_LIKE_DOWNLOADS, Need.SignIn(AccountService.YOUTUBE_MUSIC), folderNeed)
        viewModel.leaveFor()
        assertNull(viewModel.state.value)
        missing.value = listOf(folderNeed)
        assertEquals(folderNeed, viewModel.state.value?.need)
        assertEquals(0, applied)
        coEvery { folder.choose(any()) } answers { missing.value = emptyList() }
        coEvery { folder.check() } returns null
        viewModel.onFolderPicked("content://tree/music")
        assertEquals(1, applied)
    }

    @Test
    fun `a folder picked after Android ended Inami still switches the feature on`() = runTest(dispatcher) {
        val viewModel = viewModel(SavedStateHandle(mapOf("pendingFeature" to FeatureId.RESOLVED_DOWNLOADS.name)))
        coEvery { folder.check() } returns null
        viewModel.onFolderPicked("content://tree/music")
        coVerify { settings.setResolveImportDownloadsEnabled(true) }
    }

    @Test
    fun `offline picks are added later and the feature is on at once`() = runTest(dispatcher) {
        online.value = false
        val viewModel = viewModel()
        ask(FeatureId.ONLINE_LYRICS, Need.Source(SourceKind.LYRICS))
        viewModel.confirmSources()
        verify { sources.enableWhenOnline(SourceKind.LYRICS, listOf(lrclib)) }
        assertEquals(1, applied)
    }
}
