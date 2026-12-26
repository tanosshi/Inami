package com.tanos.inami.feature.shell.uipresets

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.lyrics.EmbeddedLyricsPanel
import com.tanos.inami.feature.player.PlayerUiState
import com.tanos.inami.feature.player.PlayerViewModel
import com.tanos.inami.feature.player.QueuePanel
import com.tanos.inami.model.LyricsAlignment

private const val PaneWeight = 0.46f
private const val PausedCoverScale = 0.78f
private val ControlsMaxHeight = 460.dp

/** What the left half shows; the controls on the right stay where they are. */
internal enum class DiscodPane { COVER, LYRICS, QUEUE }

/** The cover's colour comes in from below upright, and from behind the controls on its side. */
internal fun discodGradient(landscape: Boolean, vararg stops: Pair<Float, Color>): Brush =
    if (landscape) Brush.horizontalGradient(*stops) else Brush.verticalGradient(*stops)

@Composable
internal fun DiscodLandscapeLayout(
    pane: DiscodPane,
    coverShrunk: Boolean,
    closeButton: @Composable () -> Unit,
    tools: @Composable RowScope.() -> Unit,
    cover: @Composable (Modifier) -> Unit,
    queue: @Composable (Modifier) -> Unit,
    trackInfo: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    seekBar: @Composable () -> Unit,
    transport: @Composable () -> Unit,
) {
    val motion = InamiMotion.current
    val coverScale = animateFloatAsState(
        targetValue = if (coverShrunk) PausedCoverScale else 1f,
        animationSpec = motion.spatial(),
        label = "discodLandscapeCover",
    )
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(
                WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
            ),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            closeButton()
            Spacer(Modifier.weight(1f))
            tools()
        }
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Crossfade(
                targetState = pane,
                animationSpec = motion.fastEffects(),
                modifier = Modifier.weight(PaneWeight).fillMaxHeight(),
                label = "discodPane",
            ) { shown ->
                when (shown) {
                    DiscodPane.COVER -> BoxWithConstraints(
                        modifier = Modifier.fillMaxSize().padding(start = 28.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        cover(
                            Modifier.size(minOf(maxWidth, maxHeight)).graphicsLayer {
                                scaleX = coverScale.value
                                scaleY = coverScale.value
                            },
                        )
                    }
                    DiscodPane.LYRICS -> EmbeddedLyricsPanel(
                        modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = 4.dp),
                        textColor = Color.White,
                        accentColor = MaterialTheme.colorScheme.primary,
                        containerColor = Color.Transparent,
                        presetAlignment = LyricsAlignment.CENTER,
                    )
                    DiscodPane.QUEUE -> queue(Modifier.fillMaxSize())
                }
            }
            BoxWithConstraints(
                modifier = Modifier.weight(1f - PaneWeight).fillMaxHeight().padding(start = 12.dp, end = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Spread over the window, but kept together on a tall one; what still doesn't fit scrolls.
                Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = minOf(maxHeight, ControlsMaxHeight))) {
                    Spacer(Modifier.weight(0.5f))
                    trackInfo()
                    Spacer(Modifier.height(8.dp))
                    Spacer(Modifier.weight(1f))
                    actions()
                    Spacer(Modifier.weight(0.3f))
                    seekBar()
                    Spacer(Modifier.height(12.dp))
                    Spacer(Modifier.weight(0.4f))
                    transport()
                    Spacer(Modifier.height(8.dp))
                    Spacer(Modifier.weight(0.6f))
                }
            }
        }
    }
}

/** Up next in the left half. Shuffle and repeat are left out, they sit right beside it. */
@Composable
internal fun DiscodQueuePanel(state: PlayerUiState, viewModel: PlayerViewModel, modifier: Modifier = Modifier) {
    val saveState by viewModel.queueSaveState.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(modifier) {
            QueuePanel(
                state = state,
                onPlayIndex = viewModel::playQueueIndex,
                onMove = viewModel::moveQueueItem,
                onRemove = viewModel::removeQueueItem,
                modifier = Modifier.fillMaxSize(),
                onRetry = viewModel::retryCurrent,
                onRetryRadio = viewModel::retrySongRadio,
                onKeepPlaying = viewModel::dismissSongRadio,
                saveState = saveState,
                onSaveQueue = viewModel::saveQueueAsPlaylist,
                onQueueSaveFailureSeen = viewModel::clearQueueSaveFailure,
                fillHeight = true,
                rowColor = Color.Transparent,
            )
        }
    }
}
