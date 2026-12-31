package com.tanos.inami.feature.shell.settings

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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiChoiceRow
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.RevealColumn
import com.tanos.inami.designsystem.component.SegmentedListDefaults
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.LastFmAccessState
import com.tanos.inami.model.LastFmKeyPlacement
import com.tanos.inami.model.LastFmKeySlot

/** The key that goes away when a new one is saved with [placement], or null when both stay. */
internal fun LastFmAccessState.replacedKey(placement: LastFmKeyPlacement): LastFmKeySlot? = when {
    placement == LastFmKeyPlacement.REPLACE -> LastFmKeySlot.MAIN
    hasAddedKey -> LastFmKeySlot.ADDED
    else -> null
}

/** What a new key does to the one that is there: join it, or take its place. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun KeyPlacementChoice(
    access: LastFmAccessState,
    placement: LastFmKeyPlacement,
    hasSecret: Boolean,
    enabled: Boolean,
    onPick: (LastFmKeyPlacement) -> Unit,
    onStartAdapting: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val pick: (LastFmKeyPlacement) -> Unit = {
        if (it != placement) {
            haptic.quickClick()
            onPick(it)
        }
    }
    RevealColumn(Modifier.fillMaxWidth(), spacing = 8.dp) {
        Text(
            stringResource(R.string.settings_what_should_this_key_do),
            style = MaterialTheme.typography.titleMediumEmphasized,
            modifier = Modifier.semantics { heading() },
        )
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(SegmentedListDefaults.Gap)) {
            InamiChoiceRow(
                index = 0,
                count = 2,
                title = stringResource(if (access.hasAddedKey) R.string.settings_replace_the_added_key else R.string.settings_add_it_as_a_second_key),
                detail = access.addedKeyHint?.let { stringResource(R.string.settings_takes_the_place_of_the_key_ending_in, it) }
                    ?: stringResource(R.string.settings_adapt_picks_the_best_key),
                selected = placement == LastFmKeyPlacement.ADD,
                enabled = enabled,
                onClick = { pick(LastFmKeyPlacement.ADD) },
            )
            InamiChoiceRow(
                index = 1,
                count = 2,
                title = stringResource(if (access.usingOwnKey) R.string.settings_replace_your_key else R.string.settings_replace_inamis_key),
                detail = when {
                    !hasSecret -> stringResource(R.string.settings_the_main_key_needs_its_secret)
                    access.usingOwnKey -> stringResource(R.string.settings_takes_the_place_of_the_key_ending_in, access.ownKeyHint.orEmpty())
                    else -> stringResource(R.string.settings_you_can_go_back_to_inamis_key)
                },
                selected = placement == LastFmKeyPlacement.REPLACE,
                enabled = enabled && hasSecret,
                onClick = { pick(LastFmKeyPlacement.REPLACE) },
            )
        }
        AnimatedVisibility(
            visible = placement == LastFmKeyPlacement.ADD && !access.adapting,
            enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
            exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
        ) { AdaptingIsOff(onStartAdapting) }
    }
}

@Composable
internal fun MainKeyJob(access: LastFmAccessState) {
    val motion = InamiMotion.current
    AnimatedVisibility(
        visible = access.hasAddedKey,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        Text(
            stringResource(access.job(LastFmKeySlot.MAIN)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The second key on the key card: what it does right now, and what would make it do more. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AddedKeySection(
    access: LastFmAccessState,
    signedIn: Boolean,
    onRemove: () -> Unit,
    onStartAdapting: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val motion = InamiMotion.current
    val colors = MaterialTheme.colorScheme
    val hint = rememberLastShown(access.addedKeyHint)
    AnimatedVisibility(
        visible = access.hasAddedKey,
        enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
    ) {
        RevealColumn(Modifier.fillMaxWidth(), spacing = 8.dp) {
            val inUse = access.readKey == LastFmKeySlot.ADDED || access.signInKey == LastFmKeySlot.ADDED
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                MorphingShapeBadge(
                    from = MaterialShapes.Circle,
                    to = MaterialShapes.Clover4Leaf,
                    morphed = inUse,
                    color = if (inUse) colors.tertiary else colors.surfaceContainerHighest,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        Icons.Rounded.Key,
                        contentDescription = null,
                        tint = if (inUse) colors.onTertiary else colors.onSurfaceVariant,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_added_key), style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        stringResource(R.string.settings_ends_in, hint.orEmpty()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                    )
                    val refused = access.addedKeyProblem != null
                    Text(
                        stringResource(if (refused) R.string.settings_last_fm_doesnt_accept_this_key else access.job(LastFmKeySlot.ADDED)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (refused) colors.error else colors.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        haptic.quickClick()
                        onRemove()
                    },
                    shapes = IconButtonDefaults.shapes(),
                ) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.settings_remove_added_key)) }
            }
            val note = when {
                !signedIn -> null
                access.signInKey == LastFmKeySlot.ADDED -> R.string.settings_removing_the_added_key_signs_you_out
                access.lovesRefused && access.addedKeyReadsOnly && access.readKey == LastFmKeySlot.ADDED && !access.scrobblesOnly ->
                    R.string.settings_add_the_secret_to_love_songs
                access.lovesRefused && !access.scrobblesOnly -> R.string.settings_sign_in_again_to_love_songs
                else -> null
            }
            val shownNote = rememberLastShown(note)
            AnimatedVisibility(
                visible = note != null,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) {
                shownNote?.let {
                    Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
            AnimatedVisibility(
                visible = !access.adapting,
                enter = fadeIn(motion.effects()) + expandVertically(motion.spatial()),
                exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.spatial()),
            ) { AdaptingIsOff(onStartAdapting) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AdaptingIsOff(onStart: () -> Unit) {
    val haptic = LocalHapticController.current
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.settings_adapt_is_off_so_the_added_key_waits),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(
            onClick = {
                haptic.quickClick()
                onStart()
            },
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.settings_turn_adapt_on)) }
    }
}

private fun LastFmAccessState.job(slot: LastFmKeySlot): Int {
    val signsIn = signInKey == slot
    val reads = readKey == slot && !scrobblesOnly
    return when {
        signsIn && reads -> R.string.settings_key_does_everything
        signsIn -> R.string.settings_key_signs_in_and_sends_plays
        reads -> R.string.settings_key_loads_stats
        slot == LastFmKeySlot.ADDED && addedKeyReadsOnly && scrobblesOnly -> R.string.settings_key_needs_pro_or_secret
        else -> R.string.settings_key_is_a_spare
    }
}
