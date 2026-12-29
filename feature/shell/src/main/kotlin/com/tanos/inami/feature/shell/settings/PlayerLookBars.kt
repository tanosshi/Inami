package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.tanos.inami.feature.shell.R
import com.tanos.inami.model.OutputDeviceLook
import com.tanos.inami.model.OutputDevicePosition
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerControlStyle
import com.tanos.inami.model.PlayerOverflowPosition

@Composable
internal fun TopBarSection(editor: LookEditor, onJump: (PlayerLookSection) -> Unit) {
    val look = editor.look
    val style = look.playerStyle
    val material = style.controlStyle == PlayerControlStyle.MATERIAL
    LookGroup {
        LookChoice(
            title = stringResource(R.string.settings_top_actions),
            options = listOf(PlayerHeaderTopStyle.ACTIONS, PlayerHeaderTopStyle.COLLAPSIBLE),
            selected = if (look.playerTopBarStyle == com.tanos.inami.model.PlayerTopBarStyle.COLLAPSIBLE) {
                PlayerHeaderTopStyle.COLLAPSIBLE
            } else {
                PlayerHeaderTopStyle.ACTIONS
            },
            label = { if (it == PlayerHeaderTopStyle.COLLAPSIBLE) "Collapsible" else "Icons" },
            onSelect = { picked ->
                editor.commit {
                    it.copy(
                        playerTopBarStyle = if (picked == PlayerHeaderTopStyle.COLLAPSIBLE) {
                            com.tanos.inami.model.PlayerTopBarStyle.COLLAPSIBLE
                        } else {
                            com.tanos.inami.model.PlayerTopBarStyle.ACTIONS
                        },
                    )
                }
            },
            supporting = stringResource(R.string.settings_icons_stay_in_the_bar_collapsible_hides),
            disabledReason = if (material) null else stringResource(R.string.settings_only_the_material_layout_collapses_its),
            disabledFix = if (material) {
                null
            } else {
                LookFix(stringResource(R.string.settings_use_the_material_layout)) {
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(controlStyle = PlayerControlStyle.MATERIAL)) }
                }
            },
            modified = look.playerTopBarStyle != PlayerLookDefaults.playerTopBarStyle,
            onReset = { editor.commit { it.copy(playerTopBarStyle = PlayerLookDefaults.playerTopBarStyle) } },
        )
        LookSwitch(
            title = stringResource(R.string.settings_drag_handle),
            supporting = DragHandleHint,
            checked = look.playerShowDragHandle,
            onCheckedChange = { on -> editor.commit { it.copy(playerShowDragHandle = on) } },
            modified = look.playerShowDragHandle != PlayerLookDefaults.playerShowDragHandle,
            onReset = { editor.commit { it.copy(playerShowDragHandle = PlayerLookDefaults.playerShowDragHandle) } },
        )
        LookSwitch(
            title = stringResource(R.string.settings_back_button),
            supporting = null,
            checked = look.playerTopShowBack,
            onCheckedChange = { on -> editor.commit { it.copy(playerTopShowBack = on) } },
            modified = look.playerTopShowBack != PlayerLookDefaults.playerTopShowBack,
            onReset = { editor.commit { it.copy(playerTopShowBack = PlayerLookDefaults.playerTopShowBack) } },
        )
        LookSwitch(
            title = stringResource(R.string.settings_song_properties),
            supporting = stringResource(R.string.settings_overflow_button_with_details_and_tags),
            checked = look.playerTopShowSongProperties,
            onCheckedChange = { on -> editor.commit { it.copy(playerTopShowSongProperties = on) } },
            modified = look.playerTopShowSongProperties != PlayerLookDefaults.playerTopShowSongProperties,
            onReset = { editor.commit { it.copy(playerTopShowSongProperties = PlayerLookDefaults.playerTopShowSongProperties) } },
        )
        LookReveal(look.playerTopShowSongProperties) {
            LookChoice(
                title = stringResource(R.string.settings_song_options_button),
                options = PlayerOverflowPosition.entries,
                selected = style.overflowPosition,
                label = {
                    when (it) {
                        PlayerOverflowPosition.TOP_BAR -> "Top bar"
                        PlayerOverflowPosition.TRACK_INFO -> "By title"
                        PlayerOverflowPosition.BOTTOM -> "Bottom"
                    }
                },
                onSelect = { position ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(overflowPosition = position)) }
                },
                modified = style.overflowPosition != PlayerLookDefaults.playerStyle.overflowPosition,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(overflowPosition = PlayerLookDefaults.playerStyle.overflowPosition))
                    }
                },
            )
        }
    }
    LookGroup {
        LookSwitch(
            title = stringResource(R.string.settings_speed_and_pitch_note),
            supporting = stringResource(R.string.settings_shown_while_changed_tap_it_to_change),
            checked = style.showSpeedNote,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(showSpeedNote = on)) } },
            modified = style.showSpeedNote != PlayerLookDefaults.playerStyle.showSpeedNote,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(showSpeedNote = PlayerLookDefaults.playerStyle.showSpeedNote)) }
            },
        )
        LookReveal(style.showSpeedNote) {
            LookSwitch(
                title = stringResource(R.string.settings_speed_note_in_a_pill),
                supporting = stringResource(R.string.settings_off_leaves_only_the_text),
                checked = style.speedNoteInPill,
                onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(speedNoteInPill = on)) } },
                modified = style.speedNoteInPill != PlayerLookDefaults.playerStyle.speedNoteInPill,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(speedNoteInPill = PlayerLookDefaults.playerStyle.speedNoteInPill))
                    }
                },
            )
        }
    }
    LookPlacedActions(
        title = stringResource(R.string.settings_in_the_top_bar),
        actions = look.actionsAt(PlayerActionPosition.TOP_BAR),
        onOpenActions = { onJump(PlayerLookSection.ACTIONS) },
    )
}

