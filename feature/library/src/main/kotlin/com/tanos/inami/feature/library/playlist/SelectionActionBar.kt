package com.tanos.inami.feature.library.playlist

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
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
        actions.forEachIndexed { index, action ->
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
