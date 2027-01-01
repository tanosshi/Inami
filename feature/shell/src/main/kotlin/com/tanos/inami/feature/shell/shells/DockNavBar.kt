package com.tanos.inami.feature.shell.shells

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.ArtworkImage
import com.tanos.inami.designsystem.component.MiniPlayerArtworkSlot
import com.tanos.inami.designsystem.component.pressScale
import com.tanos.inami.designsystem.component.rememberLivePlaybackFraction
import com.tanos.inami.feature.shell.PlayerBarViewModel
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.PlaybackPositionState
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.SongSource

private val DockItemWidth = 56.dp

/** Lets five tabs and the cover fit a 360 dp phone. More tabs than fit at this width scroll. */
private val DockItemMinWidth = 44.dp
private val DockCoverSize = 64.dp
private val DockGap = 10.dp
private val DockRingWidth = 4.dp
private val DockArtworkSize = 52.dp

/** The tab pill with the playing song's [songCover] next to it. Without a song the pill has the row to itself. */
@Composable
internal fun DockNavBar(
    tabs: List<NavKey>,
    selectedIndex: Int,
    indicator: NavIndicatorState,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    navigationBarInset: Boolean,
    dim: Modifier,
    modifier: Modifier,
    cover: String?,
    songCover: (@Composable () -> Unit)?,
) {
    val motion = InamiMotion.current
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val insets = if (navigationBarInset) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(insets)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        val room = maxWidth - if (songCover != null) DockCoverSize + DockGap else 0.dp
        val natural = DockItemWidth * tabs.size + FloatingPadding * 2
        val pillWidth by animateDpAsState(minOf(natural, room), motion.spatial(), label = "dockPill")
        val contentWidth = maxOf(pillWidth, DockItemMinWidth * tabs.size + FloatingPadding * 2)
        KeepSelectedTabInView(
            indicator = indicator,
            scrollState = scrollState,
            tabSizePx = with(density) { ((contentWidth - FloatingPadding * 2) / tabs.size).roundToPx() },
            tabsStartPx = with(density) { FloatingPadding.roundToPx() },
            viewportPx = with(density) { pillWidth.roundToPx() },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            FloatingPill(
                tabs = tabs,
                selectedIndex = selectedIndex,
                indicator = indicator,
                enabled = enabled,
                onSelect = onSelect,
                dim = dim,
                cover = cover,
                modifier = Modifier.weight(1f, fill = false).width(pillWidth),
                scrollState = scrollState,
                contentWidth = contentWidth,
                indicatorInset = 0.dp,
            )
            AnimatedVisibility(
                visible = songCover != null,
                enter = fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.6f) +
                    expandHorizontally(motion.spatial(), expandFrom = Alignment.Start, clip = false),
                exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f) +
                    shrinkHorizontally(motion.spatial(), shrinkTowards = Alignment.Start, clip = false),
            ) {
                Box(Modifier.padding(start = DockGap).size(DockCoverSize)) { songCover?.invoke() }
            }
        }
    }
}

@Composable
internal fun ShellDockCover(viewModel: PlayerBarViewModel, onClick: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val livePosition = viewModel.positionState.collectAsStateWithLifecycle()
    DockCover(
        state = state,
        livePosition = livePosition,
        onClick = onClick,
        onPlayPause = viewModel::playPause,
        onRetry = viewModel::retryCurrent,
    )
}

/** Stands in for the mini player: the cover inside a ring that shows how far the song is. Holding it plays or pauses. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DockCover(
    state: PlaybackState,
    livePosition: State<PlaybackPositionState>?,
    onClick: () -> Unit,
    onPlayPause: () -> Unit,
    onRetry: () -> Unit,
) {
    val song = state.currentSong ?: return
    val failed = state.playbackError != null
    val loading = !failed && state.isBufferingIndicatorVisible && song.source == SongSource.STREAM
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val progress = rememberLivePlaybackFraction(state, livePosition)
    val ring by animateColorAsState(
        when {
            failed -> colors.error
            state.isPlaying -> colors.primary
            else -> colors.outline
        },
        motion.effects(),
        label = "dockRing",
    )
    val track = colors.secondaryContainer
    val description = stringResource(
        if (failed) R.string.shell_dock_cover_failed else R.string.shell_dock_cover,
        song.title,
        song.artist,
    )
    val holdLabel = stringResource(
        when {
            failed -> R.string.shell_dock_retry
            state.isPlaying -> R.string.shell_dock_pause
            else -> R.string.shell_dock_play
        },
    )
    Box(
        modifier = Modifier
            .size(DockCoverSize)
            .testTag(DOCK_COVER_TEST_TAG)
            .pressScale(source)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh)
            .combinedClickable(
                interactionSource = source,
                indication = LocalIndication.current,
                role = Role.Button,
                onClickLabel = stringResource(R.string.shell_dock_open_player),
                onLongClickLabel = holdLabel,
                hapticFeedbackEnabled = false,
                onLongClick = {
                    haptic.raindropSplashClean()
                    if (failed) onRetry() else onPlayPause()
                },
                onClick = onClick,
            )
            .semantics { contentDescription = description }
            .drawBehind {
                val width = DockRingWidth.toPx()
                val topLeft = Offset(width / 2f, width / 2f)
                val arc = Size(size.width - width, size.height - width)
                val stroke = Stroke(width, cap = StrokeCap.Round)
                val played = progress.floatValue.coerceIn(0f, 1f) * 360f
                val rest = 360f - played - RingGapDegrees * 2
                if (rest > 0f) drawArc(track, -90f + played + RingGapDegrees, rest, false, topLeft, arc, style = stroke)
                if (played > 0f) drawArc(ring, -90f, played, false, topLeft, arc, style = stroke)
            },
        contentAlignment = Alignment.Center,
    ) {
        MiniPlayerArtworkSlot(Modifier.size(DockArtworkSize)) { shared ->
            ArtworkImage(
                model = song.artworkUri,
                contentDescription = null,
                modifier = shared.size(DockArtworkSize),
                shape = CircleShape,
                crossfade = false,
                retainPreviousCover = true,
                coverOwner = song.id,
            )
        }
        val appear = fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.6f)
        val vanish = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.6f)
        androidx.compose.animation.AnimatedVisibility(visible = loading, enter = appear, exit = vanish) {
            ContainedLoadingIndicator(Modifier.size(40.dp))
        }
        androidx.compose.animation.AnimatedVisibility(visible = failed, enter = appear, exit = vanish) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(colors.errorContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PriorityHigh, contentDescription = null, tint = colors.onErrorContainer)
            }
        }
    }
}

const val DOCK_COVER_TEST_TAG = "dock_cover"

/** Keeps the round ends of the played and the remaining part apart. */
private const val RingGapDegrees = 12f
