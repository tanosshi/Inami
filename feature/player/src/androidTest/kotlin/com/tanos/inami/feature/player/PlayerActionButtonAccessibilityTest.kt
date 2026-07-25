package com.tanos.inami.feature.player

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.PlayerCustomAction
import org.junit.Rule
import org.junit.Test

class PlayerActionButtonAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun activePlayerActionExposesSelectedButtonState() {
        composeRule.setContent {
            MaterialTheme {
                PlayerActionButton(
                    action = PlayerCustomAction.LIKE,
                    state = PlayerUiState(isLiked = true),
                    lyricsShown = false,
                    enabled = true,
                    onClick = {},
                )
            }
        }

        composeRule
            .onNodeWithContentDescription("Unlike")
            .assertIsSelected()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
    }
}
