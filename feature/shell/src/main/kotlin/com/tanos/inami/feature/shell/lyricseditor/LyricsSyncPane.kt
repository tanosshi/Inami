package com.tanos.inami.feature.shell.lyricseditor

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.LyricsDocumentLine
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.PlaybackPositionState

/** The song plays and every tap gives the marked line its time. */
@Composable
internal fun LyricsSyncPane(
    state: LyricsEditorState,
    player: EditorPlayback,
    position: State<PlaybackPositionState>,
    actions: LyricsEditorActions,
    bottomInset: Dp,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val list = rememberLazyListState()
    val lines = state.document.lines
    // A phone on its side has no room for both below each other.
    val sideBySide = maxHeight < ShortPane && maxWidth > maxHeight
    val lead = with(LocalDensity.current) { (maxHeight / 6).roundToPx() }
    LaunchedEffect(state.syncLine, lines.size) {
        if (lines.isEmpty()) return@LaunchedEffect
        val target = state.syncLine.coerceAtMost(lines.lastIndex)
        if (motion.enabled) list.animateScrollToItem(target, -lead) else list.scrollToItem(target, -lead)
    }
    val lineList: @Composable (Modifier) -> Unit = { modifier ->
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            modifier = modifier,
        ) {
            itemsIndexed(lines, key = { _, line -> line.id }) { index, line ->
                SyncLine(
                    line = line,
                    next = index == state.syncLine,
                    onClick = {
                        haptic.quickClick()
                        actions.chooseSyncLine(index)
                    },
                )
            }
        }
    }
    val controls: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            TapPanel(state, player, actions, TapButtonHeight)
            LyricsEditorBar(state, player, position, actions, bottomInset, Modifier.padding(top = 12.dp))
        }
    }
    if (sideBySide) {
        Row(Modifier.fillMaxSize()) {
            lineList(Modifier.weight(1f).fillMaxHeight())
            controls(Modifier.weight(1f).verticalScroll(rememberScrollState()))
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            lineList(Modifier.weight(1f).fillMaxWidth())
            controls(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SyncLine(line: LyricsDocumentLine, next: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    if (line.text.isBlank()) {
        Spacer(Modifier.height(16.dp))
        return
    }
    val ink by animateColorAsState(
        when {
            next -> colors.onSurface
            line.timeMs != null -> colors.onSurfaceVariant
            else -> colors.onSurfaceVariant.copy(alpha = 0.6f)
        },
        motion.effects(),
        label = "syncLineInk",
    )
    val size = animateFloatAsState(if (next) 1f else SMALL_LINE, motion.spatial(), label = "syncLineSize")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape(16.dp))
            .clickable(onClickLabel = "Tap this line next", onClick = onClick)
            .semantics { selected = next }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            line.text,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = ink,
            modifier = Modifier.weight(1f).graphicsLayer {
                scaleX = size.value
                scaleY = size.value
                transformOrigin = TransformOrigin(0f, 0.5f)
            },
        )
        TimeTag(line.timeMs, Modifier.padding(start = 12.dp))
    }
}

/** A line's time, or nothing while it has none. */
@Composable
internal fun TimeTag(timeMs: Long?, modifier: Modifier = Modifier) {
    AnimatedContent(timeMs != null, modifier, transitionSpec = InamiMotion.current.crossfade(), label = "timeTag") { timed ->
        if (timed) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = cardShape(8.dp)) {
                Text(
                    lyricsTimeLabel(timeMs ?: 0L),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

private enum class TapStep { PLAY, WAIT, TAP, DONE }

@Composable
private fun TapPanel(state: LyricsEditorState, player: EditorPlayback, actions: LyricsEditorActions, height: Dp) {
    val haptic = LocalHapticController.current
    val document = state.document
    val step = when {
        state.syncLine >= document.lines.size -> TapStep.DONE
        player.running -> TapStep.TAP
        player.current && player.playing -> TapStep.WAIT
        else -> TapStep.PLAY
    }
    val sung = remember(document) { document.sungLines }
    val timed = remember(document) { document.sungLines - document.untimedLines }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        // The square corners point at the list the taps go to.
        shape = cardShape(topStart = 8.dp, topEnd = 8.dp, bottomEnd = 32.dp, bottomStart = 32.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = when (step) {
                    TapStep.DONE -> "All ${lineCount(sung)} have a time"
                    TapStep.PLAY -> "Play the song, then tap when each line starts"
                    else -> "$timed of ${lineCount(sung)} synced"
                },
                style = MaterialTheme.typography.titleSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { if (step == TapStep.DONE) liveRegion = LiveRegionMode.Polite },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InamiTooltip("One line back") {
                    FilledTonalIconButton(
                        onClick = {
                            haptic.microDialPrecision()
                            actions.stepBack()
                        },
                        enabled = state.syncLine > 0,
                        shapes = IconButtonDefaults.shapes(shape = cardShape(20.dp), pressedShape = cardShape(12.dp)),
                        modifier = Modifier.width(64.dp).height(height),
                    ) { Icon(Icons.Rounded.SkipPrevious, contentDescription = "One line back") }
                }
                TapButton(step, height, actions, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TapButton(step: TapStep, height: Dp, actions: LyricsEditorActions, modifier: Modifier) {
    val haptic = LocalHapticController.current
    val interactions = remember { MutableInteractionSource() }
    val currentStep by rememberUpdatedState(step)
    var pressTimed by remember { mutableStateOf(false) }
    // The finger going down is the moment meant, not the finger coming up a tenth of a second later.
    LaunchedEffect(interactions) {
        interactions.interactions.collect { interaction ->
            if (interaction !is PressInteraction.Press) return@collect
            // Set anew by every press, so one that was cancelled doesn't swallow the next click.
            pressTimed = currentStep == TapStep.TAP
            if (pressTimed) {
                haptic.elasticBounce()
                actions.tap(SystemClock.elapsedRealtime())
            }
        }
    }
    Button(
        onClick = {
            if (pressTimed) {
                pressTimed = false
            } else {
                haptic.quickClick()
                when (step) {
                    // Screen readers click without a press.
                    TapStep.TAP -> actions.tap(SystemClock.elapsedRealtime())
                    TapStep.PLAY -> actions.togglePlay()
                    TapStep.DONE -> actions.setMode(LyricsEditorMode.ADJUST)
                    TapStep.WAIT -> Unit
                }
            }
        },
        interactionSource = interactions,
        shapes = buttonShapesFor(height),
        modifier = modifier.height(height),
    ) {
        AnimatedContent(step, transitionSpec = InamiMotion.current.crossfade(), contentAlignment = Alignment.Center, label = "tapStep") { shown ->
            if (shown == TapStep.WAIT) {
                LoadingIndicator(Modifier.size(48.dp), color = LocalContentColor.current)
            } else {
                Text(
                    when (shown) {
                        TapStep.PLAY -> "Play"
                        TapStep.DONE -> "Listen and adjust"
                        else -> "Tap"
                    },
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = ButtonDefaults.MinWidth),
                )
            }
        }
    }
}

private val TapButtonHeight = 96.dp
private const val SMALL_LINE = 0.72f
