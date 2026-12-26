package com.tanos.inami.model

import com.tanos.inami.model.PlayerActionPosition.BOTTOM
import com.tanos.inami.model.PlayerActionPosition.HIDDEN
import com.tanos.inami.model.PlayerActionPosition.TRACK_INFO

/** Where a preset puts each action. Whatever isn't named stays out of the player until the listener adds it. */
private class Placement(
    val like: PlayerActionPosition = BOTTOM,
    val sleepTimer: PlayerActionPosition = HIDDEN,
    val lyrics: PlayerActionPosition = BOTTOM,
    val queue: PlayerActionPosition = BOTTOM,
    val shuffle: PlayerActionPosition = BOTTOM,
    val repeat: PlayerActionPosition = HIDDEN,
)

internal fun AppSettings.expressiveLook(layout: ExpressiveLayout): AppSettings {
    val placement = layout.placement()
    return copy(
        uiPreset = UiPreset.DEFAULT,
        defaultPlayerLayout = DefaultPlayerLayout.CLASSIC,
        playerActionOrder = layout.actionOrder(),
        playerTopBarStyle = PlayerTopBarStyle.ACTIONS,
        playerTopShowBack = true,
        playerTopShowSongProperties = true,
        playerLikePosition = placement.like,
        playerSleepTimerPosition = placement.sleepTimer,
        playerLyricsPosition = placement.lyrics,
        playerQueuePosition = placement.queue,
        playerShufflePosition = placement.shuffle,
        playerRepeatPosition = placement.repeat,
        playerCommentsPosition = if (playerCommentButtonEnabled) BOTTOM else HIDDEN,
        playerCenterTrackInfo = layout == ExpressiveLayout.COOKIE || layout == ExpressiveLayout.ARCH || layout == ExpressiveLayout.DIAL,
        playerShowOneLineLyric = false,
        playerOneLineLyricsFontScalePercent = DEFAULT_PLAYER_ONE_LINE_LYRICS_FONT_SCALE_PERCENT,
        playerShowSectionSeparator = false,
        playerPlayButtonCornerRadiusDp = 36,
        playerPlayButtonWide = false,
        playerPlayButtonAnimateRadius = false,
        progressBarStyle = if (layout == ExpressiveLayout.ARCH) ProgressBarStyle.SLIM else ProgressBarStyle.WAVY,
        fluidProgressEnabled = false,
        playerStyle = PlayerStyle(
            header = if (layout == ExpressiveLayout.COOKIE) PlayerHeaderStyle.NAME_ONLY else PlayerHeaderStyle.NONE,
            remainingTime = layout == ExpressiveLayout.HEADLINE,
            outputDevicePosition = OutputDevicePosition.CENTER_TOP_BAR,
            outputDeviceOnlyWithDevices = true,
            separatedBottomActions = layout.plainActionRow,
            expressive = ExpressiveStyle(layout = layout),
        ),
    )
}

private val ExpressiveLayout.plainActionRow: Boolean
    get() = when (this) {
        ExpressiveLayout.BIG_BUTTON, ExpressiveLayout.TIDE, ExpressiveLayout.CAROUSEL,
        ExpressiveLayout.TRAIL, ExpressiveLayout.DIAL, ExpressiveLayout.ONE_LINE,
        -> true
        else -> false
    }

private fun ExpressiveLayout.placement(): Placement = when (this) {
    ExpressiveLayout.BLOCKS ->
        Placement(like = TRACK_INFO, queue = TRACK_INFO, repeat = BOTTOM, sleepTimer = BOTTOM)
    ExpressiveLayout.HEADLINE ->
        Placement(like = TRACK_INFO, queue = TRACK_INFO, lyrics = BOTTOM, repeat = BOTTOM)
    ExpressiveLayout.BIG_BUTTON, ExpressiveLayout.DIAL, ExpressiveLayout.ONE_LINE -> Placement(repeat = BOTTOM)
    ExpressiveLayout.RING, ExpressiveLayout.CAROUSEL, ExpressiveLayout.SOUND_BARS,
    ExpressiveLayout.TRAIL, ExpressiveLayout.DOTS, ExpressiveLayout.SPLIT,
    ->
        Placement(like = TRACK_INFO, repeat = BOTTOM)
    ExpressiveLayout.QUEUE_DECK -> Placement(queue = HIDDEN, repeat = BOTTOM)
    ExpressiveLayout.LOUD_LYRICS -> Placement(like = TRACK_INFO, repeat = BOTTOM)
    ExpressiveLayout.ARCH -> Placement(lyrics = HIDDEN, like = HIDDEN)
    ExpressiveLayout.SIDE_BAR -> Placement(like = TRACK_INFO, lyrics = TRACK_INFO, repeat = BOTTOM)
    ExpressiveLayout.TIDE, ExpressiveLayout.COOKIE, ExpressiveLayout.NONE -> Placement()
}

private fun ExpressiveLayout.actionOrder(): List<PlayerCustomAction> {
    val first = when (this) {
        ExpressiveLayout.COOKIE -> listOf(PlayerCustomAction.SHUFFLE, PlayerCustomAction.LYRICS, PlayerCustomAction.LIKE, PlayerCustomAction.QUEUE)
        ExpressiveLayout.QUEUE_DECK -> listOf(PlayerCustomAction.SHUFFLE, PlayerCustomAction.REPEAT, PlayerCustomAction.LYRICS, PlayerCustomAction.LIKE)
        ExpressiveLayout.SIDE_BAR -> listOf(PlayerCustomAction.LIKE, PlayerCustomAction.LYRICS, PlayerCustomAction.SHUFFLE, PlayerCustomAction.REPEAT)
        else -> listOf(PlayerCustomAction.LIKE, PlayerCustomAction.SHUFFLE, PlayerCustomAction.REPEAT, PlayerCustomAction.LYRICS)
    }
    return (first + PlayerCustomAction.entries).distinct()
}
