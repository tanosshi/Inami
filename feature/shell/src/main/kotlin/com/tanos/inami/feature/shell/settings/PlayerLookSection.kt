package com.tanos.inami.feature.shell.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Dashboard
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
import com.tanos.inami.model.PlayerLookArea
import com.tanos.inami.model.PlayerLookSnapshot

internal enum class PlayerLookSection(
    val title: String,
    val icon: ImageVector,
    val area: PlayerLookArea,
    val summary: String,
) {
    LAYOUT("Layout", Icons.Filled.Dashboard, PlayerLookArea.LAYOUT, "Shape, size, colour and order"),
    COVER("Cover", Icons.Filled.Album, PlayerLookArea.COVER, "Artwork, background and lyrics"),
    DETAILS("Details", Icons.Filled.TextFields, PlayerLookArea.DETAILS, "Title, artist, lyric line and header"),
    PROGRESS("Progress", Icons.Filled.LinearScale, PlayerLookArea.PROGRESS, "Seek bar, time and quality tag"),
    CONTROLS("Controls", Icons.Filled.PlayCircle, PlayerLookArea.CONTROLS, "Play, skip and volume"),
    TOP_BAR("Top bar", Icons.Filled.VerticalAlignTop, PlayerLookArea.TOP_BAR, "What sits above the cover"),
    BOTTOM("Bottom row", Icons.Filled.VerticalAlignBottom, PlayerLookArea.BOTTOM, "Output device and the buttons below"),
    ACTIONS("Actions", Icons.Filled.Apps, PlayerLookArea.ACTIONS, "Drag each button to its place"),
    OPTIONS("Options", Icons.Filled.Tune, PlayerLookArea.OPTIONS, "What this player can change"),
    ;

    /** Its place in the row of tabs, which is not the order of the entries. */
    val tabOrder: Int get() = expressiveSections.indexOf(this)

    companion object {
        private val playerSections = listOf(TOP_BAR, COVER, DETAILS, PROGRESS, CONTROLS, BOTTOM, ACTIONS)
        private val expressiveSections = listOf(LAYOUT) + playerSections

        fun playerSections(expressive: Boolean): List<PlayerLookSection> = if (expressive) expressiveSections else playerSections
    }
}

internal const val DragHandleHint = "The small bar above the player that hints it can be swiped down"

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

/** The board row that shows an action: both title sides share one row, both play sides share another. */
internal fun PlayerActionPosition.boardSlot(): PlayerActionPosition = when (this) {
    PlayerActionPosition.TRACK_INFO_START -> PlayerActionPosition.TRACK_INFO
    PlayerActionPosition.TRANSPORT_END -> PlayerActionPosition.TRANSPORT_START
    else -> this
}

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

private fun PlayerLookSnapshot.withFlag(action: PlayerCustomAction, enabled: Boolean): PlayerLookSnapshot =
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

private fun PlayerLookSnapshot.withRawPosition(action: PlayerCustomAction, position: PlayerActionPosition): PlayerLookSnapshot =
    when (action) {
        PlayerCustomAction.LIKE -> copy(playerLikePosition = position)
        PlayerCustomAction.SLEEP_TIMER -> copy(playerSleepTimerPosition = position)
        PlayerCustomAction.LYRICS -> copy(playerLyricsPosition = position)
        PlayerCustomAction.QUEUE -> copy(playerQueuePosition = position)
        PlayerCustomAction.SHUFFLE -> copy(playerShufflePosition = position)
        PlayerCustomAction.REPEAT -> copy(playerRepeatPosition = position)
        PlayerCustomAction.COMMENTS -> copy(playerCommentsPosition = position)
        PlayerCustomAction.AMBIENCE -> copy(playerAmbiencePosition = position)
    }

internal fun PlayerLookSnapshot.effectivePositionOf(action: PlayerCustomAction): PlayerActionPosition =
    if (isActionOn(action)) positionOf(action) else PlayerActionPosition.HIDDEN

private val FactoryLook = PlayerLookSnapshot()

/** Where [action] lands when it comes back on: its last real place, else its factory place, else beside the title. */
internal fun PlayerLookSnapshot.restingLaneOf(action: PlayerCustomAction): PlayerActionPosition =
    positionOf(action).takeIf { it != PlayerActionPosition.HIDDEN }
        ?: FactoryLook.positionOf(action).takeIf { it != PlayerActionPosition.HIDDEN }
        ?: PlayerActionPosition.TRACK_INFO

/** Off and "Hide it" are one state: the flag goes off and the last place is kept for the way back. */
internal fun PlayerLookSnapshot.withActionEnabled(action: PlayerCustomAction, enabled: Boolean): PlayerLookSnapshot =
    when {
        action == PlayerCustomAction.AMBIENCE -> this
        !enabled -> withFlag(action, false)
        isActionOn(action) && positionOf(action) != PlayerActionPosition.HIDDEN -> this
        else -> withPosition(action, restingLaneOf(action))
    }

private fun PlayerActionPosition.otherTransportSide(): PlayerActionPosition =
    if (this == PlayerActionPosition.TRANSPORT_START) PlayerActionPosition.TRANSPORT_END else PlayerActionPosition.TRANSPORT_START

private fun PlayerLookSnapshot.visibleOccupantOf(position: PlayerActionPosition, except: PlayerCustomAction): PlayerCustomAction? =
    PlaceableActions.firstOrNull { it != except && effectivePositionOf(it) == position }

/**
 * Turns [action] on and puts it in [position] in one step. A transport side draws one action, so a visible action
 * already there moves to the bottom row; hidden actions never get displaced. With [preferFreeSide] a drop on the
 * combined "beside play" row takes whichever side is free.
 */
internal fun PlayerLookSnapshot.withPosition(
    action: PlayerCustomAction,
    position: PlayerActionPosition,
    preferFreeSide: Boolean = false,
): PlayerLookSnapshot {
    if (action == PlayerCustomAction.AMBIENCE) return withRawPosition(action, position)
    if (position == PlayerActionPosition.HIDDEN) return withActionEnabled(action, false)
    val side = if (
        preferFreeSide && position.isTransportSide() &&
        visibleOccupantOf(position, action) != null &&
        visibleOccupantOf(position.otherTransportSide(), action) == null
    ) {
        position.otherTransportSide()
    } else {
        position
    }
    val placed = withFlag(action, true).withRawPosition(action, side)
    if (!side.isTransportSide()) return placed
    val occupant = placed.visibleOccupantOf(side, action) ?: return placed
    return placed.withRawPosition(occupant, PlayerActionPosition.BOTTOM)
}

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
    PlayerCustomAction.AMBIENCE -> ambienceInPlayer
}

internal fun AppSettings.effectivePositionOf(action: PlayerCustomAction): PlayerActionPosition =
    if (isActionEnabled(action)) positionOf(action) else PlayerActionPosition.HIDDEN
