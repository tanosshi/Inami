package com.tanos.inami.feature.streaming.download

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.designsystem.theme.buttonShapesFor
import com.tanos.inami.designsystem.theme.cardShape

internal enum class HeroPhase(val icon: ImageVector, val actionLabel: String, val actionIcon: ImageVector) {
    RUNNING(Icons.Rounded.Download, "Pause all", Icons.Rounded.Pause),
    WAITING_FOR_WIFI(Icons.Rounded.WifiOff, "Download now", Icons.Rounded.SignalCellularAlt),
    PAUSED(Icons.Rounded.Pause, "Resume all", Icons.Rounded.PlayArrow),
}

internal data class HeroState(
    val phase: HeroPhase,
    val title: String,
    val detail: String,
    val progress: Float,
)

/** Null when nothing is left to do; the page then starts with its lists. */
internal fun heroState(counts: DownloadCounts, batchSize: Int): HeroState? = when {
    counts.allWaitForWifi -> HeroState(
        phase = HeroPhase.WAITING_FOR_WIFI,
        title = "Waiting for Wi-Fi",
        detail = "${songs(counts.active)} left. Download now uses mobile data.",
        progress = 0f,
    )
    counts.active > 0 -> HeroState(
        phase = HeroPhase.RUNNING,
        title = "${songs(counts.active)} left",
        detail = when {
            counts.bytesPerSecond > 0L -> "${formatBytes(counts.bytesPerSecond)}/s"
            counts.running > 0 -> "Getting ready"
            else -> "Waiting to start"
        },
        progress = batchProgress(counts, batchSize),
    )
    counts.paused > 0 -> HeroState(
        phase = HeroPhase.PAUSED,
        title = "${songs(counts.paused)} paused",
        detail = "Resume whenever you like.",
        progress = 0f,
    )
    else -> null
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadsHero(
    state: HeroState,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onCancelAll: () -> Unit,
    onUseMobileData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val scheme = MaterialTheme.colorScheme
    val running = state.phase == HeroPhase.RUNNING
    val container by animateColorAsState(
        if (running) scheme.primaryContainer else scheme.surfaceContainerHigh, motion.effects(), label = "heroContainer",
    )
    val content by animateColorAsState(
        if (running) scheme.onPrimaryContainer else scheme.onSurface, motion.effects(), label = "heroContent",
    )
    Surface(
        shape = cardShape(topStart = 48.dp, topEnd = 48.dp, bottomEnd = 48.dp, bottomStart = 12.dp),
        color = container,
        contentColor = content,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(24.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                // The card's 48dp corner minus its 24dp padding.
                Surface(shape = cardShape(24.dp), color = scheme.primary, contentColor = scheme.onPrimary) {
                    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = state.phase.icon,
                            transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                            label = "heroIcon",
                        ) { Icon(it, contentDescription = null, modifier = Modifier.size(28.dp)) }
                    }
                }
                Column(Modifier.weight(1f)) {
                    // Only the title is announced; the speed below changes every second.
                    Text(
                        state.title,
                        style = MaterialTheme.typography.headlineMediumEmphasized.tabularFigures(),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    Text(state.detail, style = MaterialTheme.typography.bodyMedium.tabularFigures())
                }
            }
            AnimatedVisibility(
                visible = running,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                val progress by animateFloatAsState(state.progress, motion.effects(), label = "heroProgress")
                Column {
                    Spacer(Modifier.height(20.dp))
                    if (state.progress <= 0f) {
                        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val height = ButtonDefaults.MediumContainerHeight
                Button(
                    onClick = {
                        haptic.quickClick()
                        when (state.phase) {
                            HeroPhase.RUNNING -> onPauseAll()
                            HeroPhase.WAITING_FOR_WIFI -> onUseMobileData()
                            HeroPhase.PAUSED -> onResumeAll()
                        }
                    },
                    shapes = buttonShapesFor(height),
                    contentPadding = ButtonDefaults.contentPaddingFor(height),
                    modifier = Modifier.weight(1f).height(height),
                ) {
                    AnimatedContent(
                        targetState = state.phase,
                        transitionSpec = { fadeIn(motion.effects()) togetherWith fadeOut(motion.fastEffects()) },
                        label = "heroAction",
                    ) { shown ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(shown.actionIcon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                            Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                            Text(shown.actionLabel, style = ButtonDefaults.textStyleFor(height), maxLines = 1)
                        }
                    }
                }
                TextButton(
                    onClick = { haptic.quickClick(); onCancelAll() },
                    shapes = buttonShapesFor(height),
                    colors = ButtonDefaults.textButtonColors(contentColor = content),
                    contentPadding = ButtonDefaults.contentPaddingFor(height),
                    modifier = Modifier.height(height),
                ) {
                    Text("Stop all", style = ButtonDefaults.textStyleFor(height), maxLines = 1)
                }
            }
        }
    }
}
