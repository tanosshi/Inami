package com.tanos.inami.playback.session

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import com.tanos.inami.model.NotificationPlayerAction
import com.tanos.inami.model.normalizeNotificationPlayerActions

@UnstableApi
internal object NotificationMediaButtons {
    fun create(actions: List<NotificationPlayerAction>): List<CommandButton> {
        val normalized = normalizeNotificationPlayerActions(actions)
        val slots = slotsFor(normalized.size)
        return normalized.mapIndexed { index, action -> action.toButton(slots[index]) }
    }

    internal fun slotsFor(count: Int): List<Int> = when (count.coerceIn(1, 5)) {
        1 -> listOf(CommandButton.SLOT_CENTRAL)
        2 -> listOf(CommandButton.SLOT_BACK, CommandButton.SLOT_FORWARD)
        3 -> listOf(CommandButton.SLOT_BACK, CommandButton.SLOT_CENTRAL, CommandButton.SLOT_FORWARD)
        4 -> listOf(
            CommandButton.SLOT_BACK_SECONDARY,
            CommandButton.SLOT_BACK,
            CommandButton.SLOT_FORWARD,
            CommandButton.SLOT_FORWARD_SECONDARY,
        )
        else -> listOf(
            CommandButton.SLOT_BACK_SECONDARY,
            CommandButton.SLOT_BACK,
            CommandButton.SLOT_CENTRAL,
            CommandButton.SLOT_FORWARD,
            CommandButton.SLOT_FORWARD_SECONDARY,
        )
    }

    private fun NotificationPlayerAction.toButton(slot: Int): CommandButton {
        val builder = when (this) {
            NotificationPlayerAction.SHUFFLE -> CommandButton.Builder(CommandButton.ICON_SHUFFLE_ON)
                .setDisplayName("Shuffle")
                .setSessionCommand(InamiCommands.TOGGLE_SHUFFLE)
            NotificationPlayerAction.PREVIOUS -> CommandButton.Builder(CommandButton.ICON_PREVIOUS)
                .setDisplayName("Previous")
                .setPlayerCommand(Player.COMMAND_SEEK_TO_PREVIOUS)
            NotificationPlayerAction.STOP -> CommandButton.Builder(CommandButton.ICON_STOP)
                .setDisplayName("Stop")
                .setPlayerCommand(Player.COMMAND_STOP)
            NotificationPlayerAction.NEXT -> CommandButton.Builder(CommandButton.ICON_NEXT)
                .setDisplayName("Next")
                .setPlayerCommand(Player.COMMAND_SEEK_TO_NEXT)
            NotificationPlayerAction.AUTO -> CommandButton.Builder(CommandButton.ICON_PLAY)
                .setDisplayName("Automatic play/pause")
                .setPlayerCommand(Player.COMMAND_PLAY_PAUSE)
        }
        return builder.setSlots(slot, CommandButton.SLOT_OVERFLOW).build()
    }
}
