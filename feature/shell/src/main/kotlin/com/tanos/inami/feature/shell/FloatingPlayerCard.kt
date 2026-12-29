package com.tanos.inami.feature.shell

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.designsystem.theme.partShape
import com.tanos.inami.model.CornerPart

private enum class FloatingMode { EXPANDED, MINIMIZED }

/**
 * Hosts the player as a draggable floating card that can be expanded, shrunk to a compact
 * bar, or hidden entirely (leaving a small reopen button).
 */
@Composable
fun FloatingPlayerCard(
    onHidden: () -> Unit,
    onReopenAfterHidden: () -> Unit,
    hidden: Boolean,
    expandedContent: @Composable (onMinimize: () -> Unit) -> Unit,
    miniContent: @Composable (onExpand: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    if (hidden) {
        Box(modifier = modifier.fillMaxSize()) {
            Surface(
                shape = partShape(CornerPart.FLOATING_BAR),
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                onClick = { haptic.sectionOpen(); onReopenAfterHidden() },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = "Reopen player",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        var mode by remember { mutableStateOf(FloatingMode.EXPANDED) }
        var offsetX by remember { mutableStateOf(0.dp) }
        var offsetY by remember { mutableStateOf(0.dp) }
        val screenW = maxWidth
        val screenH = maxHeight

        val cardWidth by animateDpAsState(
            targetValue = if (mode == FloatingMode.EXPANDED) screenW * 0.98f else 300.dp,
            animationSpec = InamiMotion.current.spatial(),
            label = "floatingCardWidth",
        )
        val cardHeight by animateDpAsState(
            targetValue = if (mode == FloatingMode.EXPANDED) screenH * 0.95f else 84.dp,
            animationSpec = InamiMotion.current.spatial(),
            label = "floatingCardHeight",
        )
        // Keep the card fully on screen as it drags / resizes.
        val slackX = ((screenW - cardWidth) / 2).coerceAtLeast(0.dp)
        val slackY = ((screenH - cardHeight) / 2).coerceAtLeast(0.dp)
        val clampedX = offsetX.coerceIn(-slackX, slackX)
        val clampedY = offsetY.coerceIn(-slackY, slackY)

        val dragModifier = Modifier.pointerInput(mode) {
            detectDragGestures(
                onDragStart = { haptic.quickClick() },
                onDragEnd = { haptic.microDialPrecision() },
            ) { _, drag ->
                offsetX += drag.x.toDp()
                offsetY += drag.y.toDp()
            }
        }

        Surface(
            shape = cardShapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = clampedX, y = clampedY)
                .width(cardWidth)
                .height(cardHeight),
        ) {
            Box(Modifier.fillMaxSize()) {
                if (mode == FloatingMode.MINIMIZED) {
                    Box(Modifier.fillMaxSize().then(dragModifier)) {
                        miniContent {
                            haptic.quickClick()
                            mode = FloatingMode.EXPANDED
                        }
                    }
                } else {
                    expandedContent { mode = FloatingMode.MINIMIZED }
                }

                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (mode == FloatingMode.EXPANDED) {
                        Box(
                            modifier = Modifier.size(40.dp).then(dragModifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.DragIndicator, contentDescription = "Drag player")
                        }
                    }
                    InamiTooltip(if (mode == FloatingMode.EXPANDED) "Shrink player" else "Expand player") {
                        IconButton(onClick = {
                            haptic.quickClick()
                            mode = if (mode == FloatingMode.EXPANDED) FloatingMode.MINIMIZED else FloatingMode.EXPANDED
                        },
                            shapes = IconButtonDefaults.shapes(),) {
                            Icon(
                                if (mode == FloatingMode.EXPANDED) Icons.Filled.CloseFullscreen else Icons.Filled.OpenInFull,
                                contentDescription = if (mode == FloatingMode.EXPANDED) "Shrink player" else "Expand player",
                            )
                        }
                    }
                    InamiTooltip("Hide player") {
                        IconButton(onClick = { haptic.quickClick(); onHidden() }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Close, contentDescription = "Hide player")
                        }
                    }
                }
            }
        }
    }
}
