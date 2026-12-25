package com.tanos.inami.feature.shell.news

import com.tanos.inami.data.AppUpdateCheck
import com.tanos.inami.data.PhoneMemory
import com.tanos.inami.data.PhoneQuestion
import com.tanos.inami.data.StoreUpdates
import com.tanos.inami.data.news.AppNews
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.settingsSearchEntries
import com.tanos.inami.model.ReleaseHighlight
import com.tanos.inami.model.ReleaseNotes
import com.tanos.inami.remote.android.RemoteHostController
import com.tanos.inami.remote.auth.RemotePairingPrompt
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Optional

@OptIn(ExperimentalCoroutinesApi::class)
class NewsSheetViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val notes = listOf(ReleaseNotes("1.1", highlights = listOf(ReleaseHighlight("Something new"))))
    private val update = AppUpdateCheck.Available("1.2", "https://example.org")
    private val news = mockk<AppNews>(relaxed = true) {
        coEvery { unreadNotes() } returns emptyList()
        coEvery { updateToOffer() } returns null
    }
    private val pairing = MutableStateFlow<RemotePairingPrompt?>(null)
    private val host = mockk<RemoteHostController> { every { pendingPairing } returns pairing }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val connected = MutableStateFlow<HardwareQuestion?>(null)
    private val hardware = mockk<HardwareMoments> { every { question } returns connected }
    private val memory = mockk<PhoneMemory>(relaxed = true)

    private fun viewModel(store: StoreUpdates? = null) =
        NewsSheetViewModel(news, { host }, hardware, memory, Optional.ofNullable(store))

    @Test
    fun `when both want to open, only what's new does`() = runTest(dispatcher) {
        coEvery { news.unreadNotes() } returns notes
        coEvery { news.updateToOffer() } returns update
        val viewModel = viewModel().apply { setQuiet(true); onOpened() }
        advanceTimeBy(10_000)
        assertEquals(NewsSheet.WhatsNew(notes), viewModel.sheet.value)
        viewModel.close()
        advanceTimeBy(60_000)
        assertNull(viewModel.sheet.value)
        coVerify { news.checkQuietly() }

        coEvery { news.unreadNotes() } returns emptyList()
        viewModel.onOpened()
        advanceTimeBy(10_000)
        assertEquals(NewsSheet.NewVersion(update), viewModel.sheet.value)
        coVerify { news.markOffered(update) }
    }

    @Test
    fun `a sheet waits for a quiet moment and gives up after a while`() = runTest(dispatcher) {
        coEvery { news.unreadNotes() } returns notes
        val viewModel = viewModel().apply { onOpened() }
        advanceTimeBy(30_000)
        assertNull(viewModel.sheet.value)
        viewModel.setQuiet(true)
        runCurrent()
        assertNotNull(viewModel.sheet.value)

        val late = viewModel().apply { onOpened() }
        advanceTimeBy(130_000)
        late.setQuiet(true)
        runCurrent()
        assertNull(late.sheet.value)
        coVerify(exactly = 1) { news.markNotesRead() }
    }

    @Test
    fun `something plugged in later is asked about once, when there was no news`() = runTest(dispatcher) {
        val dac = HardwareQuestion.UsbDac("FiiO KA3")
        val viewModel = viewModel().apply { setQuiet(true); onOpened() }
        advanceTimeBy(3_600_000)
        assertNull(viewModel.sheet.value)
        viewModel.setQuiet(false)
        connected.value = dac
        runCurrent()
        assertNull(viewModel.sheet.value)
        viewModel.setQuiet(true)
        runCurrent()
        assertEquals(NewsSheet.Hardware(dac), viewModel.sheet.value)
        verify(exactly = 1) { memory.markAsked(PhoneQuestion.USB_DAC) }
    }

    @Test
    fun `no question follows a sheet that already opened`() = runTest(dispatcher) {
        coEvery { news.updateToOffer() } returns update
        connected.value = HardwareQuestion.GalaxyBuds("Galaxy Buds3 Pro")
        val viewModel = viewModel().apply { setQuiet(true); onOpened() }
        advanceTimeBy(10_000)
        assertEquals(NewsSheet.NewVersion(update), viewModel.sheet.value)
        viewModel.close()
        advanceTimeBy(600_000)
        assertNull(viewModel.sheet.value)
    }

    @Test
    fun `the app store asks in a quiet moment and nothing else follows`() = runTest(dispatcher) {
        val store = mockk<StoreUpdates>(relaxed = true) { coEvery { hasUpdateToOffer() } returns true }
        connected.value = HardwareQuestion.UsbDac("FiiO KA3")
        val viewModel = viewModel(store).apply { onOpened() }
        advanceTimeBy(30_000)
        assertNull(viewModel.sheet.value)
        viewModel.setQuiet(true)
        runCurrent()
        assertEquals(NewsSheet.StoreUpdate, viewModel.sheet.value)

        val activity = mockk<android.app.Activity>()
        viewModel.askStore(activity)
        advanceTimeBy(600_000)
        assertNull(viewModel.sheet.value)
        verify(exactly = 1) { store.ask(activity) }
    }

    @Test
    fun `a device that wants to pair goes first`() = runTest(dispatcher) {
        coEvery { news.unreadNotes() } returns notes
        pairing.value = mockk()
        val viewModel = viewModel().apply { setQuiet(true); onOpened() }
        advanceTimeBy(10_000)
        assertNull(viewModel.sheet.value)
        coVerify(exactly = 0) { news.markNotesRead() }
    }

    @Test
    fun `the notes in this repository use known icons and places`() {
        File("../../release-notes").listFiles { file -> file.extension == "md" }.orEmpty().forEach { file ->
            ReleaseNotes.parse(file.readText())!!.highlights.forEach { highlight ->
                assertTrue("${file.name}: ${highlight.icon}", highlight.icon in newsIcons)
                highlight.open?.let { open ->
                    val target = open.removePrefix("settings:")
                    assertNotNull("${file.name}: $open", SettingsCategory.fromName(target.substringBefore('/')))
                    target.substringAfter('/', "").takeIf(String::isNotEmpty)?.let { key -> assertTrue(open, settingsSearchEntries.any { it.key == key }) }
                }
            }
        }
    }
}
