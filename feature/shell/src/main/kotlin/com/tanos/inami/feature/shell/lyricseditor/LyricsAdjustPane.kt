package com.tanos.inami.feature.shell.lyricseditor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tanos.inami.common.LyricsDocument
import com.tanos.inami.common.LyricsDocumentLine
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.rememberLivePlaybackPositionMs
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.designsystem.theme.groupRowShape
import com.tanos.inami.model.PlaybackPositionState

/** Plays the lyrics along with the song and moves lines that come too early or too late. */
@Composable
internal fun LyricsAdjustPane(
    state: LyricsEditorState,
    player: EditorPlayback,
    position: State<PlaybackPositionState>,
    actions: LyricsEditorActions,
    bottomInset: Dp,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val rows = remember(state.document) { state.document.lines.filter { it.timeMs != null || it.text.isNotBlank() } }
    val livePosition = rememberLivePlaybackPositionMs(position, player.running)
    val sung = remember(rows, player.current) {
        derivedStateOf {
            if (player.current) rows.lastOrNull { it.timeMs != null && it.timeMs!! <= livePosition.longValue }?.id else null
        }
    }
    var openLine by rememberSaveable { mutableStateOf<Long?>(null) }
    val list = rememberLazyListState()
    // Follows the song only while nobody is busy with a line.
    LaunchedEffect(sung.value, player.running) {
        val at = rows.indexOfFirst { it.id == sung.value }
        if (at < 0 || !player.running || openLine != null || list.isScrollInProgress) return@LaunchedEffect
        val target = (at + HEADER_ROWS - LINES_ABOVE).coerceAtLeast(0)
        if (motion.enabled) list.animateScrollToItem(target) else list.scrollToItem(target)
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomInset + EditorBarClearance + 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "all") { ShiftAllCard(state.document, actions) }
            itemsIndexed(rows, key = { _, line -> line.id }) { index, line ->
                val playing by remember(line.id, sung) { derivedStateOf { sung.value == line.id } }
                AdjustRow(
                    line = line,
                    first = index == 0,
                    last = index == rows.lastIndex,
                    playing = playing,
                    open = openLine == line.id,
                    songIsCurrent = player.current,
                    onOpen = {
                        haptic.quickClick()
                        openLine = if (openLine == line.id) null else line.id
                        if (openLine != null) line.timeMs?.let { actions.playFrom((it - HEAR_BEFORE_MS).coerceAtLeast(0L)) }
                    },
                    actions = actions,
                )
            }
        }
        LyricsEditorBar(state, player, position, actions, bottomInset, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun ShiftAllCard(document: LyricsDocument, actions: LyricsEditorActions) {
    val haptic = LocalHapticController.current
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = cardShape(topStart = 32.dp, topEnd = 32.dp, bottomEnd = 32.dp, bottomStart = 8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (document.isTimed) "Move every line" else "No line has a time yet",
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            Text(
                if (document.isTimed) {
                    "For lyrics that are off by the same amount all the way through. Tap a line below to move only that one."
                } else {
                    "Sync the lyrics first, then fine-tune them here."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (document.isTimed) {
                StepButtons("All lines", onStep = actions.shiftAll)
            } else {
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        actions.setMode(LyricsEditorMode.SYNC)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Sync now") }
            }
        }
    }
}

@Composable
private fun AdjustRow(
    line: LyricsDocumentLine,
    first: Boolean,
    last: Boolean,
    playing: Boolean,
    open: Boolean,
    songIsCurrent: Boolean,
    onOpen: () -> Unit,
    actions: LyricsEditorActions,
) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val container by animateColorAsState(
        when {
            playing -> colors.tertiaryContainer
            open -> colors.surfaceContainerHighest
            else -> colors.surfaceContainer
        },
        motion.effects(),
        label = "adjustRow",
    )
    val shape = groupRowShape(first, last)
    Surface(
        color = container,
        contentColor = if (playing) colors.onTertiaryContainer else colors.onSurface,
        shape = shape,
        modifier = Modifier.fillMaxWidth(),
    ) {
        RevealColumn(spacing = 0.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .selectable(selected = open, onClick = onOpen)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    line.text.ifBlank { "Pause" },
                    style = if (playing) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                if (line.timeMs == null) {
                    Text("No time", style = MaterialTheme.typography.labelMedium, color = colors.error)
                } else {
                    TimeTag(line.timeMs)
                }
            }
            AnimatedVisibility(
                visible = open,
                enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
                exit = shrinkVertically(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (line.timeMs != null) StepButtons("This line", onStep = { actions.nudge(line.id, it) })
                    TextButton(
                        onClick = {
                            haptic.microDialPrecision()
                            actions.placeNow(line.id)
                        },
                        enabled = songIsCurrent,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) { Text(if (songIsCurrent) "Starts right now" else "Play the song to set the time by ear") }
                }
            }
        }
    }
}

/** Earlier on the left, later on the right, small steps in the middle. */
@Composable
private fun StepButtons(what: String, onStep: (Long) -> Unit) {
    val haptic = LocalHapticController.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Earlier", style = MaterialTheme.typography.labelMediumEmphasized)
            Text("Later", style = MaterialTheme.typography.labelMediumEmphasized)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            Steps.forEachIndexed { index, step ->
                FilledTonalButton(
                    onClick = {
                        haptic.microDialPrecision()
                        onStep(step.ms)
                    },
                    shapes = ButtonDefaults.shapes(
                        shape = groupStepShape(index),
                        pressedShape = cardShape(4.dp),
                    ),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    modifier = Modifier.weight(1f).semantics { contentDescription = "$what ${step.spoken}" },
                ) { Text(step.label, style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun groupStepShape(index: Int) = when (index) {
    0 -> cardShape(topStart = 20.dp, topEnd = 8.dp, bottomEnd = 8.dp, bottomStart = 20.dp)
    Steps.lastIndex -> cardShape(topStart = 8.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 8.dp)
    else -> cardShape(8.dp)
}

private class Step(val ms: Long, val label: String, val spoken: String)

private val Steps = listOf(
    Step(-500L, "\u22120.5 s", "half a second earlier"),
    Step(-100L, "\u22120.1 s", "a tenth of a second earlier"),
    Step(100L, "+0.1 s", "a tenth of a second later"),
    Step(500L, "+0.5 s", "half a second later"),
)

private const val HEADER_ROWS = 1
private const val LINES_ABOVE = 2
private const val HEAR_BEFORE_MS = 1_500L
