package com.tanos.inami.feature.shell.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tanos.inami.model.PlayerSwipeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PlayerSwipeModeSelectorTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun connectedSelectorChangesSwipeMode() {
        val selected = mutableStateOf(PlayerSwipeMode.ARTWORK)
        composeRule.setContent {
            MaterialTheme {
                PlayerSwipeModeSelector(
                    selected = selected.value,
                    onSelect = { selected.value = it },
                )
            }
        }

        composeRule.onNodeWithText("Album art").assertIsSelected()
        composeRule.onNodeWithText("Whole page").performClick().assertIsSelected()
        composeRule.runOnIdle {
            assertEquals(PlayerSwipeMode.FULL_PAGE, selected.value)
        }
    }
}
