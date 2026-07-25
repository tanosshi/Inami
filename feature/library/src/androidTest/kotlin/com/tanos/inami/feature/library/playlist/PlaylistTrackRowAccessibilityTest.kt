package com.tanos.inami.feature.library.playlist

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.tanos.inami.model.Song
import org.junit.Rule
import org.junit.Test

class PlaylistTrackRowAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectedCurrentTrackExposesStateWithoutColor() {
        composeRule.setContent {
            MaterialTheme {
                PlaylistTrackRow(
                    index = 0,
                    song = Song(
                        id = 1L,
                        title = "Track",
                        artist = "Artist",
                        album = "Album",
                        durationMs = 60_000L,
                        sourceUri = "content://track/1",
                    ),
                    showCover = false,
                    dragging = false,
                    isCurrent = true,
                    selected = true,
                    onClick = {},
                    onOptions = {},
                    reorderModifier = Modifier,
                )
            }
        }

        composeRule
            .onNode(isSelected())
            .assertIsSelected()
            .assertHasClickAction()
            .assert(hasStateDescription("Currently playing"))
            .assert(hasText("Track"))
    }
}
