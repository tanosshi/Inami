package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tanos.inami.data.EnrichmentRunState
import com.tanos.inami.data.EnrichmentStatus
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.model.CustomProviderCategory

private data class HeroText(val label: String, val detail: String)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EnrichmentHero(
    state: EnrichmentProgressUiState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRun: () -> Unit,
    onRetryFailed: () -> Unit,
    onDismiss: () -> Unit,
    onCustomize: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val status = state.status
    val run = state.run
    val scope = state.scope
    val warningCount = maxOf(
        run?.warningCount ?: 0,
        when (status) {
            is EnrichmentStatus.Processing -> status.failedCategories
            is EnrichmentStatus.Failed -> status.failedCount
            is EnrichmentStatus.Completed -> status.failed
            else -> 0
        },
    )
    val completedWithWarnings = run?.state == EnrichmentRunState.COMPLETED_WITH_WARNINGS ||
        (status is EnrichmentStatus.Completed && warningCount > 0)
    val failedOrStopped = run?.state in setOf(EnrichmentRunState.FAILED, EnrichmentRunState.CANCELLED) ||
        status is EnrichmentStatus.Failed
    val paused = status is EnrichmentStatus.Paused
    val needsAttention = scope == EnrichmentScope.IDLE && (completedWithWarnings || failedOrStopped || paused)
    val single = (status as? EnrichmentStatus.Processing)?.takeIf { scope == EnrichmentScope.SINGLE }

    val text = when {
        single != null -> HeroText("Enriching one song", single.song.title)
        scope == EnrichmentScope.BATCH && status is EnrichmentStatus.Waiting -> HeroText(status.reason, "Resumes on its own")
        scope == EnrichmentScope.BATCH -> HeroText("Enriching", "Keeps going in the background")
        completedWithWarnings -> HeroText("Done with warnings", "${state.runCompleted} looked up · $warningCount details missing")
        failedOrStopped -> HeroText("Stopped", (status as? EnrichmentStatus.Failed)?.message ?: "Enrichment was stopped")
        paused -> HeroText("Paused", "Your place is kept")
        state.backlogCount == 0 && state.enrichedCount > 0 -> HeroText("All caught up", "${state.enrichedCount} songs enriched")
        state.backlogCount == 0 -> HeroText("Nothing to enrich", "Add music to your library first")
        else -> HeroText("${state.backlogCount} songs to enrich", "${state.enrichedCount} already have their details")
    }

    val heroColor by animateColorAsState(
        targetValue = when {
            needsAttention -> MaterialTheme.colorScheme.errorContainer
            scope == EnrichmentScope.IDLE && state.backlogCount == 0 -> MaterialTheme.colorScheme.secondaryContainer
            scope == EnrichmentScope.SINGLE -> MaterialTheme.colorScheme.tertiaryContainer
            else -> MaterialTheme.colorScheme.primaryContainer
        },
        animationSpec = motion.effects(),
        label = "enrichmentHeroColor",
    )
    val onHero = when {
        needsAttention -> MaterialTheme.colorScheme.onErrorContainer
        scope == EnrichmentScope.IDLE && state.backlogCount == 0 -> MaterialTheme.colorScheme.onSecondaryContainer
        scope == EnrichmentScope.SINGLE -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .animateContentSize(animationSpec = motion.spatial()),
        shape = MaterialTheme.shapes.extraLarge,
        color = heroColor,
        contentColor = onHero,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                HeroBadge(scope = scope, attention = needsAttention, caughtUp = scope == EnrichmentScope.IDLE && state.backlogCount == 0)
                AnimatedContent(
                    targetState = text,
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        (fadeIn(motion.effects()) + slideInVertically(motion.spatial()) { it / 5 }) togetherWith
                            (fadeOut(motion.fastEffects()) + slideOutVertically(motion.spatial()) { -it / 5 })
                    },
                    label = "enrichmentHeroText",
                ) { shown ->
                    Column {
                        Text(shown.label, style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            shown.detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = onHero.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = scope != EnrichmentScope.IDLE,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                RunProgress(state = state, single = single != null, color = onHero)
            }

            AnimatedContent(
                targetState = HeroControls(scope, needsAttention, paused || failedOrStopped, state.backlogCount > 0),
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = {
                    (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.96f)) togetherWith
                        (fadeOut(motion.fastEffects()) + scaleOut(motion.spatial(), targetScale = 0.98f))
                },
                label = "enrichmentHeroControls",
            ) { controls ->
                when {
                    controls.scope == EnrichmentScope.BATCH -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { haptic.quickClick(); onPause() },
                            modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text("Pause")
                        }
                        StopRunButton(onStop)
                    }
                    controls.scope == EnrichmentScope.SINGLE -> Unit
                    controls.canResume -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { haptic.quickClick(); onResume() },
                            modifier = Modifier.weight(1f),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text(if (paused) "Resume" else "Go on")
                        }
                        StopRunButton(onStop)
                    }
                    controls.attention -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { haptic.quickClick(); onRetryFailed() }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                            Text("Try again")
                        }
                        TextButton(onClick = { haptic.quickClick(); onDismiss() }, shapes = ButtonDefaults.shapes()) {
                            Text("Dismiss")
                        }
                    }
                    controls.hasBacklog -> Button(
                        onClick = { haptic.quickClick(); onRun() },
                        enabled = state.canRun,
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text(if (state.canRun) "Enrich ${state.backlogCount} songs" else "Pick something to fill in")
                    }
                    else -> FilledTonalButton(
                        onClick = { haptic.quickClick(); onCustomize() },
                        modifier = Modifier.fillMaxWidth(),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Enricher sources")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StopRunButton(onStop: () -> Unit) {
    val haptic = LocalHapticController.current
    TextButton(onClick = { haptic.quickClick(); onStop() }, shapes = ButtonDefaults.shapes()) {
        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text("Stop")
    }
}

