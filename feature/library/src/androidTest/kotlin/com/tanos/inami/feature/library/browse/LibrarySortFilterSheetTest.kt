package com.tanos.inami.feature.library.browse

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.rememberHapticController
import com.tanos.inami.feature.library.model.UiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LibrarySortFilterSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sortActionsFollowDirectionWithoutExpandedEmptySpace() {
        composeRule.setContent {
            CompositionLocalProvider(LocalHapticController provides rememberHapticController()) {
                MaterialTheme {
                    LibrarySortFilterSheet(
                        entityType = LibraryEntityType.ALBUMS,
                        current = LibrarySortFilterState(),
                        onApply = {},
                        onDismiss = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()
        val directionBottom = composeRule
            .onNodeWithText("Descending")
            .getUnclippedBoundsInRoot()
            .bottom
        val actionsTop = composeRule
            .onNodeWithText("Cancel")
            .getUnclippedBoundsInRoot()
            .top

        assertTrue(actionsTop - directionBottom <= 64.dp)
    }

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

        composeRule.onNodeWithText("Show filters").performClick()
        composeRule.onNodeWithText("AND").assertIsSelected()
        composeRule.onNodeWithText("OR").performClick().assertIsSelected()
        composeRule.onNodeWithText("OK").performClick()

        composeRule.runOnIdle {
            assertEquals(LibraryFilterMode.OR, applied?.filterMode)
        }
    }
}
