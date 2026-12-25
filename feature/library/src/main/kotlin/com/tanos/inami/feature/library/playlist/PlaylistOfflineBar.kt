package com.tanos.inami.feature.library.playlist

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiSwitch
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.theme.cardShape
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Stable
internal class PlaylistOfflineActions(
    val onKeepOffline: (Boolean) -> Unit,
    val onRetryFailed: () -> Unit,
    val onOpenSync: () -> Unit,
    val barHidden: Boolean,
    val onHideBar: () -> Unit,
)

/**
 * Says how much of a playlist is on this phone and brings the rest of it here. A one-time download has nothing left
 * to offer once it is complete: the bar says so, a ring runs around once, and it leaves. A swipe to either side
 * removes the bar for good; the playlist's menu has the same choices.
 */
@Composable
internal fun PlaylistOfflineBar(
    ui: PlaylistOfflineUi,
    actions: PlaylistOfflineActions,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val finished = ui.isFinishedDownload
    var sawWork by rememberSaveable { mutableStateOf(false) }
    if (!finished && (ui.active > 0 || ui.preparing) && !sawWork) sawWork = true
    val farewell = remember { Animatable(0f) }
    LaunchedEffect(finished) {
        farewell.snapTo(0f)
        if (!finished || !sawWork) return@LaunchedEffect
        launch { farewell.animateTo(1f, tween(FAREWELL_MS, easing = LinearEasing)) }
        // Waited for on its own, since the ring jumps to its end when animations are off.
        delay(FAREWELL_MS.toLong())
        sawWork = false
    }
    AnimatedVisibility(
        visible = !actions.barHidden && (!finished || sawWork),
        enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
        exit = shrinkVertically(motion.spatial()) + fadeOut(motion.effects()),
    ) {
        SwipeAway(enabled = enabled, onSwipedAway = actions.onHideBar) {
            OfflineBarContent(ui, actions, enabled, farewell = { farewell.value }, modifier = modifier)
        }
    }
}

@Composable
private fun SwipeAway(enabled: Boolean, onSwipedAway: () -> Unit, content: @Composable () -> Unit) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(0f) }
    var pastThreshold by remember { mutableStateOf(false) }
    val minVelocity = with(LocalDensity.current) { SWIPE_VELOCITY.toPx() }
    Box(
        Modifier
            .onSizeChanged { width = it.width.toFloat() }
            .draggable(
                orientation = Orientation.Horizontal,
                enabled = enabled,
                state = rememberDraggableState { delta ->
                    val target = (offset.value + delta).coerceIn(-width, width)
                    val past = abs(target) > width * SWIPE_FRACTION
                    if (past != pastThreshold) {
                        pastThreshold = past
                        haptic.microDialPrecision()
                    }
                    scope.launch { offset.snapTo(target) }
                },
                onDragStopped = { velocity ->
                    val flung = abs(velocity) > minVelocity && velocity.sign == offset.value.sign
                    val turnedBack = abs(velocity) > minVelocity && velocity.sign != offset.value.sign
                    val leaves = offset.value != 0f && !turnedBack && (pastThreshold || flung)
                    pastThreshold = false
                    scope.launch {
                        if (leaves) {
                            haptic.quickClick()
                            offset.animateTo(width * offset.value.sign, motion.fastSpatial(), initialVelocity = velocity)
                            onSwipedAway()
                        } else {
                            offset.animateTo(0f, motion.spatial(), initialVelocity = velocity)
                        }
                    }
                },
            )
            .graphicsLayer {
                translationX = offset.value
                alpha = if (width > 0f) 1f - (abs(offset.value) / width).coerceIn(0f, 1f) else 1f
            }
            .semantics {
                customActions = listOf(CustomAccessibilityAction("Remove download bar") { onSwipedAway(); true })
            },
    ) { content() }
}

