package com.tanos.inami.feature.player

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import com.tanos.inami.model.ProgressBarStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PlaybackProgressBarAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun progressIsAnnouncedAndCanBeChangedSemantically() {
        var changed = 0f
        var finished = 0f
        composeRule.setContent {
            MaterialTheme {
                PlaybackProgressBar(
                    progress = 0.25f,
                    onProgressChange = { changed = it },
                    onProgressChangeFinished = { finished = it },
                    style = ProgressBarStyle.ROUNDED,
                    activeColor = Color.White,
                    inactiveColor = Color.Gray,
                )
            }
        }

        composeRule
            .onNodeWithContentDescription("Playback position")
            .assertHeightIsAtLeast(48.dp)
            .assertRangeInfoEquals(ProgressBarRangeInfo(0.25f, 0f..1f))
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress ->
                setProgress(0.75f)
            }

        composeRule.runOnIdle {
            assertEquals(0.75f, changed, 0.0001f)
            assertEquals(0.75f, finished, 0.0001f)
        }
    }
}
