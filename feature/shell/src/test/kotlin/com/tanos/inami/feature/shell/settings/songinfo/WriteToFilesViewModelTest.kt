package com.tanos.inami.feature.shell.settings.songinfo

import com.tanos.inami.data.FileInfoField
import com.tanos.inami.data.FileWriteRequest
import com.tanos.inami.data.LocalFolderSnapshot
import com.tanos.inami.data.MetadataFileApplyState
import com.tanos.inami.data.MetadataService
import com.tanos.inami.data.impl.LocalFolderIndex
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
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

@OptIn(ExperimentalCoroutinesApi::class)
class WriteToFilesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val snapshot = LocalFolderSnapshot.build(
        mapOf(1L to "phone/Music/Air/", 2L to "phone/Music/Air/Live/", 3L to "phone/Music/Blur/", 4L to "phone/Music/Cher/"),
    )
    private val metadata = mockk<MetadataService>(relaxed = true) {
        every { observeFileSongIds() } returns flowOf(listOf(1L, 2L, 3L))
        every { metadataFileApplyState } returns MutableStateFlow(MetadataFileApplyState())
    }
    private val folders = mockk<LocalFolderIndex> { every { snapshots } returns flowOf(snapshot) }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `folders show the songs inside them that have info`() {
        val choices = snapshot.choices(setOf(1L, 2L, 3L))
        assertEquals("a folder without any stays out", listOf("Air" to 2, "Blur" to 1), choices.map { it.name to it.songs })
    }

    @Test
    fun `the button counts the chosen folders and starts only them`() = runTest(dispatcher) {
        val viewModel = WriteToFilesViewModel(metadata, folders, dispatcher)
        viewModel.state.launchIn(backgroundScope)
        assertEquals(3, viewModel.state.value.target)

        viewModel.setOnlyFolders(true)
        assertFalse("no folder chosen", viewModel.state.value.canStart)
        viewModel.start()
        val air = viewModel.state.value.folders.first { it.name == "Air" }
        viewModel.toggleFolder(air.id)
        assertEquals(2, viewModel.state.value.target)
        viewModel.toggleField(FileInfoField.YEAR)
        viewModel.setKeepOldInfo(false)
        viewModel.start()
        verify(exactly = 1) { metadata.applyToFiles(any()) }
        verify { metadata.applyToFiles(FileWriteRequest(FileInfoField.entries.toSet() - FileInfoField.YEAR, setOf(air.id), keepOldInfo = false)) }

        viewModel.setOnlyFolders(false)
        assertTrue(viewModel.state.value.canStart)
        FileInfoField.entries.filter { it != FileInfoField.YEAR }.forEach(viewModel::toggleField)
        assertFalse("nothing ticked", viewModel.state.value.canStart)
    }
}
