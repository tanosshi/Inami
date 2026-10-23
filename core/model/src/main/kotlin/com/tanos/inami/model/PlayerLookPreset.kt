package com.tanos.inami.model

enum class PlayerLookPreset(
    val title: String,
    val description: String,
    val vendor: UiPreset = UiPreset.DEFAULT,
) {
    ARTWORK_FIRST("Artwork first", "Material You card with tonal controls"),
    LYRICS_FIRST("Lyrics first", "Material You with lyrics in front"),
    GLASS("Glass", "Poster cover over a flowing artwork glow, liquid-glass controls"),
    FROSTED("Frosted", "Edge-to-edge cover over its own frosted blur"),
    SPOTLIGHT("Spotlight", "Cover continuing into its colours, with a lossless tag"),
    SPOTIFY("Spotify", "Spotify's player in its own colours and type", UiPreset.SPOTIFY),
    YOUTUBE_MUSIC("YouTube Music", "YouTube Music's player with comments and up next", UiPreset.YOUTUBE_MUSIC),
    SAMSUNG_MUSIC("Samsung Music", "One UI player whose cover rests small while paused", UiPreset.SAMSUNG_MUSIC),
    ;

    val isVendor: Boolean get() = vendor != UiPreset.DEFAULT

    fun applyTo(settings: AppSettings): AppSettings {
        val comments = if (settings.playerCommentButtonEnabled) PlayerActionPosition.BOTTOM else PlayerActionPosition.HIDDEN
        return when (this) {
            ARTWORK_FIRST -> settings.materialLook(classic = true)
            LYRICS_FIRST -> settings.materialLook(classic = false)
            GLASS -> settings.copy(
                uiPreset = UiPreset.DEFAULT,
                defaultPlayerLayout = DefaultPlayerLayout.CLASSIC,
                playerActionOrder = PlayerCustomAction.entries,
                playerTopBarStyle = PlayerTopBarStyle.ACTIONS,
                playerTopShowBack = true,
                playerTopShowSongProperties = true,
                playerLikePosition = PlayerActionPosition.TRACK_INFO,
                playerLyricsPosition = PlayerActionPosition.TRACK_INFO,
                playerSleepTimerPosition = PlayerActionPosition.HIDDEN,
                playerQueuePosition = PlayerActionPosition.HIDDEN,
                playerShufflePosition = PlayerActionPosition.BOTTOM,
                playerRepeatPosition = PlayerActionPosition.BOTTOM,
                playerCommentsPosition = comments,
                playerCenterTrackInfo = false,
                playerShowOneLineLyric = false,
                playerOneLineLyricsFontScalePercent = DEFAULT_PLAYER_ONE_LINE_LYRICS_FONT_SCALE_PERCENT,
                playerShowSectionSeparator = false,
                playerPlayButtonWide = false,
                playerPlayButtonAnimateRadius = false,
                playerPlayButtonCornerRadiusDp = 36,
                progressBarStyle = ProgressBarStyle.RIBBON,
                fluidProgressEnabled = true,
                playerStyle = PlayerStyle(
                    backdrop = PlayerBackdrop.FLUID,
                    coverStyle = PlayerCoverStyle.FULL_BLEED,
                    coverFadePercent = 38,
                    dimPercent = 0,
                    animatedBackdrop = true,
                    controlStyle = PlayerControlStyle.GLASS,
                    playButtonStyle = PlayButtonStyle.PILL,
                    header = PlayerHeaderStyle.NOW_PLAYING,
                    qualityBadge = QualityBadgeStyle.DETAILED,
                    qualityBadgePosition = QualityBadgePosition.BOTTOM,
                    remainingTime = true,
                    marqueeTitle = true,
                ),
            )
            FROSTED -> settings.appleLook(comments).let { base ->
                base.copy(
                    playerShowOneLineLyric = false,
                    playerStyle = base.playerStyle.losslessChip().copy(
                        backdrop = PlayerBackdrop.BLUR,
                        coverStyle = PlayerCoverStyle.FULL_BLEED,
                        header = PlayerHeaderStyle.PLAYING_FROM,
                        separatedBottomActions = true,
                    ),
                )
            }
            SPOTLIGHT -> settings.appleLook(comments).let { base ->
                base.copy(
                    playerShowOneLineLyric = false,
                    playerStyle = base.playerStyle.losslessChip().copy(
                        backdrop = PlayerBackdrop.MESH,
                        coverStyle = PlayerCoverStyle.FULL_BLEED,
                    ),
                )
            }
            SPOTIFY, YOUTUBE_MUSIC -> settings.copy(uiPreset = vendor, progressBarStyle = ProgressBarStyle.ROUNDED)
            SAMSUNG_MUSIC -> settings.copy(uiPreset = vendor, progressBarStyle = ProgressBarStyle.CAPSULE)
        }
    }

    fun matches(settings: AppSettings): Boolean {
        val applied = applyTo(settings)
        return if (isVendor) {
            settings.uiPreset == vendor && settings.progressBarStyle == applied.progressBarStyle
        } else {
            applied.lookIdentity() == settings.lookIdentity()
        }
    }

    companion object {
        fun detect(settings: AppSettings): PlayerLookPreset? = entries.firstOrNull { it.matches(settings) }
    }
}

