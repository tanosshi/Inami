package com.tanos.inami.feature.shell.settings

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerTopBarStyle
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.UiPreset

fun AppSettings.applyPlayerCustomization(
    layout: DefaultPlayerLayout,
    options: PlayerPreviewOptions,
): AppSettings {
    val base = copy(
        uiPreset = UiPreset.DEFAULT,
        defaultPlayerLayout = layout,
        playerActionOrder = PlayerCustomAction.entries,
        playerTopBarStyle = PlayerTopBarStyle.ACTIONS,
        playerTopShowBack = options.showBack,
        playerTopShowSleepTimer = options.showSleepTimer,
        playerTopShowLyrics = options.showLyrics,
        playerShowLyrics = options.showLyrics,
        playerTopShowQueue = options.showQueue,
        playerShowShuffle = options.showShuffle,
        playerShowRepeat = options.showRepeat,
        playerShowLike = options.showLike,
        playerCommentButtonEnabled = options.showComments,
        playerBottomPrefAutoArtworkFallback = options.showBottomPrefAutoArtworkFallback,
    )
    return when (layout) {
        DefaultPlayerLayout.CLASSIC -> base.copy(
            progressBarStyle = ProgressBarStyle.CAPSULE,
            fluidProgressEnabled = true,
            playerLikePosition = PlayerActionPosition.TRACK_INFO,
            playerSleepTimerPosition = PlayerActionPosition.TOP_BAR,
            playerLyricsPosition = PlayerActionPosition.TOP_BAR,
            playerQueuePosition = PlayerActionPosition.TOP_BAR,
            playerShufflePosition = PlayerActionPosition.TRANSPORT_START,
            playerRepeatPosition = PlayerActionPosition.TRANSPORT_END,
            playerCommentsPosition = if (options.showComments) PlayerActionPosition.TRACK_INFO else PlayerActionPosition.HIDDEN,
            playerCenterTrackInfo = false,
            playerPlayButtonCornerRadiusDp = 36,
        )
        DefaultPlayerLayout.BOTTOM_PREF -> base.copy(
            progressBarStyle = ProgressBarStyle.SPLIT_MARKER,
            fluidProgressEnabled = false,
            playerLikePosition = PlayerActionPosition.TRANSPORT_START,
            playerSleepTimerPosition = PlayerActionPosition.BOTTOM,
            playerLyricsPosition = PlayerActionPosition.BOTTOM,
            playerQueuePosition = PlayerActionPosition.BOTTOM,
            playerShufflePosition = PlayerActionPosition.BOTTOM,
            playerRepeatPosition = PlayerActionPosition.TRANSPORT_END,
            playerCommentsPosition = if (options.showComments) PlayerActionPosition.BOTTOM else PlayerActionPosition.HIDDEN,
            playerCenterTrackInfo = true,
            playerPlayButtonCornerRadiusDp = 20,
        )
    }
}

fun AppSettings.withPlayerActionPosition(
    action: PlayerCustomAction,
    position: PlayerActionPosition,
): AppSettings {
    var updated = this
    if (position == PlayerActionPosition.TRANSPORT_START || position == PlayerActionPosition.TRANSPORT_END) {
        PlayerCustomAction.entries.filterNot { it == action }.forEach { other ->
            if (updated.positionOf(other) == position) updated = updated.setPosition(other, PlayerActionPosition.HIDDEN)
        }
    }
    return updated.setPosition(action, position).setActionVisible(action, position != PlayerActionPosition.HIDDEN)
}

fun AppSettings.movePlayerAction(action: PlayerCustomAction, direction: Int): AppSettings {
    val order = playerActionOrder.toMutableList()
    val from = order.indexOf(action)
    if (from < 0) return this
    val targetPosition = positionOf(action)
    val candidates = order.indices.filter { it != from && positionOf(order[it]) == targetPosition }
    val to = (if (direction < 0) candidates.lastOrNull { it < from } else candidates.firstOrNull { it > from })
        ?: return this
    order[from] = order[to].also { order[to] = action }
    return copy(playerActionOrder = order)
}

private fun AppSettings.setActionVisible(action: PlayerCustomAction, visible: Boolean): AppSettings = when (action) {
    PlayerCustomAction.LIKE -> copy(playerShowLike = visible)
    PlayerCustomAction.SLEEP_TIMER -> copy(playerTopShowSleepTimer = visible)
    PlayerCustomAction.LYRICS -> copy(playerTopShowLyrics = visible, playerShowLyrics = visible)
    PlayerCustomAction.QUEUE -> copy(playerTopShowQueue = visible)
    PlayerCustomAction.SHUFFLE -> copy(playerShowShuffle = visible)
    PlayerCustomAction.REPEAT -> copy(playerShowRepeat = visible)
    PlayerCustomAction.COMMENTS -> copy(playerCommentButtonEnabled = visible)
}

private fun AppSettings.setPosition(action: PlayerCustomAction, position: PlayerActionPosition): AppSettings = when (action) {
    PlayerCustomAction.LIKE -> copy(playerLikePosition = position)
    PlayerCustomAction.SLEEP_TIMER -> copy(playerSleepTimerPosition = position)
    PlayerCustomAction.LYRICS -> copy(playerLyricsPosition = position)
    PlayerCustomAction.QUEUE -> copy(playerQueuePosition = position)
    PlayerCustomAction.SHUFFLE -> copy(playerShufflePosition = position)
    PlayerCustomAction.REPEAT -> copy(playerRepeatPosition = position)
    PlayerCustomAction.COMMENTS -> copy(playerCommentsPosition = position)
}

private fun AppSettings.positionOf(action: PlayerCustomAction): PlayerActionPosition = when (action) {
    PlayerCustomAction.LIKE -> playerLikePosition
    PlayerCustomAction.SLEEP_TIMER -> playerSleepTimerPosition
    PlayerCustomAction.LYRICS -> playerLyricsPosition
    PlayerCustomAction.QUEUE -> playerQueuePosition
    PlayerCustomAction.SHUFFLE -> playerShufflePosition
    PlayerCustomAction.REPEAT -> playerRepeatPosition
    PlayerCustomAction.COMMENTS -> playerCommentsPosition
}
