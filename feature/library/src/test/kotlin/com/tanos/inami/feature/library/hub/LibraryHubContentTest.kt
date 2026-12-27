package com.tanos.inami.feature.library.hub

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.tanos.inami.feature.library.model.UiState
import com.tanos.inami.model.Song
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class LibraryHubContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<LibraryShelf>()
    private var folders = 0
    private var retries = 0

    private fun show(state: LibraryHubState, recent: UiState<List<Song>>) = compose.setContent {
        MaterialTheme {
            LibraryHubContent(
                collection = LibraryShelf.entries.take(7),
                activity = LibraryShelf.entries.drop(7),
                state = state,
                recent = recent,
                onOpen = opened::add,
                onPlaySongs = { _, _ -> },
                onOpenHistory = {},
                onChooseFolders = { folders++ },
                onRetry = { retries++ },
                contentPadding = PaddingValues(),
            )
        }
    }

    private fun scrollTo(text: String) {
        compose.onNodeWithTag("library_hub").performScrollToNode(hasAnyDescendant(hasText(text)))
    }

    @Test
    fun `every row opens its own page`() {
        show(LibraryHubState(counts = mapOf(LibraryShelf.ALBUMS to 1234)), UiState.Empty)
        LibraryShelf.entries.forEach { shelf ->
            val tag = "shelf_" + shelf.name.lowercase()
            compose.onNodeWithTag("library_hub").performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).performClick()
        }
        assertEquals(LibraryShelf.entries.toList(), opened)
    }

    @Test
    fun `an empty library offers its folders`() {
        show(LibraryHubState(libraryIsEmpty = true), UiState.Empty)
        scrollTo("Choose folders")
        compose.onNodeWithText("Choose folders").assertIsDisplayed().performClick()
        assertEquals(1, folders)
    }

    @Test
    fun `a failed history can be tried again`() {
        show(LibraryHubState(), UiState.Error(""))
        scrollTo("Try again")
        compose.onNodeWithText("Try again").performClick()
        assertEquals(1, retries)
    }
}
