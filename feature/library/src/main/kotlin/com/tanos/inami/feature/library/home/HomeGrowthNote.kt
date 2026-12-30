package com.tanos.inami.feature.library.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.model.HomeSection

/** A section Home may add by itself, under a note that says why while it is [fresh]. */
@Composable
internal fun GrownSection(
    section: HomeSection,
    fresh: Boolean,
    arrange: HomeArrangeActions?,
    content: @Composable () -> Unit,
) {
    val motion = InamiMotion.current
    RevealColumn(spacing = 12.dp) {
        AnimatedVisibility(
            visible = fresh && arrange != null,
            enter = expandVertically(motion.spatial()) + fadeIn(motion.effects()),
            exit = shrinkVertically(motion.spatial()) + fadeOut(motion.fastEffects()),
        ) {
            GrowthNote(
                reason = growthReason(section),
                onKeep = { arrange?.onKeep?.invoke() },
                onHide = { arrange?.onHide?.invoke(section) },
                modifier = Modifier.padding(horizontal = HomeEdgePadding),
            )
        }
        content()
    }
}

/** The same note on its own, for styles where a section is too small to carry it. */
@Composable
internal fun GrowthNoteFor(section: HomeSection, arrange: HomeArrangeActions, modifier: Modifier = Modifier) {
    GrowthNote(growthReason(section), arrange.onKeep, { arrange.onHide(section) }, modifier)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GrowthNote(reason: String, onKeep: () -> Unit, onHide: () -> Unit, modifier: Modifier = Modifier) {
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShape(topStart = 28.dp, topEnd = 28.dp, bottomEnd = 28.dp, bottomStart = 8.dp),
        color = colors.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(start = 20.dp, top = 16.dp, end = 12.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Eco, contentDescription = null, tint = colors.primary, modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("New on your Home", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(reason, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
            Row(
                modifier = Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = {
                        haptic.quickClick()
                        onHide()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Hide") }
                FilledTonalButton(
                    onClick = {
                        haptic.quickClick()
                        onKeep()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Keep") }
            }
        }
    }
}

private fun growthReason(section: HomeSection): String = when (section) {
    HomeSection.YOUR_WEEK -> "You've been listening for over a week, so here is how it looks."
    HomeSection.FORGOTTEN_FAVOURITES -> "You used to play these a lot, then stopped."
    HomeSection.ON_THIS_DAY -> "Your history now goes back far enough to look at past years."
    else -> section.description
}
