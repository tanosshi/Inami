package com.tanos.inami.feature.lyrics

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test

class TranslateIconButtonAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun activeTranslationExposesSelectedActionAndMinimumTarget() {
        composeRule.setContent {
            MaterialTheme {
                TranslateIconButton(
                    isActive = true,
                    isTranslating = false,
                    onClick = {},
                )
            }
        }

        composeRule
            .onNodeWithContentDescription("Show original lyrics")
            .assertIsSelected()
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun translatingStateIsDescribedAndDisabled() {
        composeRule.setContent {
            MaterialTheme {
                TranslateIconButton(
                    isActive = false,
                    isTranslating = true,
                    onClick = {},
                )
            }
        }

        composeRule
            .onNodeWithContentDescription("Translating lyrics")
            .assertIsNotEnabled()
    }
}
