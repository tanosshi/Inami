package com.tanos.inami.feature.shell.settings

import androidx.compose.ui.res.stringResource
import com.tanos.inami.designsystem.health.LocalFeatureHealth
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.FeatureId
import com.tanos.inami.data.toggle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.ClassicPlayerColors
import com.tanos.inami.model.ClassicPlayerControls
import com.tanos.inami.model.ClassicTrackButton
import com.tanos.inami.model.PlayerLookSnapshot
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.UiPreset

@Composable
internal fun VendorOptionsSection(editor: LookEditor, onOpenProgressStyles: () -> Unit) {
    val look = editor.look
    val vendor = look.uiPreset
    val health = LocalFeatureHealth.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.settings_has_its_own_layout_material_poster_and, vendor.optionsName()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (vendor == UiPreset.CLASSIC) {
            ClassicOptions(editor)
        }
        LookGroup {
            vendor.vendorToggles().forEach { toggle ->
                LookSwitch(
                    title = toggle.title,
                    supporting = null,
                    checked = look.isToggleOn(toggle),
                    onCheckedChange = { on ->
                        health.toggle(FeatureId.COMMENTS.takeIf { toggle == VendorPlayerToggle.COMMENTS }, on) {
                            editor.commit { it.withToggle(toggle, on) }
                        }
                    },
                )
            }
            LookSwitch(
                title = stringResource(R.string.settings_drag_handle),
                supporting = DragHandleHint,
                checked = look.playerShowDragHandle,
                onCheckedChange = { on -> editor.commit { it.copy(playerShowDragHandle = on) } },
            )
        }
        LookGroup {
            LookLink(
                title = stringResource(R.string.settings_seek_bar_style),
                value = look.progressBarStyle.displayName(),
                buttonLabel = stringResource(R.string.settings_browse),
                onClick = onOpenProgressStyles,
            )
            if (vendor.hasAnimationSpeed()) {
                LookChoice(
                    title = stringResource(R.string.settings_animation_speed),
                    options = AnimationSpeed.entries,
                    selected = look.vendorAnimationSpeed,
                    label = {
                        when (it) {
                            AnimationSpeed.NONE -> "Off"
                            AnimationSpeed.FAST -> "Fast"
                            AnimationSpeed.SLOW -> "Slow"
                        }
                    },
                    onSelect = { speed -> editor.commit { it.copy(vendorAnimationSpeed = speed) } },
                    supporting = stringResource(R.string.settings_how_song_changes_cross_fade_in_this),
                )
            }
            if (vendor == UiPreset.DISCOD) {
                LookSwitch(
                    title = stringResource(R.string.settings_shrink_cover_while_paused),
                    supporting = stringResource(R.string.settings_smaller_artwork_while_paused),
                    checked = look.discodShrinkCoverOnPause,
                    onCheckedChange = { on -> editor.commit { it.copy(discodShrinkCoverOnPause = on) } },
                )
            }
        }
    }
}

@Composable
private fun ClassicOptions(editor: LookEditor) {
    val look = editor.look
    val classic = look.classicPlayerStyle
    val wavy = look.progressBarStyle == ProgressBarStyle.WAVY
    LookGroup {
        LookChoice(
            title = stringResource(R.string.settings_colours),
            options = ClassicPlayerColors.entries,
            selected = classic.colors,
            label = ClassicPlayerColors::label,
            onSelect = { colours -> editor.commit { it.copy(classicPlayerStyle = it.classicPlayerStyle.copy(colors = colours)) } },
            supporting = stringResource(R.string.settings_album_blurs_the_cover_behind_the_player),
        )
        LookChoice(
            title = stringResource(R.string.settings_controls),
            options = ClassicPlayerControls.entries,
            selected = classic.controls,
            label = ClassicPlayerControls::label,
            onSelect = { controls -> editor.commit { it.copy(classicPlayerStyle = it.classicPlayerStyle.copy(controls = controls)) } },
            supporting = stringResource(R.string.settings_grouped_pairs_shuffle_and_repeat_with),
        )
        LookChoice(
            title = stringResource(R.string.settings_button_by_the_title),
            options = ClassicTrackButton.entries,
            selected = classic.trackButton,
            label = ClassicTrackButton::label,
            onSelect = { button ->
                editor.commit { it.copy(classicPlayerStyle = it.classicPlayerStyle.copy(trackButton = button)) }
            },
        )
        LookSwitch(
            title = stringResource(R.string.settings_wave_while_paused),
            supporting = if (wavy) stringResource(R.string.settings_the_progress_wave_stays_when_paused) else stringResource(R.string.settings_needs_the_wavy_progress_bar),
            checked = classic.waveWhilePaused && wavy,
            onCheckedChange = { on ->
                editor.commit { it.copy(classicPlayerStyle = it.classicPlayerStyle.copy(waveWhilePaused = on)) }
            },
            enabled = wavy,
            disabledReason = if (wavy) null else stringResource(R.string.settings_needs_the_wavy_progress_bar),
            disabledFix = if (wavy) {
                null
            } else {
                LookFix(stringResource(R.string.settings_use_the_wavy_bar)) { editor.commit { it.copy(progressBarStyle = ProgressBarStyle.WAVY) } }
            },
        )
    }
}

private fun UiPreset.optionsName(): String = when (this) {
    UiPreset.CLASSIC -> "Classic"
    UiPreset.DISCOD -> "Minimalist"
    UiPreset.DEFAULT -> "Inami"
}

private fun UiPreset.hasAnimationSpeed(): Boolean = this == UiPreset.CLASSIC

private fun PlayerLookSnapshot.isToggleOn(toggle: VendorPlayerToggle): Boolean = when (toggle) {
    VendorPlayerToggle.LIKE -> playerShowLike
    VendorPlayerToggle.SHUFFLE -> playerShowShuffle
    VendorPlayerToggle.REPEAT -> playerShowRepeat
    VendorPlayerToggle.LYRICS -> playerShowLyrics && playerTopShowLyrics
    VendorPlayerToggle.QUEUE -> playerTopShowQueue
    VendorPlayerToggle.SHARE -> playerShowShare
    VendorPlayerToggle.DOWNLOAD -> playerShowDownload
    VendorPlayerToggle.COMMENTS -> playerCommentButtonEnabled
}

private fun PlayerLookSnapshot.withToggle(toggle: VendorPlayerToggle, on: Boolean): PlayerLookSnapshot = when (toggle) {
    VendorPlayerToggle.LIKE -> copy(playerShowLike = on)
    VendorPlayerToggle.SHUFFLE -> copy(playerShowShuffle = on)
    VendorPlayerToggle.REPEAT -> copy(playerShowRepeat = on)
    VendorPlayerToggle.LYRICS -> copy(playerShowLyrics = on, playerTopShowLyrics = on)
    VendorPlayerToggle.QUEUE -> copy(playerTopShowQueue = on)
    VendorPlayerToggle.SHARE -> copy(playerShowShare = on)
    VendorPlayerToggle.DOWNLOAD -> copy(playerShowDownload = on)
    VendorPlayerToggle.COMMENTS -> copy(playerCommentButtonEnabled = on)
}
