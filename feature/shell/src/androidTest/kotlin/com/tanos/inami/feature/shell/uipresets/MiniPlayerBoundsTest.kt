package com.tanos.inami.feature.shell.uipresets

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tanos.inami.designsystem.InamiTheme
import com.tanos.inami.designsystem.component.MiniPlayerBar
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.Song
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MiniPlayerBoundsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun allMiniPlayerOuterBoundsStayFixedAcrossPlaybackMetadataChanges() {
        lateinit var updateState: (PlaybackState) -> Unit
        composeRule.setContent {
            var state by remember { mutableStateOf(initialState()) }
            updateState = { state = it }
            InamiTheme {
                Column {
                    MiniPlayerBar(
                        state = state,
                        onPlayPause = {},
                        onSkipNext = {},
                        onClick = {},
                        modifier = Modifier.testTag(DEFAULT_TAG),
                    )
                    SpotifyMiniPlayer(
                        state = state,
                        onPlayPause = {},
                        onClick = {},
                        modifier = Modifier.testTag(SPOTIFY_TAG),
                    )
                    YtmMiniPlayer(
                        state = state,
                        onPlayPause = {},
                        onClick = {},
                        modifier = Modifier.testTag(YTM_TAG),
                    )
                    SamsungMiniPlayer(
                        state = state,
                        onPlayPause = {},
                        onSkipNext = {},
                        onSkipPrevious = {},
                        onClick = {},
                        modifier = Modifier.testTag(SAMSUNG_TAG),
                    )
                }
            }
        }
        val before = boundsForAllPlayers()

        composeRule.runOnIdle { updateState(changedState()) }
        composeRule.waitForIdle()

        assertEquals(before, boundsForAllPlayers())
    }

    @Test
    fun completedSongSwipeDoesNotMoveDefaultMiniPlayerOuterBounds() {
        val swipeCompleted = AtomicBoolean(false)
        composeRule.setContent {
            var state by remember { mutableStateOf(initialState()) }
            InamiTheme {
                MiniPlayerBar(
                    state = state,
                    onPlayPause = {},
                    onSkipNext = {
                        state = changedState()
                        swipeCompleted.set(true)
                    },
                    onClick = {},
                    modifier = Modifier.testTag(DEFAULT_TAG),
                )
            }
        }
        val before = composeRule.onNodeWithTag(DEFAULT_TAG).fetchSemanticsNode().boundsInRoot

        composeRule.onNodeWithTag(DEFAULT_TAG).performTouchInput {
            swipeLeft(durationMillis = 600)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { swipeCompleted.get() }
        composeRule.waitForIdle()

        val after = composeRule.onNodeWithTag(DEFAULT_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals(before, after)
    }

    private fun boundsForAllPlayers() = PLAYER_TAGS.associateWith { tag ->
        composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    }

    private fun initialState(): PlaybackState {
        val songs = listOf(firstSong(), secondSong())
        return PlaybackState(
            currentSong = songs.first(),
            queue = songs,
            currentIndex = 0,
            durationMs = 0L,
        )
    }

    private fun changedState(): PlaybackState {
        val songs = listOf(firstSong(), secondSong())
        return PlaybackState(
            currentSong = songs.last(),
            queue = songs,
            currentIndex = 1,
            isPlaying = true,
            positionMs = 61_000L,
            durationMs = 241_000L,
        )
    }

    private fun firstSong() = Song(
        id = 1L,
        title = "Short title",
        artist = "Artist",
        album = "Album",
        durationMs = 0L,
        sourceUri = "content://songs/1",
    )

    private fun secondSong() = Song(
        id = 2L,
        title = "A much longer title that must remain on one constrained line",
        artist = "A much longer artist name that must not change the row height",
        album = "Album",
        durationMs = 241_000L,
        artworkUri = "content://artwork/2",
        sourceUri = "content://songs/2",
    )

    private companion object {
        const val DEFAULT_TAG = "default-mini-player"
        const val SPOTIFY_TAG = "spotify-mini-player"
        const val YTM_TAG = "ytm-mini-player"
        const val SAMSUNG_TAG = "samsung-mini-player"
        val PLAYER_TAGS = listOf(DEFAULT_TAG, SPOTIFY_TAG, YTM_TAG, SAMSUNG_TAG)
    }
}