private data class HeroControls(val scope: EnrichmentScope, val attention: Boolean, val canResume: Boolean, val hasBacklog: Boolean)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeroBadge(scope: EnrichmentScope, attention: Boolean, caughtUp: Boolean) {
    val shape = when {
        attention -> MaterialShapes.Burst
        caughtUp -> MaterialShapes.Cookie9Sided
        scope == EnrichmentScope.SINGLE -> MaterialShapes.Pill
        else -> MaterialShapes.SoftBurst
    }.toShape()
    Box(
        modifier = Modifier.size(52.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), shape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            scope != EnrichmentScope.IDLE -> LoadingIndicator(Modifier.size(32.dp))
            attention -> Icon(Icons.Filled.ErrorOutline, contentDescription = null)
            caughtUp -> Icon(Icons.Filled.DoneAll, contentDescription = null)
            else -> Icon(Icons.Filled.AutoAwesome, contentDescription = null)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RunProgress(state: EnrichmentProgressUiState, single: Boolean, color: androidx.compose.ui.graphics.Color) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (single) {
            val step = (state.status as? EnrichmentStatus.Processing)?.step.orEmpty()
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(step, style = MaterialTheme.typography.labelLarge, color = color.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            val total = state.runTotal
            val completed = state.runCompleted.coerceAtMost(total.coerceAtLeast(0))
            val progress by animateFloatAsState(
                targetValue = if (total > 0) completed.toFloat() / total else 0f,
                animationSpec = InamiMotion.current.slowEffects(),
                label = "enrichmentRunProgress",
            )
            if (total > 0) {
                LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    if (total > 0) "${(progress * 100).toInt()}%" else "Starting",
                    style = MaterialTheme.typography.labelLarge.tabularFigures(),
                )
                if (total > 0) {
                    Text("$completed of $total songs", style = MaterialTheme.typography.labelLarge.tabularFigures())
                }
            }
        }
    }
}

/** Kinds left out here only skip runs started from this screen; enricher settings stay as they are. */
@Composable
internal fun KindPicker(
    state: EnrichmentProgressUiState,
    onToggle: (CustomProviderCategory, Boolean) -> Unit,
    onCustomize: () -> Unit,
) {
    val haptic = LocalHapticController.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.kinds.forEach { kind ->
                val selected = kind.included && kind.enabledInSettings
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (kind.enabledInSettings) {
                            haptic.toggleSwitch()
                            onToggle(kind.kind, !kind.included)
                        } else {
                            haptic.quickClick()
                            onCustomize()
                        }
                    },
                    label = { Text(kind.title) },
                    leadingIcon = if (selected) {
                        { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else {
                        null
                    },
                )
            }
        }
        if (state.kinds.any { !it.enabledInSettings }) {
            Text(
                "Kinds without a source open Enricher sources",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}
