package com.tanos.inami.feature.shell.settings

import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.ExpressiveLayout
import com.tanos.inami.model.PlainPlayerLayout
import com.tanos.inami.model.PlayButtonStyle
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.QualityBadgeLook
import com.tanos.inami.model.QualityBadgePosition
import com.tanos.inami.model.QualityBadgeStyle
import com.tanos.inami.model.TransportIconStyle
import com.tanos.inami.model.TransportShape
import com.tanos.inami.model.usesSeekBarStyle
import com.tanos.inami.provider.ProviderCapability
import com.tanos.inami.provider.ui.LocalProviders

@Composable
internal fun ProgressSection(editor: LookEditor, onOpenProgressStyles: () -> Unit) {
    val look = editor.look
    val style = look.playerStyle
    val barShown = look.usesSeekBarStyle
    LookGroup {
        if (!barShown) {
            LookNote(
                stringResource(
                    if (style.expressive.layout == ExpressiveLayout.DIAL) {
                        R.string.settings_this_layout_seeks_on_its_dial
                    } else {
                        R.string.settings_this_layout_seeks_on_its_picture
                    },
                ),
            )
        }
        LookLink(
            title = stringResource(R.string.settings_seek_bar_style),
            value = look.progressBarStyle.displayName(),
            buttonLabel = stringResource(R.string.settings_browse),
            onClick = onOpenProgressStyles,
            enabled = barShown,
        )
        LookSwitch(
            title = stringResource(R.string.settings_fluid_movement),
            supporting = stringResource(R.string.settings_glide_between_positions_instead_of),
            checked = look.fluidProgressEnabled,
            enabled = barShown,
            onCheckedChange = { on -> editor.commit { it.copy(fluidProgressEnabled = on) } },
            modified = look.fluidProgressEnabled != PlayerLookDefaults.fluidProgressEnabled,
            onReset = { editor.commit { it.copy(fluidProgressEnabled = PlayerLookDefaults.fluidProgressEnabled) } },
        )
        LookSwitch(
            title = stringResource(R.string.settings_time_remaining),
            supporting = stringResource(R.string.settings_counts_down_instead_of_showing_the_length),
            checked = style.remainingTime,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(remainingTime = on)) } },
            modified = style.remainingTime != PlayerLookDefaults.playerStyle.remainingTime,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(remainingTime = PlayerLookDefaults.playerStyle.remainingTime)) }
            },
        )
        LookSwitch(
            title = stringResource(R.string.settings_seek_bar_micro_transitions),
            supporting = stringResource(R.string.settings_time_digits_roll_and_the_bar_thickens),
            checked = style.microTransitions,
            enabled = barShown,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(microTransitions = on)) } },
            modified = style.microTransitions != PlayerLookDefaults.playerStyle.microTransitions,
            onReset = {
                editor.commit {
                    it.copy(playerStyle = it.playerStyle.copy(microTransitions = PlayerLookDefaults.playerStyle.microTransitions))
                }
            },
        )
    }
    LookGroup {
        LookChoice(
            title = stringResource(R.string.settings_quality_tag),
            options = QualityBadgeStyle.entries,
            selected = style.qualityBadge,
            label = {
                when (it) {
                    QualityBadgeStyle.HIDDEN -> "Off"
                    QualityBadgeStyle.LOSSLESS -> "Lossless"
                    QualityBadgeStyle.DETAILED -> "Detailed"
                }
            },
            onSelect = { badge -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(qualityBadge = badge)) } },
            supporting = when (style.qualityBadge) {
                QualityBadgeStyle.HIDDEN -> null
                QualityBadgeStyle.LOSSLESS -> stringResource(R.string.settings_only_appears_for_lossless_and_hi_res)
                QualityBadgeStyle.DETAILED -> stringResource(R.string.settings_codec_bit_depth_and_sample_rate_for)
            },
            modified = style.qualityBadge != PlayerLookDefaults.playerStyle.qualityBadge,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(qualityBadge = PlayerLookDefaults.playerStyle.qualityBadge)) }
            },
        )
        LookReveal(style.qualityBadge != QualityBadgeStyle.HIDDEN) {
            LookChoice(
                title = stringResource(R.string.settings_quality_tag_position),
                options = QualityBadgePosition.entries,
                selected = style.qualityBadgePosition,
                label = {
                    when (it) {
                        QualityBadgePosition.UNDER_PROGRESS -> "Under progress"
                        QualityBadgePosition.TRACK_INFO -> "By the title"
                        QualityBadgePosition.BOTTOM -> "Bottom"
                    }
                },
                onSelect = { position ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(qualityBadgePosition = position)) }
                },
                modified = style.qualityBadgePosition != PlayerLookDefaults.playerStyle.qualityBadgePosition,
                onReset = {
                    editor.commit {
                        it.copy(
                            playerStyle = it.playerStyle.copy(qualityBadgePosition = PlayerLookDefaults.playerStyle.qualityBadgePosition),
                        )
                    }
                },
            )
            LookChoice(
                title = stringResource(R.string.settings_quality_tag_look),
                options = QualityBadgeLook.entries,
                selected = style.qualityBadgeLook,
                label = {
                    when (it) {
                        QualityBadgeLook.MATCH_BUTTONS -> "Auto"
                        QualityBadgeLook.CHIP -> "Chip"
                        QualityBadgeLook.GLASS -> "Glass"
                        QualityBadgeLook.TEXT -> "Text"
                    }
                },
                onSelect = { badgeLook ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(qualityBadgeLook = badgeLook)) }
                },
                supporting = when (style.qualityBadgeLook) {
                    QualityBadgeLook.MATCH_BUTTONS -> stringResource(R.string.settings_follows_the_player_layout)
                    QualityBadgeLook.CHIP -> stringResource(R.string.settings_a_tonal_tag)
                    QualityBadgeLook.GLASS -> stringResource(R.string.settings_a_frosted_glass_pill)
                    QualityBadgeLook.TEXT -> stringResource(R.string.settings_bare_text_with_a_headphone_glyph)
                },
                modified = style.qualityBadgeLook != PlayerLookDefaults.playerStyle.qualityBadgeLook,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(qualityBadgeLook = PlayerLookDefaults.playerStyle.qualityBadgeLook))
                    }
                },
            )
            if (LocalProviders.current.supports(ProviderCapability.STREAM)) LookSwitch(
                title = stringResource(R.string.settings_show_where_it_streams_from),
                supporting = stringResource(R.string.settings_online_songs_name_their_source_in_the),
                checked = style.qualityBadgeSource,
                onCheckedChange = { on ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(qualityBadgeSource = on)) }
                },
                modified = style.qualityBadgeSource != PlayerLookDefaults.playerStyle.qualityBadgeSource,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(qualityBadgeSource = PlayerLookDefaults.playerStyle.qualityBadgeSource))
                    }
                },
            )
        }
    }
}

