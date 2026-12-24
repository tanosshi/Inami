package com.tanos.inami.designsystem.health

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.FeatureId
import com.tanos.inami.model.FeatureStatus

/**
 * What the switched-on feature [id] still lacks and the button that solves it; gone as soon as it works.
 * [modifier] gives it the surface of the group it belongs to.
 */
@Composable
fun FeatureLine(id: FeatureId, modifier: Modifier = Modifier) {
    val health = LocalFeatureHealth.current
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val status by rememberFeatureStatus(id)
    // Offline mode pauses most of the app at once; the page says so, not every row.
    val line = remember(status, id) { status?.takeUnless { it.isOffline }?.line(id) }
    var shown by remember { mutableStateOf(line) }
    if (line != null) shown = line
    AnimatedVisibility(
        visible = line != null,
        modifier = modifier,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial(), expandFrom = Alignment.Top),
        exit = fadeOut(motion.effects()) + shrinkVertically(motion.spatial(), shrinkTowards = Alignment.Top),
    ) {
        shown?.let { text ->
            FeatureLineContent(text = text, paused = status is FeatureStatus.Paused) {
                haptic.quickClick()
                val destination = text.destination
                if (destination != null) health.open(destination) else health.fix(id)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FeatureLineContent(text: FeatureLineText, modifier: Modifier = Modifier, paused: Boolean = false, onAction: () -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            if (paused) Icons.Rounded.Pause else Icons.Rounded.PriorityHigh,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = text.sentence,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        FilledTonalButton(onClick = onAction, shapes = ButtonDefaults.shapes()) { Text(text.action) }
    }
}

private val FeatureStatus.isOffline: Boolean
    get() = this is FeatureStatus.Paused && by == FeatureId.OFFLINE_MODE
