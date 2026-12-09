package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.Waves
import androidx.compose.ui.graphics.vector.ImageVector
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerLookSnapshot

/** The parts of the player the editor is split into; each one matches a region of the preview. */
internal enum class PlayerLookSection(
    val title: String,
    val hint: String,
    val icon: ImageVector,
) {
    COVER("Cover", "Artwork, the page behind it and when lyrics take its place", Icons.Filled.Album),
    DETAILS("Details", "Title, artist, header and the one-line lyric", Icons.Filled.TextFields),
    PROGRESS("Progress", "Seek bar, time, quality tag and how the bar moves", Icons.Filled.LinearScale),
    CONTROLS("Controls", "Play button, skip buttons and volume", Icons.Filled.PlayCircle),
    TOP_BAR("Top bar", "Back button, drag handle and the actions up top", Icons.Filled.VerticalAlignTop),
    BOTTOM("Bottom row", "Output device and the actions under the controls", Icons.Filled.VerticalAlignBottom),
    ACTIONS("Actions", "Where each action lives and in what order", Icons.Filled.Apps),
    OPTIONS("Options", "This player has its own options", Icons.Filled.Tune),
    ;

    companion object {
        /** The sections the Inami player shows; [OPTIONS] replaces them for a player with its own layout. */
        val playerSections: List<PlayerLookSection> = listOf(COVER, DETAILS, PROGRESS, CONTROLS, TOP_BAR, BOTTOM, ACTIONS)
    }
}

internal const val DragHandleHint = "The small bar above the player that hints it can be swiped down"

/** Every action the placement board can move; ambience is placed in its own settings page. */
internal val PlaceableActions: List<PlayerCustomAction> =
    PlayerCustomAction.entries.filterNot { it == PlayerCustomAction.AMBIENCE }

internal fun PlayerCustomAction.label(): String = when (this) {
    PlayerCustomAction.LIKE -> "Like"
    PlayerCustomAction.SLEEP_TIMER -> "Sleep timer"
    PlayerCustomAction.LYRICS -> "Lyrics"
    PlayerCustomAction.QUEUE -> "Queue"
    PlayerCustomAction.SHUFFLE -> "Shuffle"
    PlayerCustomAction.REPEAT -> "Repeat"
    PlayerCustomAction.COMMENTS -> "Comments"
    PlayerCustomAction.AMBIENCE -> "Ambience"
}

internal fun PlayerCustomAction.icon(): ImageVector = when (this) {
    PlayerCustomAction.LIKE -> Icons.Filled.FavoriteBorder
    PlayerCustomAction.SLEEP_TIMER -> Icons.Filled.Bedtime
    PlayerCustomAction.LYRICS -> Icons.Filled.Lyrics
    PlayerCustomAction.QUEUE -> Icons.AutoMirrored.Filled.QueueMusic
    PlayerCustomAction.SHUFFLE -> Icons.Filled.Shuffle
    PlayerCustomAction.REPEAT -> Icons.Filled.Repeat
    PlayerCustomAction.COMMENTS -> Icons.AutoMirrored.Filled.Comment
    PlayerCustomAction.AMBIENCE -> Icons.Filled.Waves
}

internal fun PlayerActionPosition.label(): String = when (this) {
    PlayerActionPosition.HIDDEN -> "Off"
    PlayerActionPosition.TOP_BAR -> "Top bar"
    PlayerActionPosition.TRACK_INFO_START -> "Left of title"
    PlayerActionPosition.TRACK_INFO -> "Right of title"
    PlayerActionPosition.TRANSPORT_START -> "Left control"
    PlayerActionPosition.TRANSPORT_END -> "Right control"
    PlayerActionPosition.BOTTOM -> "Bottom row"
}

