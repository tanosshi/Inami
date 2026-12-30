package com.tanos.inami.feature.library.browse

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.rememberHapticController
import com.tanos.inami.feature.library.model.UiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LibrarySortFilterSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun libraryStateCrossfadesToFilteredEmptyState() {
        composeRule.mainClock.autoAdvance = false
        val state = mutableStateOf<UiState<List<String>>>(UiState.Content(listOf("Track")))
        composeRule.setContent {
            MaterialTheme {
                LibraryStateHost(
                    state = state.value,
                    emptyMessage = "No matching tracks",
                ) { items ->
                    Text(items.single())
                }
            }
        }

        composeRule.onNodeWithText("Track").assertExists()
        composeRule.runOnIdle { state.value = UiState.Empty }
        composeRule.mainClock.advanceTimeBy(45)
        composeRule.onNodeWithText("Track").assertExists()
        composeRule.onNodeWithText("No matching tracks").assertExists()

        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithText("Track").assertDoesNotExist()
    }

    @Test
    fun filterModeSelectorAppliesOrMode() {
        var applied: LibrarySortFilterState? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalHapticController provides rememberHapticController()) {
                MaterialTheme {
                    LibrarySortFilterSheet(
                        entityType = LibraryEntityType.TRACKS,
                        current = LibrarySortFilterState(),
                        onApply = { applied = it },
                        onDismiss = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Filter").performClick()
        composeRule.onNodeWithText("All of them").assertIsSelected()
        composeRule.onNodeWithText("Any of them").performClick().assertIsSelected()

        composeRule.runOnIdle {
            assertEquals(LibraryFilterMode.OR, applied?.filterMode)
        }
    }
}
