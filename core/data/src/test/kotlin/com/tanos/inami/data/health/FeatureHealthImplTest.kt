package com.tanos.inami.data.health

import android.app.Application
import com.tanos.inami.data.AccountConnections
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.FeaturePrompt
import com.tanos.inami.data.LastFmAccessRepository
import com.tanos.inami.data.LastFmRepository
import com.tanos.inami.data.OnlineAccounts
import com.tanos.inami.data.ProcessingBypass
import com.tanos.inami.data.PromptMoment
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekStandingSource
import com.tanos.inami.model.AccountService
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus
import com.tanos.inami.model.FolderState
import com.tanos.inami.model.LastFmAccessState
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.Need
import com.tanos.inami.model.ProfileUiState
import com.tanos.inami.model.SoulseekAccess
import com.tanos.inami.model.SoulseekStanding
import com.tanos.inami.model.SourceKind
import dagger.Lazy
import io.mockk.every
import io.mockk.mockk
import java.util.Optional
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FeatureHealthImplTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val settings = MutableStateFlow(AppSettings())
    private val problem = MutableStateFlow<DownloadFolderProblem?>(DownloadFolderProblem.NOT_CHOSEN)
    private val prompts = mutableListOf<FeaturePrompt>()
    private val standing = MutableStateFlow(SoulseekStanding(SoulseekAccess.SIGNED_OUT))
    private val soulseek = object : SoulseekStandingSource {
        override val standing = this@FeatureHealthImplTest.standing
        override fun turnSharingOn() {
            standing.value = standing.value.copy(access = SoulseekAccess.STARTER)
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.health(listening: Boolean = true): FeatureHealthImpl {
        val repository = mockk<SettingsRepository>(relaxed = true) { every { observeSettings() } returns settings }
        val folder = mockk<DownloadFolderAccess>(relaxed = true) { every { problem } returns this@FeatureHealthImplTest.problem }
        val lastFm = mockk<LastFmRepository>(relaxed = true) { every { observeProfile() } returns flowOf(ProfileUiState()) }
        val lastFmAccess = mockk<LastFmAccessRepository> { every { changes } returns flowOf(LastFmAccessState()) }
        val accounts = mockk<OnlineAccounts> { every { connections } returns flowOf(AccountConnections()) }
        val bypass = mockk<ProcessingBypass> { every { active } returns flowOf(false) }
        val health = FeatureHealthImpl(
            context = RuntimeEnvironment.getApplication(),
            settingsRepository = repository,
            downloadFolder = folder,
            lastFm = { lastFm },
            lastFmAccess = { lastFmAccess },
            accounts = { accounts },
            bypass = { bypass },
            soulseek = Optional.of(Lazy { soulseek }),
            switches = FeatureSwitches(repository, Optional.of(Lazy { soulseek })),
            scope = backgroundScope,
        )
        if (listening) backgroundScope.launch(dispatcher) { health.prompts.collect(prompts::add) }
        return health
    }

    @Test
    fun `comments without a source stay off until the person picked one`() = runTest(dispatcher) {
        var applied = 0
        val health = health()
        health.turnOn(FeatureId.COMMENTS) { applied++ }
        assertEquals(0, applied)
        assertEquals(listOf(Need.Source(SourceKind.COMMENTS)), prompts.single().needs)
        assertEquals(PromptMoment.SWITCH, prompts.single().moment)

        settings.value = AppSettings(metadataEnricherOptions = setOf(MetadataEnricherOption.COMMENTS_LAST_FM))
        health.turnOn(FeatureId.COMMENTS) { applied++ }
        assertEquals(1, applied)
        assertEquals(1, prompts.size)
    }

    @Test
    fun `YouTube turns on at once and then offers a folder, but not twice`() = runTest(dispatcher) {
        var applied = 0
        val health = health()
        health.turnOn(FeatureId.YOUTUBE) { applied++ }
        assertEquals(1, applied)
        assertEquals(FeatureId.DOWNLOADS to PromptMoment.FOLLOW_UP, prompts.single().let { it.id to it.moment })

        health.notNow(FeatureId.DOWNLOADS)
        health.turnOn(FeatureId.YOUTUBE) { applied++ }
        assertEquals(2, applied)
        assertEquals(1, prompts.size)
    }

    @Test
    fun `a like asks once and a download tap asks every time`() = runTest(dispatcher) {
        val health = health()
        assertTrue(health.askFor(FeatureId.LIKE_DOWNLOADS, once = true) {})
        health.notNow(FeatureId.LIKE_DOWNLOADS)
        assertFalse(health.askFor(FeatureId.LIKE_DOWNLOADS, once = true) {})
        assertTrue(health.askFor(FeatureId.DOWNLOADS) {})
        health.notNow(FeatureId.DOWNLOADS)
        assertTrue(health.askFor(FeatureId.DOWNLOADS) {})
    }

    @Test
    fun `a folder that breaks later is asked about once more`() = runTest(dispatcher) {
        val health = health()
        health.notNow(FeatureId.LIKE_DOWNLOADS)
        settings.value = AppSettings(downloadTreeUri = "content://tree/music")
        problem.value = DownloadFolderProblem.NO_ACCESS
        assertTrue(health.askFor(FeatureId.LIKE_DOWNLOADS, once = true) {})
        assertEquals(listOf(Need.DownloadFolder(FolderState.NO_ACCESS)), prompts.last().needs)
    }

    @Test
    fun `Soulseek asks for the account, then for sharing, and is ready with nothing shared`() = runTest(dispatcher) {
        val health = health()
        assertEquals(listOf(Need.SignIn(AccountService.SOULSEEK)), health.missing(FeatureId.SOULSEEK).first())
        standing.value = SoulseekStanding(SoulseekAccess.SHARING_OFF)
        assertEquals(listOf(Need.Feature(FeatureId.SOULSEEK_SHARING)), health.missing(FeatureId.SOULSEEK).first())
        soulseek.turnSharingOn()
        assertEquals(emptyList<Need>(), health.missing(FeatureId.SOULSEEK).first())
    }

    @Test
    fun `nobody is asked while no screen listens`() = runTest(dispatcher) {
        assertFalse(health(listening = false).askFor(FeatureId.DOWNLOADS) {})
    }

    @Test
    fun `a status follows the settings`() = runTest(dispatcher) {
        val health = health()
        assertEquals(FeatureStatus.Off, health.status(FeatureId.COMMENTS).first())
        settings.value = AppSettings(playerCommentButtonEnabled = true)
        assertEquals(
            FeatureStatus.Blocked(listOf(Need.Source(SourceKind.COMMENTS))),
            health.status(FeatureId.COMMENTS).first(),
        )
    }
}