internal fun PlayerActionPosition.supportsOrdering(): Boolean = when (this) {
    PlayerActionPosition.TOP_BAR,
    PlayerActionPosition.TRACK_INFO_START,
    PlayerActionPosition.TRACK_INFO,
    PlayerActionPosition.BOTTOM,
    -> true
    PlayerActionPosition.HIDDEN,
    PlayerActionPosition.TRANSPORT_START,
    PlayerActionPosition.TRANSPORT_END,
    -> false
}

internal fun PlayerActionPosition.isTransportSide(): Boolean =
    this == PlayerActionPosition.TRANSPORT_START || this == PlayerActionPosition.TRANSPORT_END

/** The four places the board offers, in the order they sit on the player. */
internal val BoardSlots: List<PlayerActionPosition> = listOf(
    PlayerActionPosition.TOP_BAR,
    PlayerActionPosition.TRACK_INFO,
    PlayerActionPosition.TRANSPORT_START,
    PlayerActionPosition.BOTTOM,
)

internal fun PlayerLookSnapshot.positionOf(action: PlayerCustomAction): PlayerActionPosition = when (action) {
    PlayerCustomAction.LIKE -> playerLikePosition
    PlayerCustomAction.SLEEP_TIMER -> playerSleepTimerPosition
    PlayerCustomAction.LYRICS -> playerLyricsPosition
    PlayerCustomAction.QUEUE -> playerQueuePosition
    PlayerCustomAction.SHUFFLE -> playerShufflePosition
    PlayerCustomAction.REPEAT -> playerRepeatPosition
    PlayerCustomAction.COMMENTS -> playerCommentsPosition
    PlayerCustomAction.AMBIENCE -> playerAmbiencePosition
}

internal fun PlayerLookSnapshot.isActionOn(action: PlayerCustomAction): Boolean = when (action) {
    PlayerCustomAction.LIKE -> playerShowLike
    PlayerCustomAction.SLEEP_TIMER -> playerTopShowSleepTimer
    PlayerCustomAction.LYRICS -> playerTopShowLyrics && playerShowLyrics
    PlayerCustomAction.QUEUE -> playerTopShowQueue
    PlayerCustomAction.SHUFFLE -> playerShowShuffle
    PlayerCustomAction.REPEAT -> playerShowRepeat
    PlayerCustomAction.COMMENTS -> playerCommentButtonEnabled
    PlayerCustomAction.AMBIENCE -> true
}

internal fun PlayerLookSnapshot.withActionEnabled(action: PlayerCustomAction, enabled: Boolean): PlayerLookSnapshot =
    when (action) {
        PlayerCustomAction.LIKE -> copy(playerShowLike = enabled)
        PlayerCustomAction.SLEEP_TIMER -> copy(playerTopShowSleepTimer = enabled)
        PlayerCustomAction.LYRICS -> copy(playerTopShowLyrics = enabled, playerShowLyrics = playerShowLyrics || enabled)
        PlayerCustomAction.QUEUE -> copy(playerTopShowQueue = enabled)
        PlayerCustomAction.SHUFFLE -> copy(playerShowShuffle = enabled)
        PlayerCustomAction.REPEAT -> copy(playerShowRepeat = enabled)
        PlayerCustomAction.COMMENTS -> copy(playerCommentButtonEnabled = enabled)
        PlayerCustomAction.AMBIENCE -> this
    }

/** Where [action] sits; a switched-off action reads as off wherever it was last placed. */
internal fun PlayerLookSnapshot.effectivePositionOf(action: PlayerCustomAction): PlayerActionPosition =
    if (isActionOn(action)) positionOf(action) else PlayerActionPosition.HIDDEN

/**
 * Puts [action] in [position]. A transport side draws one action each, so an action already there moves to
 * the bottom row instead of silently disappearing.
 */
