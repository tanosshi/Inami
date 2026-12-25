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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.BudSide
import com.tanos.inami.playback.headgesture.FitSource
import com.tanos.inami.playback.headgesture.HeadSync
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
        BudSide.LEFT -> stringResource(R.string.head_left_bud)
        BudSide.RIGHT -> stringResource(R.string.head_right_bud)
        null -> "buds"
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = cardShapes.extraLarge,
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
                                FitSource.SYNCED -> stringResource(R.string.head_in_sync_with_your_head)
                                FitSource.MIRRORED, FitSource.UNSURE -> stringResource(R.string.head_sync_your, budName)
                                FitSource.DEFAULT -> stringResource(R.string.head_sync_your_head)
                            },
                            style = MaterialTheme.typography.headlineSmallEmphasized,
                        )
                        Text(
                            when (fit.source) {
                                FitSource.SYNCED -> if (fit.side != null) {
                                    stringResource(R.string.head_your_is_sending_head_data_and_is, budName)
                                } else {
                                    stringResource(R.string.head_if_your_buds_sit_differently_a_quick)
                                }
                                FitSource.MIRRORED ->
                                    stringResource(R.string.head_your_buds_switched_the_sends_head_data, budName)
                                FitSource.UNSURE ->
                                    stringResource(R.string.head_your_buds_take_turns_sending_head_data, budName)
                                FitSource.DEFAULT ->
                                    stringResource(R.string.head_look_straight_ahead_then_nod_once_it)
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
                            Text(if (synced) stringResource(R.string.head_re_sync) else stringResource(R.string.head_sync_now), modifier = Modifier.padding(start = 8.dp))
                        }
                        if (!live) {
                            Text(
                                stringResource(R.string.head_available_once_head_tracking_is_live),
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
                                Text(stringResource(R.string.head_got_it_were_in_sync), style = MaterialTheme.typography.headlineSmallEmphasized)
                                Text(stringResource(R.string.head_your_fit_is_saved_ill_tell_you), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        TextButton(onClick = { haptic.quickClick(); onDismissDone() }, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.head_nice))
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
                if (settling != null) stringResource(R.string.head_look_straight_ahead_freeze_for_a_sec) else stringResource(R.string.head_now_nod_once),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Text(
                when (state.rejection) {
                    HeadSync.Rejection.NOT_A_NOD -> stringResource(R.string.head_that_looked_like_a_turn_nod_your)
                    HeadSync.Rejection.HELD_TOO_LONG -> stringResource(R.string.head_little_quicker_down_and_straight_back_up)
                    HeadSync.Rejection.TOO_SMALL -> stringResource(R.string.head_a_bit_shy_go_a_little_further)
                    null -> if (settling != null) stringResource(R.string.head_hold_still_until_the_ring_fills) else stringResource(R.string.head_chin_down_then_straight_back_up)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    TextButton(onClick = { haptic.quickClick(); onCancel() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.shell_cancel)) }
}