@Composable
private fun OfflineBarContent(
    ui: PlaylistOfflineUi,
    actions: PlaylistOfflineActions,
    enabled: Boolean,
    farewell: () -> Float,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    Surface(
        shape = OfflineBarShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OfflineGlyph(ui, farewell)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (ui.canKeepOffline) "Keep offline" else "Download playlist",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                    )
                    AnimatedContent(
                        targetState = ui.statusText(),
                        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                        label = "offlineStatus",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    ) { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                OfflineControl(ui, actions, enabled)
            }
            NoticeLine(
                visible = ui.failed > 0,
                text = if (ui.failed == 1) "1 download failed" else "${ui.failed} downloads failed",
                color = MaterialTheme.colorScheme.error,
                action = "Retry",
                enabled = enabled,
                onAction = actions.onRetryFailed,
            )
            NoticeLine(
                visible = ui.canOpenSync && ui.needsAnswer > 0,
                text = if (ui.needsAnswer == 1) "1 song didn't sync" else "${ui.needsAnswer} songs didn't sync",
                color = MaterialTheme.colorScheme.error,
                action = "Review",
                enabled = enabled,
                onAction = actions.onOpenSync,
            )
            NoticeLine(
                visible = ui.canOpenSync && ui.needsAnswer == 0 && ui.waitingToUpload > 0,
                text = if (ui.waitingToUpload == 1) "1 change is going online" else "${ui.waitingToUpload} changes are going online",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                action = "Details",
                enabled = enabled,
                onAction = actions.onOpenSync,
            )
        }
    }
}

@Composable
private fun OfflineControl(ui: PlaylistOfflineUi, actions: PlaylistOfflineActions, enabled: Boolean) {
    val haptic = LocalHapticController.current
    when {
        ui.canKeepOffline -> InamiSwitch(
            checked = ui.keepsOffline,
            onCheckedChange = { on ->
                if (on) haptic.successPulse() else haptic.toggleSwitch()
                actions.onKeepOffline(on)
            },
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = "Keep this playlist offline" },
        )
        ui.active > 0 -> FilledTonalButton(
            onClick = {
                haptic.quickClick()
                actions.onKeepOffline(false)
            },
            enabled = enabled,
            shapes = ButtonDefaults.shapes(),
        ) { Text("Stop") }
        !ui.complete -> FilledTonalButton(
            onClick = {
                haptic.successPulse()
                actions.onKeepOffline(true)
            },
            enabled = enabled && !ui.preparing,
            shapes = ButtonDefaults.shapes(),
        ) { Text("Download") }
    }
}

private enum class GlyphState { LOOKING_UP, DOWNLOADING, LEAVING, COMPLETE, OPEN }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OfflineGlyph(ui: PlaylistOfflineUi, farewell: () -> Float) {
    val motion = InamiMotion.current
    val state = when {
        ui.preparing -> GlyphState.LOOKING_UP
        ui.active > 0 -> GlyphState.DOWNLOADING
        ui.isFinishedDownload -> GlyphState.LEAVING
        ui.total > 0 && ui.complete -> GlyphState.COMPLETE
        else -> GlyphState.OPEN
    }
    val progress by animateFloatAsState(
        targetValue = if (ui.total == 0) 0f else ui.saved.toFloat() / ui.total,
        animationSpec = motion.effects(),
        label = "offlineProgress",
    )
    AnimatedContent(
        targetState = state,
        transitionSpec = {
            (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.6f)) togetherWith fadeOut(motion.fastEffects())
        },
        label = "offlineGlyph",
    ) { shown ->
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            when (shown) {
                GlyphState.LOOKING_UP -> LoadingIndicator(Modifier.size(40.dp))
                GlyphState.DOWNLOADING -> CircularWavyProgressIndicator(progress = { progress }, modifier = Modifier.size(32.dp))
                GlyphState.LEAVING -> {
                    CircularWavyProgressIndicator(progress = farewell, modifier = Modifier.size(40.dp))
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                GlyphState.COMPLETE -> Icon(
                    Icons.Rounded.DownloadDone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                GlyphState.OPEN -> Icon(
                    Icons.Rounded.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun NoticeLine(
    visible: Boolean,
    text: String,
    color: Color,
    action: String,
    enabled: Boolean,
    onAction: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val shownText = rememberLastShown(text.takeIf { visible }) ?: text
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
        exit = shrinkVertically(motion.fastSpatial()) + fadeOut(motion.fastEffects()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shownText, style = MaterialTheme.typography.bodyMediumEmphasized, color = color, modifier = Modifier.weight(1f))
            TextButton(
                onClick = {
                    haptic.quickClick()
                    onAction()
                },
                enabled = enabled,
                shapes = ButtonDefaults.shapes(),
            ) { Text(action) }
        }
    }
}

private val OfflineBarShape: Shape
    @Composable @ReadOnlyComposable get() = cardShape(topStart = 28.dp, topEnd = 28.dp, bottomEnd = 28.dp, bottomStart = 8.dp)

private const val FAREWELL_MS = 3_000
private const val SWIPE_FRACTION = 0.4f
private val SWIPE_VELOCITY = 600.dp