internal fun PlayerLookSnapshot.withPosition(
    action: PlayerCustomAction,
    position: PlayerActionPosition,
): PlayerLookSnapshot {
    val moved = when (action) {
        PlayerCustomAction.LIKE -> copy(playerLikePosition = position)
        PlayerCustomAction.SLEEP_TIMER -> copy(playerSleepTimerPosition = position)
        PlayerCustomAction.LYRICS -> copy(playerLyricsPosition = position)
        PlayerCustomAction.QUEUE -> copy(playerQueuePosition = position)
        PlayerCustomAction.SHUFFLE -> copy(playerShufflePosition = position)
        PlayerCustomAction.REPEAT -> copy(playerRepeatPosition = position)
        PlayerCustomAction.COMMENTS -> copy(playerCommentsPosition = position)
        PlayerCustomAction.AMBIENCE -> copy(playerAmbiencePosition = position)
    }
    if (!position.isTransportSide()) return moved
    val occupant = PlaceableActions.firstOrNull { it != action && moved.positionOf(it) == position }
    return if (occupant == null) moved else moved.withPosition(occupant, PlayerActionPosition.BOTTOM)
}

/** Puts [action] one place earlier or later among the actions that share its position. */
internal fun PlayerLookSnapshot.withActionMoved(action: PlayerCustomAction, direction: Int): PlayerLookSnapshot {
    val from = playerActionOrder.indexOf(action)
    if (from < 0) return this
    val position = positionOf(action)
    val siblings = playerActionOrder.indices.filter { index ->
        index != from && playerActionOrder[index] != PlayerCustomAction.AMBIENCE && positionOf(playerActionOrder[index]) == position
    }
    val to = if (direction < 0) {
        siblings.lastOrNull { it < from }
    } else {
        siblings.firstOrNull { it > from }
    } ?: return this
    val order = playerActionOrder.toMutableList()
    val other = order[to]
    order[to] = action
    order[from] = other
    return copy(playerActionOrder = order)
}

internal fun PlayerLookSnapshot.actionsAt(position: PlayerActionPosition): List<PlayerCustomAction> =
    playerActionOrder.filter { action -> action != PlayerCustomAction.AMBIENCE && effectivePositionOf(action) == position }

internal fun PlayerLookSnapshot.enabledPlaceableActions(): List<PlayerCustomAction> =
    PlaceableActions.filter { isActionOn(it) }

internal fun AppSettings.positionOf(action: PlayerCustomAction): PlayerActionPosition = when (action) {
    PlayerCustomAction.LIKE -> playerLikePosition
    PlayerCustomAction.SLEEP_TIMER -> playerSleepTimerPosition
    PlayerCustomAction.LYRICS -> playerLyricsPosition
    PlayerCustomAction.QUEUE -> playerQueuePosition
    PlayerCustomAction.SHUFFLE -> playerShufflePosition
    PlayerCustomAction.REPEAT -> playerRepeatPosition
    PlayerCustomAction.COMMENTS -> playerCommentsPosition
    PlayerCustomAction.AMBIENCE -> ambience.playerPosition
}

internal fun AppSettings.isActionEnabled(action: PlayerCustomAction): Boolean = when (action) {
    PlayerCustomAction.LIKE -> playerShowLike
    PlayerCustomAction.SLEEP_TIMER -> playerTopShowSleepTimer
    PlayerCustomAction.LYRICS -> playerTopShowLyrics && playerShowLyrics
    PlayerCustomAction.QUEUE -> playerTopShowQueue
    PlayerCustomAction.SHUFFLE -> playerShowShuffle
    PlayerCustomAction.REPEAT -> playerShowRepeat
    PlayerCustomAction.COMMENTS -> playerCommentButtonEnabled
    PlayerCustomAction.AMBIENCE -> ambience.showInPlayer
}

/** Effective placement: an action switched off reads as hidden wherever it was last placed. */
internal fun AppSettings.effectivePositionOf(action: PlayerCustomAction): PlayerActionPosition =
    if (isActionEnabled(action)) positionOf(action) else PlayerActionPosition.HIDDEN