@Composable
internal fun BottomSection(editor: LookEditor, onJump: (PlayerLookSection) -> Unit) {
    val look = editor.look
    val style = look.playerStyle
    LookGroup {
        LookSwitch(
            title = stringResource(R.string.settings_output_device),
            supporting = stringResource(R.string.settings_where_audio_plays),
            checked = style.showOutputDevice,
            onCheckedChange = { on -> editor.commit { it.copy(playerStyle = it.playerStyle.copy(showOutputDevice = on)) } },
            modified = style.showOutputDevice != PlayerLookDefaults.playerStyle.showOutputDevice,
            onReset = {
                editor.commit { it.copy(playerStyle = it.playerStyle.copy(showOutputDevice = PlayerLookDefaults.playerStyle.showOutputDevice)) }
            },
        )
        LookReveal(style.showOutputDevice) {
            LookSwitch(
                title = stringResource(R.string.settings_only_with_other_devices),
                supporting = stringResource(R.string.settings_show_it_only_when_another_inami_device),
                checked = style.outputDeviceOnlyWithDevices,
                onCheckedChange = { on ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(outputDeviceOnlyWithDevices = on)) }
                },
                modified = style.outputDeviceOnlyWithDevices != PlayerLookDefaults.playerStyle.outputDeviceOnlyWithDevices,
                onReset = {
                    editor.commit {
                        it.copy(
                            playerStyle = it.playerStyle.copy(
                                outputDeviceOnlyWithDevices = PlayerLookDefaults.playerStyle.outputDeviceOnlyWithDevices,
                            ),
                        )
                    }
                },
            )
            LookChoice(
                title = stringResource(R.string.settings_output_device_position),
                options = OutputDevicePosition.entries,
                selected = style.outputDevicePosition,
                label = {
                    when (it) {
                        OutputDevicePosition.TOP_BAR -> "Top bar"
                        OutputDevicePosition.CENTER_TOP_BAR -> "Centre top bar"
                        OutputDevicePosition.TRACK_INFO -> "By title"
                        OutputDevicePosition.UNDER_PROGRESS -> "Under progress"
                        OutputDevicePosition.BOTTOM -> "Bottom centre"
                        OutputDevicePosition.BOTTOM_LEFT -> "Bottom left"
                        OutputDevicePosition.BOTTOM_RIGHT -> "Bottom right"
                    }
                },
                onSelect = { position ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(outputDevicePosition = position)) }
                },
                modified = style.outputDevicePosition != PlayerLookDefaults.playerStyle.outputDevicePosition,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(outputDevicePosition = PlayerLookDefaults.playerStyle.outputDevicePosition))
                    }
                },
            )
            LookChoice(
                title = stringResource(R.string.settings_output_device_look),
                options = OutputDeviceLook.entries,
                selected = style.outputDeviceLook,
                label = {
                    when (it) {
                        OutputDeviceLook.MATCH_BUTTONS -> "Auto"
                        OutputDeviceLook.ICON -> "Icon"
                        OutputDeviceLook.CHIP -> "Chip"
                        OutputDeviceLook.GLASS -> "Glass"
                        OutputDeviceLook.TEXT -> "Text"
                    }
                },
                onSelect = { deviceLook ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(outputDeviceLook = deviceLook)) }
                },
                supporting = when (style.outputDeviceLook) {
                    OutputDeviceLook.MATCH_BUTTONS -> stringResource(R.string.settings_follows_the_layout_a_chip_on_material)
                    OutputDeviceLook.ICON -> stringResource(R.string.settings_just_the_button_no_device_name)
                    OutputDeviceLook.CHIP -> stringResource(R.string.settings_a_coloured_tag_with_the_device_name)
                    OutputDeviceLook.GLASS -> stringResource(R.string.settings_a_frosted_glass_pill_with_the_device)
                    OutputDeviceLook.TEXT -> stringResource(R.string.settings_the_device_name_with_a_small_glyph)
                },
                modified = style.outputDeviceLook != PlayerLookDefaults.playerStyle.outputDeviceLook,
                onReset = {
                    editor.commit {
                        it.copy(playerStyle = it.playerStyle.copy(outputDeviceLook = PlayerLookDefaults.playerStyle.outputDeviceLook))
                    }
                },
            )
        }
    }
    if (style.controlStyle == PlayerControlStyle.PLAIN || style.isExpressive) {
        LookGroup {
            LookSwitch(
                title = stringResource(R.string.settings_separate_bottom_buttons),
                supporting = stringResource(R.string.settings_instead_of_one_shared_pill),
                checked = style.separatedBottomActions,
                onCheckedChange = { on ->
                    editor.commit { it.copy(playerStyle = it.playerStyle.copy(separatedBottomActions = on)) }
                },
                modified = style.separatedBottomActions != PlayerLookDefaults.playerStyle.separatedBottomActions,
                onReset = {
                    editor.commit {
                        it.copy(
                            playerStyle = it.playerStyle.copy(separatedBottomActions = PlayerLookDefaults.playerStyle.separatedBottomActions),
                        )
                    }
                },
            )
        }
    }
    LookPlacedActions(
        title = stringResource(R.string.settings_in_the_bottom_row),
        actions = look.actionsAt(PlayerActionPosition.BOTTOM),
        onOpenActions = { onJump(PlayerLookSection.ACTIONS) },
    )
}

private enum class PlayerHeaderTopStyle { ACTIONS, COLLAPSIBLE }
