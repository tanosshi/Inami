package com.tanos.inami.feature.library.playlist

import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.designsystem.component.InamiTooltip
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController

data class SelectionAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SelectionActionBar(
    actions: List<SelectionAction>,
    modifier: Modifier = Modifier,
    selectedCount: Int = 0,
    onClear: (() -> Unit)? = null,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    HorizontalFloatingToolbar(
        expanded = true,
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        leadingContent = if (onClear != null) {
            {
                InamiTooltip("Close selection") {
                    IconButton(
                        onClick = {
                            haptic.quickClick()
                            onClear()
                        },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close selection")
                    }
                }
                AnimatedContent(
                    targetState = selectedCount,
                    transitionSpec = {
                        val up = targetState > initialState
                        (slideInVertically(motion.fastSpatial()) { if (up) it else -it } + fadeIn(motion.fastEffects()))
                            .togetherWith(slideOutVertically(motion.fastSpatial()) { if (up) -it else it } + fadeOut(motion.fastEffects()))
                    },
                    label = "selectionCount",
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .widthIn(min = 28.dp)
                        .padding(end = 8.dp)
                        .semantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = "$selectedCount selected"
                        },
                ) { count ->
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            null
        },
    ) {
        // More than this doesn't fit next to the count on a narrow phone.
        val direct = if (actions.size > MAX_DIRECT_ACTIONS) actions.take(MAX_DIRECT_ACTIONS - 1) else actions
        direct.forEachIndexed { index, action ->
            val onClick = {
                haptic.quickClick()
                action.onClick()
            }
            if (index == 0) {
                InamiTooltip(action.label) {
                    FilledIconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
                        Icon(action.icon, contentDescription = action.label)
                    }
                }
            } else {
                InamiTooltip(action.label) {
                    IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
                        Icon(action.icon, contentDescription = action.label)
                    }
                }
            }
        }
        if (direct.size < actions.size) MoreActions(actions.drop(direct.size))
    }
}

private const val MAX_DIRECT_ACTIONS = 4

@Composable
private fun MoreActions(actions: List<SelectionAction>) {
    val haptic = LocalHapticController.current
    var open by remember { mutableStateOf(false) }
    Box {
        InamiTooltip("More actions") {
            IconButton(
                onClick = {
                    haptic.quickClick()
                    open = true
                },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More actions")
            }
        }
        InamiDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { action ->
                InamiDropdownMenuItem(
                    text = action.label,
                    leadingIcon = { Icon(action.icon, contentDescription = null) },
                    onClick = {
                        haptic.quickClick()
                        open = false
                        action.onClick()
                    },
                )
            }
        }
    }
}

/** The menu button of a row. While songs are being selected it makes way, so nothing there acts on one song only. */
@Composable
internal fun RowMenuSlot(selecting: Boolean, button: @Composable () -> Unit) {
    val motion = InamiMotion.current
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        androidx.compose.animation.AnimatedVisibility(
            visible = !selecting,
            enter = fadeIn(motion.fastEffects()) + scaleIn(motion.fastSpatial(), initialScale = 0.8f),
            exit = fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 0.8f),
        ) { button() }
    }
}

@Composable
fun AnimatedSelectionActionBar(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically(motion.spatial()) { it / 2 } + fadeIn(motion.effects()) +
            scaleIn(motion.spatial(), initialScale = 0.9f),
        exit = slideOutVertically(motion.fastSpatial()) { it / 2 } + fadeOut(motion.fastEffects()) +
            scaleOut(motion.fastSpatial(), targetScale = 0.9f),
    ) {
        content()
    }
}
