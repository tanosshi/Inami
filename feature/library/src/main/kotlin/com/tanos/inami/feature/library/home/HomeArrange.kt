package com.tanos.inami.feature.library.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiDropdownMenu
import com.tanos.inami.designsystem.component.InamiDropdownMenuItem
import com.tanos.inami.feature.library.R
import com.tanos.inami.model.HomeSection

internal const val ARRANGE_LABEL = "Move or hide this section"

/** What holding a section on Home can do. */
class HomeArrangeActions(
    val onMove: (section: HomeSection, neighbour: HomeSection, after: Boolean) -> Unit,
    val onHide: (HomeSection) -> Unit,
    val onEditHome: () -> Unit,
    /** Keeps the section Home added by itself. */
    val onKeep: () -> Unit = {},
    /** Shows the Home styles to pick from. */
    val onPickStyle: () -> Unit = {},
)

/** Opens the menu of the section it is read in; null where sections can't be changed. */
internal val LocalArrangeSection = compositionLocalOf<(() -> Unit)?> { null }

@Stable
internal class HomeArranger {
    /** Key of the item whose menu is open; Last.fm is one section made of several items. */
    var open by mutableStateOf<String?>(null)
}

/** Holding any part of a section that isn't a button itself opens its menu; [shown] is what Home shows, in order. */
@Composable
internal fun ArrangeableSection(
    itemKey: String,
    section: HomeSection,
    shown: List<HomeSection>,
    arranger: HomeArranger,
    actions: HomeArrangeActions?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (actions == null) {
        Box(modifier, propagateMinConstraints = true) { content() }
        return
    }
    val haptic = LocalHapticController.current
    val hold = remember(arranger, itemKey, haptic) {
        {
            haptic.sectionOpen()
            arranger.open = itemKey
        }
    }
    val currentHold by rememberUpdatedState(hold)
    val open = arranger.open == itemKey
    val scale by animateFloatAsState(if (open) HeldScale else 1f, InamiMotion.current.fastSpatial(), label = "homeSectionHeld")
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(Unit) { detectTapGestures(onLongPress = { currentHold() }) },
        propagateMinConstraints = true,
    ) {
        CompositionLocalProvider(LocalArrangeSection provides hold, content = content)
        // As tall as a title, so the menu opens right under it and not below the whole section.
        Box(Modifier.padding(start = HomeEdgePadding).height(48.dp)) {
            InamiDropdownMenu(expanded = open, onDismissRequest = { arranger.open = null }) {
                ArrangeMenuItems(section, shown, actions, onDone = { arranger.open = null })
            }
        }
    }
}

@Composable
private fun ArrangeMenuItems(section: HomeSection, shown: List<HomeSection>, actions: HomeArrangeActions, onDone: () -> Unit) {
    val haptic = LocalHapticController.current
    val place = shown.indexOf(section)
    val above = shown.getOrNull(place - 1)
    val below = shown.getOrNull(place + 1).takeIf { place >= 0 }
    fun act(action: () -> Unit): () -> Unit = {
        haptic.quickClick()
        onDone()
        action()
    }
    InamiDropdownMenuItem(
        text = "Move up",
        onClick = act { above?.let { actions.onMove(section, it, false) } },
        enabled = above != null,
        leadingIcon = { Icon(Icons.Rounded.ArrowUpward, contentDescription = null) },
    )
    InamiDropdownMenuItem(
        text = "Move down",
        onClick = act { below?.let { actions.onMove(section, it, true) } },
        enabled = below != null,
        leadingIcon = { Icon(Icons.Rounded.ArrowDownward, contentDescription = null) },
    )
    InamiDropdownMenuItem(
        text = "Hide",
        onClick = act { actions.onHide(section) },
        leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
    )
    HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 8.dp))
    InamiDropdownMenuItem(
        text = stringResource(R.string.home_style),
        onClick = act(actions.onPickStyle),
        leadingIcon = { Icon(Icons.Rounded.Dashboard, contentDescription = null) },
    )
    InamiDropdownMenuItem(
        text = "All sections",
        onClick = act(actions.onEditHome),
        leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
    )
}

private const val HeldScale = 0.97f
