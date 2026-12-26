package com.tanos.inami.playback.session

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import com.tanos.inami.model.NotificationPlayerAction
import com.tanos.inami.model.normalizeNotificationPlayerActions
import com.tanos.inami.playback.R

@UnstableApi
internal object NotificationMediaButtons {
    fun create(
        actions: List<NotificationPlayerAction>,
        shuffleEnabled: Boolean = false,
        smartShuffleEnabled: Boolean = false,
        repeatMode: Int = Player.REPEAT_MODE_OFF,
        ambienceOn: Boolean = false,
    ): List<CommandButton> {
        val normalized = normalizeNotificationPlayerActions(actions)
        val slots = slotsFor(normalized)
        return normalized.mapIndexed { index, action ->
            action.toButton(
                slot = slots[index],
                shuffleEnabled = shuffleEnabled,
                smartShuffleEnabled = smartShuffleEnabled,
                repeatMode = repeatMode,
                ambienceOn = ambienceOn,
            )
        }
    }

    internal fun slotsFor(actions: List<NotificationPlayerAction>): List<Int> = when (actions.size.coerceIn(1, 4)) {
        1 -> listOf(CommandButton.SLOT_CENTRAL)
        2 -> listOf(CommandButton.SLOT_BACK, CommandButton.SLOT_FORWARD)
        3 -> if (actions[1] == NotificationPlayerAction.NEXT || actions[1] == NotificationPlayerAction.SEEK_FORWARD) {
            // Next stays right of play when the extra button is the last one.
            listOf(
                CommandButton.SLOT_BACK,
                CommandButton.SLOT_FORWARD,
                CommandButton.SLOT_FORWARD_SECONDARY,
            )
        } else {
            listOf(
                CommandButton.SLOT_BACK_SECONDARY,
                CommandButton.SLOT_BACK,
                CommandButton.SLOT_FORWARD,
            )
        }
        else -> listOf(
            CommandButton.SLOT_BACK_SECONDARY,
            CommandButton.SLOT_BACK,
            CommandButton.SLOT_FORWARD,
            CommandButton.SLOT_FORWARD_SECONDARY,
        )
    }

    internal fun shuffleDisplayName(smartShuffleEnabled: Boolean, shuffleEnabled: Boolean): String = when {
        smartShuffleEnabled && shuffleEnabled -> "Smart shuffle on"
        smartShuffleEnabled -> "Smart shuffle off"
        shuffleEnabled -> "Shuffle on"
        else -> "Shuffle off"
    }

    private fun NotificationPlayerAction.toButton(
        slot: Int,
        shuffleEnabled: Boolean,
        smartShuffleEnabled: Boolean,
        repeatMode: Int,
        ambienceOn: Boolean,
    ): CommandButton {
        val builder = when (this) {
            NotificationPlayerAction.SHUFFLE -> CommandButton.Builder(
                if (shuffleEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
            )
                .setDisplayName(shuffleDisplayName(smartShuffleEnabled, shuffleEnabled))
                .setSessionCommand(InamiCommands.TOGGLE_SHUFFLE)
            NotificationPlayerAction.PREVIOUS -> CommandButton.Builder(CommandButton.ICON_PREVIOUS)
                .setDisplayName("Previous")
                .setPlayerCommand(Player.COMMAND_SEEK_TO_PREVIOUS)
            NotificationPlayerAction.STOP -> CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                .setCustomIconResId(R.drawable.ic_notification_stop)
                .setDisplayName("Stop")
                .setPlayerCommand(Player.COMMAND_STOP)
            NotificationPlayerAction.NEXT -> CommandButton.Builder(CommandButton.ICON_NEXT)
                .setDisplayName("Next")
                .setPlayerCommand(Player.COMMAND_SEEK_TO_NEXT)
            NotificationPlayerAction.AUTOPLAY -> CommandButton.Builder(
                when (repeatMode) {
                    Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
                    Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
                    else -> CommandButton.ICON_REPEAT_OFF
                },
            )
                .setDisplayName(
                    when (repeatMode) {
                        Player.REPEAT_MODE_ONE -> "Repeat one"
                        Player.REPEAT_MODE_ALL -> "Repeat all"
                        else -> "Repeat off"
                    },
                )
                .setSessionCommand(InamiCommands.CYCLE_AUTOPLAY)
            NotificationPlayerAction.SEEK_BACK -> CommandButton.Builder(CommandButton.ICON_SKIP_BACK_10)
                .setDisplayName("Back 10 seconds")
                .setPlayerCommand(Player.COMMAND_SEEK_BACK)
            NotificationPlayerAction.SEEK_FORWARD -> CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_10)
                .setDisplayName("Forward 10 seconds")
                .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
            NotificationPlayerAction.AMBIENCE -> CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                .setCustomIconResId(
                    if (ambienceOn) R.drawable.ic_notification_ambience_on else R.drawable.ic_notification_ambience_off,
                )
                .setDisplayName(if (ambienceOn) "Ambience on" else "Ambience off")
                .setSessionCommand(InamiCommands.TOGGLE_AMBIENCE)
        }
        return builder.setSlots(slot, CommandButton.SLOT_OVERFLOW).build()
    }
}
