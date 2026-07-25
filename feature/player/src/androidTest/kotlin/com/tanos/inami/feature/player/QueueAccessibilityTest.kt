package com.tanos.inami.feature.player

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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

class QueueAccessibilityTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun queueScreenCurrentTrackExposesSelectedState() {
        setContent {
            QueueRow(
                song = song,
                isCurrent = true,
                isPlaying = true,
                onClick = {},
            )
        }

        assertCurrentTrack()
    }

    @Test
    fun queueSheetCurrentTrackExposesSelectedState() {
        setContent {
            QueueSheetRow(
                song = song,
                isCurrent = true,
                isPlaying = true,
                onClick = {},
                onRemove = {},
                dragHandle = {},
            )
        }

        assertCurrentTrack()
    }

    private fun setContent(content: @Composable () -> Unit) {
        composeRule.setContent {
            MaterialTheme(content = content)
        }
    }

    private fun assertCurrentTrack() {
        composeRule
            .onNode(isSelected())
            .assertIsSelected()
            .assertHasClickAction()
            .assert(hasStateDescription("Currently playing"))
            .assert(hasText("Track"))
    }

    private companion object {
        val song = Song(
            id = 1L,
            title = "Track",
            artist = "Artist",
            album = "Album",
            durationMs = 60_000L,
            sourceUri = "content://track/1",
        )
    }
}
