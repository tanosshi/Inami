package com.tanos.inami.feature.shell.headgestures

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.BudSide
import com.tanos.inami.playback.headgesture.HeadSync
import com.tanos.inami.playback.headgesture.FitSource
import com.tanos.inami.playback.headgesture.ResolvedFit

/**
 * "Look straight ahead… now nod once." Teaches Inami where forward and up are for this fit, so the
 * avatar moves like the user and recorded gestures survive re-seating the buds.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HeadSyncCard(
    sync: SyncUi,
    fit: ResolvedFit,
    live: Boolean,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onDismissDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val colors = MaterialTheme.colorScheme
    val synced = fit.synced
    val budName = when (fit.side) {
        BudSide.LEFT -> "left bud"
        BudSide.RIGHT -> "right bud"
        null -> "buds"
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = if (sync is SyncUi.Done) colors.tertiaryContainer else colors.secondaryContainer,
    ) {
        AnimatedContent(
            targetState = sync,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.94f)) togetherWith fadeOut(motion.fastEffects())
            },
            label = "headSyncCard",
        ) { state ->
            Column(
                Modifier.padding(20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (state) {
                    SyncUi.Inactive -> {
                        Text(
                            when (fit.source) {
                                FitSource.SYNCED -> "In sync with your head"
                                FitSource.MIRRORED, FitSource.UNSURE -> "Sync your $budName"
                                FitSource.DEFAULT -> "Sync your head"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            when (fit.source) {
                                FitSource.SYNCED -> if (fit.side != null) {
                                    "Your $budName is sending head data and is synced. If it sits differently, a quick re-sync puts the avatar back in line."
                                } else {
                                    "If your buds sit differently, a quick re-sync puts the avatar back in line."
                                }
                                FitSource.MIRRORED ->
                                    "Your buds switched: the $budName sends head data now and sits mirrored to the one you synced. I'm estimating it; nod once so I learn it exactly."
                                FitSource.UNSURE ->
                                    "Your buds take turns sending head data. Nod once on your $budName so I keep a fit for each bud."
                                FitSource.DEFAULT ->
                                    "Look straight ahead, then nod once. It takes a few seconds and teaches me which way is forward."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = {
                                haptic.quickClick()
                                onStart()
                            },
                            enabled = live,
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Filled.SwapVert, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Text(if (synced) "Re-sync" else "Sync now", modifier = Modifier.padding(start = 8.dp))
                        }
                        if (!live) {
                            Text(
                                "Available once head tracking is live.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSecondaryContainer.copy(alpha = 0.75f),
                            )
                        }
                    }
                    is SyncUi.Active -> ActiveSync(state, onCancel)
                    SyncUi.Done -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(56.dp).background(colors.tertiary, MaterialShapes.Sunny.toShape()),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = colors.onTertiary)
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Got it, we're in sync.", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                                Text("Your fit is saved. I'll tell you if it changes.", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        TextButton(onClick = { haptic.quickClick(); onDismissDone() }, shapes = ButtonDefaults.shapes()) {
                            Text("Nice")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActiveSync(state: SyncUi.Active, onCancel: () -> Unit) {
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    val phase = state.phase
    val settling = phase as? HeadSync.Phase.Settling
    val stillness by animateFloatAsState(settling?.progress ?: 1f, motion.fastSpatial(), label = "syncStillness")
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularWavyProgressIndicator(progress = { stillness }, modifier = Modifier.size(56.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (settling != null) "Look straight ahead… freeze for a sec." else "Now nod once.",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                when (state.rejection) {
                    HeadSync.Rejection.NOT_A_NOD -> "That looked like a turn. Nod your chin down and back up."
                    HeadSync.Rejection.HELD_TOO_LONG -> "Little quicker. Down and straight back up."
                    HeadSync.Rejection.TOO_SMALL -> "A bit shy, go a little further."
                    null -> if (settling != null) "Hold still until the ring fills." else "Chin down, then straight back up."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    TextButton(onClick = { haptic.quickClick(); onCancel() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
}
