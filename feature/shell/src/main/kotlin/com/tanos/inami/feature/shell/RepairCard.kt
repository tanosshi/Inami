package com.tanos.inami.feature.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.shell.activity.label
import com.tanos.inami.network.StreamingRepairState
import com.tanos.inami.network.StreamingRepairStep

/**
 * Shows that Inami is already working on the failure this sheet explains. It stays after a repair that found nothing,
 * so the wait doesn't end without an answer; a repair that worked plays the song and closes the sheet.
 */
@Composable
internal fun RepairCard(repair: StreamingRepairState) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val running = repair.step.running
    var watched by rememberSaveable { mutableStateOf(false) }
    val ended = watched && repair.step == StreamingRepairStep.FAILED
    LaunchedEffect(running, ended) {
        if (running) watched = true
        if (ended) haptic.elasticBounce()
    }
    AnimatedVisibility(
        visible = running || ended,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.fastSpatial()),
    ) {
        RepairCardContent(repair, running)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RepairCardContent(repair: StreamingRepairState, running: Boolean) {
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(if (running) colors.tertiaryContainer else colors.surfaceContainerHigh, motion.effects(), label = "repairContainer")
    val content by animateColorAsState(if (running) colors.onTertiaryContainer else colors.onSurface, motion.effects(), label = "repairContent")
    val badge by animateColorAsState(if (running) colors.tertiary else colors.surfaceContainerHighest, motion.effects(), label = "repairBadge")
    val onBadge by animateColorAsState(if (running) colors.onTertiary else colors.onSurfaceVariant, motion.effects(), label = "repairOnBadge")
    Surface(shape = cardShape(28.dp), color = container, contentColor = content, modifier = Modifier.fillMaxWidth()) {
        RevealColumn(Modifier.padding(16.dp), spacing = 12.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                MorphingShapeBadge(
                    from = MaterialShapes.Cookie9Sided,
                    to = MaterialShapes.Square,
                    morphed = !running,
                    color = badge,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(if (running) Icons.Rounded.Healing else Icons.Rounded.Schedule, contentDescription = null, tint = onBadge)
                }
                Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(
                        if (running) "Repairing YouTube" else "YouTube still won't play",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                    )
                    AnimatedContent(repair.message ?: repair.step.label(), transitionSpec = motion.crossfade(), label = "repairStep") { step ->
                        Text(step, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            AnimatedVisibility(
                visible = running,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.fastSpatial()),
            ) {
                RepairProgress(repair.progress)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RepairProgress(target: Float?) {
    val colors = MaterialTheme.colorScheme
    // Padded, because RevealColumn takes a child shorter than its gap for one that is closing.
    val modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    val track = colors.onTertiaryContainer.copy(alpha = 0.24f)
    if (target == null) {
        LinearWavyProgressIndicator(modifier = modifier, color = colors.onTertiaryContainer, trackColor = track)
    } else {
        val progress by animateFloatAsState(target, InamiMotion.current.slowEffects(), label = "repairProgress")
        LinearWavyProgressIndicator(progress = { progress }, modifier = modifier, color = colors.onTertiaryContainer, trackColor = track)
    }
}
