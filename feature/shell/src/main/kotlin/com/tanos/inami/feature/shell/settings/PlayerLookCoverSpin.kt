package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.COVER_TURNS_PER_MINUTE_RANGE
import com.tanos.inami.model.CoverShapeLimit
import com.tanos.inami.model.CoverSpin
import com.tanos.inami.model.CoverSpinDirection
import com.tanos.inami.model.CoverSpinOnPause
import com.tanos.inami.model.CoverSpinPart
import com.tanos.inami.model.ExpressiveShape
import com.tanos.inami.model.PlayerCoverShape
import com.tanos.inami.model.PlayerCoverStyle
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.coverShapeLimit
import com.tanos.inami.model.turningPart

internal fun PlayerLookSnapshot.withCoverSpin(change: (CoverSpin) -> CoverSpin): PlayerLookSnapshot =
    copy(playerStyle = playerStyle.copy(coverSpin = change(playerStyle.coverSpin)))

/** Gives a round cover an outline whose turning can be seen, and lets it turn. */
private fun PlayerLookSnapshot.withoutRoundCover(): PlayerLookSnapshot = copy(
    playerStyle = if (playerStyle.isExpressive) {
        playerStyle.copy(expressive = playerStyle.expressive.copy(shape = ExpressiveShape.COOKIE))
    } else {
        playerStyle.copy(coverShape = PlayerCoverShape.ROUNDED)
    },
).withCoverSpin { it.copy(part = CoverSpinPart.SHAPE) }

/** An edge-to-edge cover is part of the page and stands still; the expressive looks never have one. */
internal val PlayerLookSnapshot.coverCanTurn: Boolean
    get() = playerStyle.isExpressive || playerStyle.coverStyle == PlayerCoverStyle.CARD

@Composable
internal fun CoverSpinGroup(editor: LookEditor) {
    val spin = editor.look.playerStyle.coverSpin
    val defaults = PlayerLookDefaults.playerStyle.coverSpin
    val canTurn = editor.look.coverCanTurn
    val reset: ((CoverSpin) -> CoverSpin) -> () -> Unit = { change -> { editor.commit { it.withCoverSpin(change) } } }
    LookGroup {
        LookSwitch(
            title = stringResource(R.string.settings_rotate_cover),
            supporting = stringResource(
                if (InamiMotion.current.decorative) R.string.settings_rotate_cover_hint else R.string.settings_rotate_cover_needs_motion,
            ),
            checked = spin.enabled && canTurn,
            onCheckedChange = { on -> editor.commit { it.withCoverSpin { spin -> spin.copy(enabled = on) } } },
            enabled = canTurn,
            disabledReason = if (canTurn) null else stringResource(R.string.settings_rotate_cover_needs_card),
            disabledFix = if (canTurn) {
                null
            } else {
                LookFix(stringResource(R.string.settings_use_a_card_cover)) {
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(coverStyle = PlayerCoverStyle.CARD)) }
                }
            },
            modified = spin.enabled != defaults.enabled,
            onReset = reset { it.copy(enabled = defaults.enabled) },
        )
        LookReveal(spin.enabled && canTurn) {
            val limit = editor.look.playerStyle.coverShapeLimit
            LookChoice(
                title = stringResource(R.string.settings_rotation_part),
                options = CoverSpinPart.entries,
                selected = editor.look.playerStyle.turningPart,
                label = { if (it == CoverSpinPart.COVER) "Cover" else "Shape" },
                onSelect = { value -> editor.commit { it.withCoverSpin { spin -> spin.copy(part = value) } } },
                supporting = when {
                    limit != null -> null
                    spin.part == CoverSpinPart.SHAPE -> stringResource(R.string.settings_rotation_part_shape_hint)
                    else -> stringResource(R.string.settings_rotation_part_cover_hint)
                },
                disabledReason = when (limit) {
                    CoverShapeLimit.ROUND -> stringResource(R.string.settings_rotation_part_round)
                    CoverShapeLimit.TALL -> stringResource(R.string.settings_rotation_part_tall)
                    null -> null
                },
                disabledFix = if (limit != CoverShapeLimit.ROUND) {
                    null
                } else {
                    LookFix(stringResource(R.string.settings_rotation_part_other_shape)) { editor.commit { it.withoutRoundCover() } }
                },
                modified = spin.part != defaults.part,
                onReset = reset { it.copy(part = defaults.part) },
            )
            LookSlider(
                title = stringResource(R.string.settings_rotation_speed),
                value = spin.turnsPerMinute,
                range = COVER_TURNS_PER_MINUTE_RANGE,
                defaultValue = defaults.turnsPerMinute,
                valueLabel = { "$it a minute" },
                onPreview = { v -> editor.draft { it.withCoverSpin { spin -> spin.copy(turnsPerMinute = v) } } },
                onCommit = { v -> editor.commit { it.withCoverSpin { spin -> spin.copy(turnsPerMinute = v) } } },
            )
            LookChoice(
                title = stringResource(R.string.settings_rotation_when_paused),
                options = CoverSpinOnPause.entries,
                selected = spin.onPause,
                label = {
                    when (it) {
                        CoverSpinOnPause.STOP -> "Stop"
                        CoverSpinOnPause.STRAIGHTEN -> "Straighten"
                        CoverSpinOnPause.KEEP_TURNING -> "Keep going"
                    }
                },
                onSelect = { value -> editor.commit { it.withCoverSpin { spin -> spin.copy(onPause = value) } } },
                modified = spin.onPause != defaults.onPause,
                onReset = reset { it.copy(onPause = defaults.onPause) },
            )
            LookChoice(
                title = stringResource(R.string.settings_rotation_direction),
                options = CoverSpinDirection.entries,
                selected = spin.direction,
                label = { if (it == CoverSpinDirection.CLOCKWISE) "Clockwise" else "Counterclockwise" },
                onSelect = { value -> editor.commit { it.withCoverSpin { spin -> spin.copy(direction = value) } } },
                modified = spin.direction != defaults.direction,
                onReset = reset { it.copy(direction = defaults.direction) },
            )
        }
    }
}