/**
 * The look with values that change nothing on screen set aside: where Comments sits follows the comment button
 * setting outside Player look, and the lyric line's position only matters while the line is shown.
 */
private fun AppSettings.lookIdentity(): AppSettings = copy(
    playerCommentsPosition = PlayerActionPosition.HIDDEN,
    playerStyle = if (playerShowOneLineLyric) playerStyle else playerStyle.copy(lyricLinePosition = LyricLinePosition.ABOVE_TITLE),
)

private fun AppSettings.materialLook(classic: Boolean): AppSettings {
    val utility = if (classic) PlayerActionPosition.TOP_BAR else PlayerActionPosition.BOTTOM
    return copy(
        uiPreset = UiPreset.DEFAULT,
        defaultPlayerLayout = if (classic) DefaultPlayerLayout.CLASSIC else DefaultPlayerLayout.BOTTOM_PREF,
        playerActionOrder = PlayerCustomAction.entries,
        playerTopBarStyle = PlayerTopBarStyle.ACTIONS,
        playerTopShowBack = true,
        playerTopShowSongProperties = true,
        progressBarStyle = if (classic) ProgressBarStyle.CAPSULE else ProgressBarStyle.SPLIT_MARKER,
        fluidProgressEnabled = classic,
        playerLikePosition = if (classic) PlayerActionPosition.TRACK_INFO else PlayerActionPosition.TRANSPORT_START,
        playerSleepTimerPosition = utility,
        playerLyricsPosition = utility,
        playerQueuePosition = utility,
        playerShufflePosition = if (classic) PlayerActionPosition.TRANSPORT_START else PlayerActionPosition.BOTTOM,
        playerRepeatPosition = PlayerActionPosition.TRANSPORT_END,
        playerCommentsPosition = when {
            !playerCommentButtonEnabled -> PlayerActionPosition.HIDDEN
            classic -> PlayerActionPosition.TRACK_INFO
            else -> PlayerActionPosition.BOTTOM
        },
        playerCenterTrackInfo = !classic,
        playerShowOneLineLyric = true,
        playerOneLineLyricsFontScalePercent = DEFAULT_PLAYER_ONE_LINE_LYRICS_FONT_SCALE_PERCENT,
        playerShowSectionSeparator = false,
        playerPlayButtonCornerRadiusDp = if (classic) 36 else 20,
        playerPlayButtonWide = false,
        playerPlayButtonAnimateRadius = false,
        playerStyle = PlayerStyle(),
    )
}