@Composable
internal fun ControlsSection(editor: LookEditor, onJump: (PlayerLookSection) -> Unit) {
    val look = editor.look
    val style = look.playerStyle
    LookGroup {
        // The expressive layouts bring their own buttons; their size is in the Layout section.
        if (!style.isExpressive) {
            LookPictureChoice(
                title = stringResource(R.string.settings_play_button),
                options = PlayButtonStyle.entries,
                art = { PlayButtonMini(it) },
                selected = style.playButtonStyle,
                label = {
                    when (it) {
                        PlayButtonStyle.SHAPE -> "Shape"
                        PlayButtonStyle.PILL -> "Pill"
                        PlayButtonStyle.CIRCLE -> "Circle"
                        PlayButtonStyle.GLYPH -> "Icon"
                    }
                },
                onSelect = { play -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(playButtonStyle = play)) } },
                modified = style.playButtonStyle != PlayerLookDefaults.playerStyle.playButtonStyle,
                onReset = {
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(playButtonStyle = PlayerLookDefaults.playerStyle.playButtonStyle)) }
                },
            )
            LookReveal(style.playButtonStyle == PlayButtonStyle.SHAPE) {
                LookSlider(
                    title = if (look.playerPlayButtonAnimateRadius) stringResource(R.string.settings_paused_corner_radius) else stringResource(R.string.settings_play_button_corner_radius),
                    value = look.playerPlayButtonCornerRadiusDp,
                    range = 0..MaxPlayRadiusDp,
                    steps = MaxPlayRadiusDp - 1,
                    defaultValue = PlayerLookDefaults.playerPlayButtonCornerRadiusDp,
                    valueLabel = { "$it dp" },
                    onPreview = { v -> editor.draft { it.copy(playerPlayButtonCornerRadiusDp = v) } },
                    onCommit = { v -> editor.commit { it.copy(playerPlayButtonCornerRadiusDp = v) } },
                )
                LookSwitch(
                    title = stringResource(R.string.settings_wide_play_button),
                    supporting = null,
                    checked = look.playerPlayButtonWide,
                    onCheckedChange = { on -> editor.commit { it.copy(playerPlayButtonWide = on) } },
                    modified = look.playerPlayButtonWide != PlayerLookDefaults.playerPlayButtonWide,
                    onReset = { editor.commit { it.copy(playerPlayButtonWide = PlayerLookDefaults.playerPlayButtonWide) } },
                )
                LookSwitch(
                    title = stringResource(R.string.settings_morph_while_playing),
                    supporting = stringResource(R.string.settings_animate_to_a_second_radius_during),
                    checked = look.playerPlayButtonAnimateRadius,
                    onCheckedChange = { on -> editor.commit { it.copy(playerPlayButtonAnimateRadius = on) } },
                    modified = look.playerPlayButtonAnimateRadius != PlayerLookDefaults.playerPlayButtonAnimateRadius,
                    onReset = { editor.commit { it.copy(playerPlayButtonAnimateRadius = PlayerLookDefaults.playerPlayButtonAnimateRadius) } },
                )
                LookReveal(look.playerPlayButtonAnimateRadius) {
                    LookSlider(
                        title = stringResource(R.string.settings_playing_corner_radius),
                        value = look.playerPlayButtonPlayingRadiusDp,
                        range = 0..MaxPlayRadiusDp,
                        steps = MaxPlayRadiusDp - 1,
                        defaultValue = PlayerLookDefaults.playerPlayButtonPlayingRadiusDp,
                        valueLabel = { "$it dp" },
                        onPreview = { v -> editor.draft { it.copy(playerPlayButtonPlayingRadiusDp = v) } },
                        onCommit = { v -> editor.commit { it.copy(playerPlayButtonPlayingRadiusDp = v) } },
                    )
                }
            }
        }
        LookPictureChoice(
            title = stringResource(R.string.settings_skip_buttons),
            options = TransportIconStyle.entries,
            art = { TransportIconMini(it) },
            selected = style.transportIcons,
            label = {
                when (it) {
                    TransportIconStyle.SKIP -> "Skip"
                    TransportIconStyle.SEEK -> "Seek arrows"
                    TransportIconStyle.SEEK_10 -> "10 seconds"
                }
            },
            supporting = if (style.transportIcons == TransportIconStyle.SEEK_10) stringResource(R.string.settings_jump_back_or_forward_10_seconds_in) else null,
            onSelect = { icons -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(transportIcons = icons)) } },
            modified = style.transportIcons != PlayerLookDefaults.playerStyle.transportIcons,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(transportIcons = PlayerLookDefaults.playerStyle.transportIcons)) }
            },
        )
        if (!style.isExpressive) {
            LookPictureChoice(
                title = stringResource(R.string.settings_skip_button_size),
                options = TransportShape.entries,
                art = { TransportShapeMini(it) },
                selected = style.transportShape,
                label = { if (it == TransportShape.STANDARD) "Standard" else "Large round" },
                onSelect = { shape -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(transportShape = shape)) } },
                modified = style.transportShape != PlayerLookDefaults.playerStyle.transportShape,
                onReset = {
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(transportShape = PlayerLookDefaults.playerStyle.transportShape)) }
                },
            )
            LookChoice(
                title = stringResource(R.string.settings_button_style),
                options = PlayerControlStyle.entries,
                selected = style.controlStyle,
                label = {
                    when (it) {
                        PlayerControlStyle.MATERIAL -> "Material"
                        PlayerControlStyle.PLAIN -> "Plain"
                        PlayerControlStyle.GLASS -> "Glass"
                    }
                },
                onSelect = { control -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(controlStyle = control)) } },
                supporting = stringResource(R.string.settings_material_uses_the_themes_buttons_plain),
                modified = style.controlStyle != PlayerLookDefaults.playerStyle.controlStyle,
                onReset = {
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(controlStyle = PlayerLookDefaults.playerStyle.controlStyle)) }
                },
            )
        }
        LookSwitch(
            title = stringResource(R.string.settings_volume_slider),
            supporting = stringResource(R.string.settings_media_volume_under_the_controls),
            checked = style.showVolumeSlider,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(showVolumeSlider = on)) } },
            modified = style.showVolumeSlider != PlayerLookDefaults.playerStyle.showVolumeSlider,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(showVolumeSlider = PlayerLookDefaults.playerStyle.showVolumeSlider)) }
            },
        )
        if (style.controlStyle == PlayerControlStyle.PLAIN) {
            LookSwitch(
                title = stringResource(R.string.settings_stacked_layout),
                supporting = stringResource(R.string.settings_cover_under_the_status_bar_side_actions),
                checked = style.plainLayout == PlainPlayerLayout.FROSTED_STACK,
                onCheckedChange = { on ->
                    val layout = if (on) PlainPlayerLayout.FROSTED_STACK else PlainPlayerLayout.LEGACY
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(plainLayout = layout)) }
                },
                modified = style.plainLayout != PlayerLookDefaults.playerStyle.plainLayout,
                onReset = {
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(plainLayout = PlayerLookDefaults.playerStyle.plainLayout)) }
                },
            )
        }
    }
    val stacked = style.controlStyle == PlayerControlStyle.PLAIN && style.plainLayout == PlainPlayerLayout.FROSTED_STACK
    LookPlacedActions(
        title = if (stacked) stringResource(R.string.settings_below_play) else stringResource(R.string.settings_beside_play),
        actions = look.actionsAt(PlayerActionPosition.TRANSPORT_START) + look.actionsAt(PlayerActionPosition.TRANSPORT_END),
        onOpenActions = { onJump(PlayerLookSection.ACTIONS) },
    )
}

internal const val MaxPlayRadiusDp = 36
