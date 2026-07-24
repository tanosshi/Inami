package com.tanos.inami.feature.shell.accessibility

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.feature.library.browse.EmptyState
import com.tanos.inami.feature.library.browse.ErrorState
import com.tanos.inami.feature.library.browse.LoadingState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryStateAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun loadingStateAnnouncesIndeterminateProgress() {
        composeRule.setContent {
            InamiTheme {
                LoadingState(Modifier.fillMaxSize())
            }
        }

        composeRule.onNodeWithContentDescription("Loading library").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo.Indeterminate,
            ),
        )
    }

    @Test
    fun errorStateUsesAssertiveLiveRegion() {
        composeRule.setContent {
            InamiTheme {
                ErrorState("The library could not be loaded.")
            }
        }

        composeRule.onNodeWithText("The library could not be loaded.").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.LiveRegion,
                LiveRegionMode.Assertive,
            ),
        )
    }

    @Test
    fun longEmptyStateIsVisibleAndCapturableAtLargeFontScale() {
        var actionInvoked = false
        composeRule.setContent {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(currentDensity.density, fontScale = 2f),
            ) {
                InamiTheme {
                    EmptyState(
                        message = "No songs match this library view",
                        hint = "Change the filters or scan another music folder to see songs here.",
                        actionLabel = "Choose folder",
                        onAction = { actionInvoked = true },
                    )
                }
            }
        }

        composeRule.onNodeWithText("No songs match this library view").assertIsDisplayed()
        composeRule.onNodeWithText("Choose folder").performClick()
        val screenshot = composeRule.onRoot().captureToImage()

        assertTrue(actionInvoked)
        assertTrue(screenshot.width > 0)
        assertTrue(screenshot.height > 0)
    }
}