private fun AppSettings.appleLook(comments: PlayerActionPosition): AppSettings = copy(
    uiPreset = UiPreset.DEFAULT,
    defaultPlayerLayout = DefaultPlayerLayout.CLASSIC,
    playerActionOrder = PlayerCustomAction.entries,
    playerTopBarStyle = PlayerTopBarStyle.ACTIONS,
    playerTopShowBack = false,
    playerTopShowSongProperties = true,
    playerLikePosition = PlayerActionPosition.TRACK_INFO,
    playerLyricsPosition = PlayerActionPosition.BOTTOM,
    playerSleepTimerPosition = PlayerActionPosition.BOTTOM,
    playerQueuePosition = PlayerActionPosition.BOTTOM,
    playerShufflePosition = PlayerActionPosition.HIDDEN,
    playerRepeatPosition = PlayerActionPosition.HIDDEN,
    playerCommentsPosition = comments,
    playerCenterTrackInfo = false,
    playerShowOneLineLyric = true,
    playerOneLineLyricsFontScalePercent = DEFAULT_PLAYER_ONE_LINE_LYRICS_FONT_SCALE_PERCENT,
    playerShowSectionSeparator = false,
    playerPlayButtonWide = false,
    playerPlayButtonAnimateRadius = false,
    progressBarStyle = ProgressBarStyle.SLIM,
    fluidProgressEnabled = true,
    playerStyle = PlayerStyle(
        dimPercent = 0,
        controlStyle = PlayerControlStyle.PLAIN,
        playButtonStyle = PlayButtonStyle.GLYPH,
        transportIcons = TransportIconStyle.SEEK,
        overflowPosition = PlayerOverflowPosition.TRACK_INFO,
        showVolumeSlider = true,
        remainingTime = true,
        marqueeTitle = true,
        showOutputDevice = true,
        lyricLinePosition = LyricLinePosition.ABOVE_PROGRESS,
    ),
)

/** A lossless tag under the progress bar, as a tonal chip. */
private fun PlayerStyle.losslessChip(): PlayerStyle = copy(
    qualityBadge = QualityBadgeStyle.LOSSLESS,
    qualityBadgePosition = QualityBadgePosition.UNDER_PROGRESS,
    qualityBadgeLook = QualityBadgeLook.CHIP,
)

fun AppSettings.withPlayerLookOf(source: AppSettings): AppSettings = copy(
    uiPreset = source.uiPreset,
    defaultPlayerLayout = source.defaultPlayerLayout,
    progressBarStyle = source.progressBarStyle,
    fluidProgressEnabled = source.fluidProgressEnabled,
    playerTopBarStyle = source.playerTopBarStyle,
    playerTopShowBack = source.playerTopShowBack,
    playerTopShowSongProperties = source.playerTopShowSongProperties,
    playerTopShowSleepTimer = source.playerTopShowSleepTimer,
    playerTopShowLyrics = source.playerTopShowLyrics,
    playerTopShowQueue = source.playerTopShowQueue,
    playerShowShuffle = source.playerShowShuffle,
    playerShowRepeat = source.playerShowRepeat,
    playerShowLike = source.playerShowLike,
    playerShowLyrics = source.playerShowLyrics,
    playerCommentButtonEnabled = source.playerCommentButtonEnabled,
    playerBottomPrefAutoArtworkFallback = source.playerBottomPrefAutoArtworkFallback,
    playerLikePosition = source.playerLikePosition,
    playerSleepTimerPosition = source.playerSleepTimerPosition,
    playerLyricsPosition = source.playerLyricsPosition,
    playerQueuePosition = source.playerQueuePosition,
    playerShufflePosition = source.playerShufflePosition,
    playerRepeatPosition = source.playerRepeatPosition,
    playerCommentsPosition = source.playerCommentsPosition,
    playerArtworkTapShowsLyrics = source.playerArtworkTapShowsLyrics,
    playerAlwaysShowLyrics = source.playerAlwaysShowLyrics,
    playerCenterTrackInfo = source.playerCenterTrackInfo,
    playerPlayButtonCornerRadiusDp = source.playerPlayButtonCornerRadiusDp,
    playerPlayButtonWide = source.playerPlayButtonWide,
    playerPlayButtonAnimateRadius = source.playerPlayButtonAnimateRadius,
    playerPlayButtonPlayingRadiusDp = source.playerPlayButtonPlayingRadiusDp,
    playerShowOneLineLyric = source.playerShowOneLineLyric,
    playerOneLineLyricsFontScalePercent = source.playerOneLineLyricsFontScalePercent,
    playerShowSectionSeparator = source.playerShowSectionSeparator,
    playerShowDragHandle = source.playerShowDragHandle,
    playerActionOrder = source.playerActionOrder,
    playerStyle = source.playerStyle,
)
