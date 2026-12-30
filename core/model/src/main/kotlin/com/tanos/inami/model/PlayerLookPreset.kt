package com.tanos.inami.model

enum class PlayerLookPreset(
    val title: String,
    val description: String,
    val vendor: UiPreset = UiPreset.DEFAULT,
) {
    ARTWORK_FIRST("Artwork first", "Material You card with tonal controls"),
    RING("Ring", "Round cover inside a ring you drag to seek"),
    COOKIE("Cookie", "Cover in a turning cookie that settles while paused"),
    BLOCKS("Blocks", "Colour tiles for the cover, title, time and controls"),
    HEADLINE("Headline", "The title in huge letters with the cover inside it"),
    BIG_BUTTON("Big button", "One giant play button to tap and swipe"),
    TIDE("Tide", "The page fills with colour as the song plays"),
    QUEUE_DECK("Queue deck", "A song card with the next songs right below"),
    CAROUSEL("Carousel", "Previous and next covers peeking at the sides"),
    LYRICS_FIRST("Lyrics first", "Material You with lyrics in front"),
    LOUD_LYRICS("Loud lyrics", "The line being sung fills the screen"),
    ARCH("Arch", "Cover in an arch with a floating toolbar"),
    SIDE_BAR("Side bar", "Tall cover with an upright seek bar beside it"),
    SOUND_BARS("Sound bars", "The song drawn as tall bars you can tap"),
    TRAIL("Trail", "The song as a winding path your cover walks along"),
    DOTS("Dots", "The page fills with little shapes as the song plays"),
    DIAL("Dial", "A half dial at the bottom edge for exact seeking"),
    SPLIT("Split", "The whole lower half plays and pauses"),
    ONE_LINE("One line", "Title, one line and space; tap to play, hold for buttons"),
    GLASS("Glass", "Poster cover over a flowing artwork glow, liquid-glass controls"),
    FROSTED("Frosted", "Edge-to-edge cover over its own frosted blur"),
    SPOTLIGHT("Spotlight", "Cover continuing into its colours, with a lossless tag"),
    CLASSIC("Classic", "Big cover with comments and up next a swipe away", UiPreset.CLASSIC),
    DISCOD("Minimalist", "Rounded player whose cover rests small while paused", UiPreset.DISCOD),
    ;

    val isVendor: Boolean get() = vendor != UiPreset.DEFAULT

    fun applyTo(settings: AppSettings): AppSettings {
        val comments = if (settings.playerCommentButtonEnabled) PlayerActionPosition.BOTTOM else PlayerActionPosition.HIDDEN
        return when (this) {
            ARTWORK_FIRST -> settings.materialLook(classic = true)
            LYRICS_FIRST -> settings.materialLook(classic = false)
            COOKIE, BLOCKS, HEADLINE, BIG_BUTTON, RING, TIDE,
            QUEUE_DECK, CAROUSEL, LOUD_LYRICS, ARCH, SIDE_BAR, SOUND_BARS,
            TRAIL, DOTS, DIAL, SPLIT, ONE_LINE,
            -> settings.expressiveLook(ExpressiveLayout.valueOf(name))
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
                    qualityBadge = QualityBadgeStyle.DETAILED,
                    qualityBadgePosition = QualityBadgePosition.BOTTOM,
                    remainingTime = true,
                    marqueeTitle = true,
                    outputDevicePosition = OutputDevicePosition.CENTER_TOP_BAR,
                    outputDeviceOnlyWithDevices = true,
                ),
            )
            FROSTED -> settings.appleLook(comments).let { base ->
                base.copy(
                    playerShowOneLineLyric = false,
                    playerSleepTimerPosition = PlayerActionPosition.HIDDEN,
                    playerShufflePosition = PlayerActionPosition.TRANSPORT_START,
                    playerRepeatPosition = PlayerActionPosition.TRANSPORT_END,
                    playerStyle = base.playerStyle.losslessChip().copy(
                        backdrop = PlayerBackdrop.BLUR,
                        coverStyle = PlayerCoverStyle.FULL_BLEED,
                        header = PlayerHeaderStyle.NONE,
                        titleSize = PlayerTitleSize.LARGE,
                        separatedBottomActions = true,
                        showVolumeSlider = false,
                        overflowPosition = PlayerOverflowPosition.BOTTOM,
                        qualityBadgeLook = QualityBadgeLook.TEXT,
                        outputDevicePosition = OutputDevicePosition.BOTTOM_LEFT,
                        outputDeviceLook = OutputDeviceLook.TEXT,
                        lyricLinePosition = LyricLinePosition.ABOVE_TITLE,
                        plainLayout = PlainPlayerLayout.FROSTED_STACK,
                    ),
                )
            }
            SPOTLIGHT -> settings.appleLook(comments).let { base ->
                base.copy(
                    playerShowOneLineLyric = false,
                    playerStyle = base.playerStyle.losslessChip().copy(
                        backdrop = PlayerBackdrop.MESH,
                        header = PlayerHeaderStyle.NAME_ONLY,
                        coverStyle = PlayerCoverStyle.FULL_BLEED,
                    ),
                )
            }
            CLASSIC -> settings.copy(uiPreset = vendor, progressBarStyle = ProgressBarStyle.WAVY)
            DISCOD -> settings.copy(uiPreset = vendor, progressBarStyle = ProgressBarStyle.CAPSULE)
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
internal fun AppSettings.lookIdentity(): AppSettings = copy(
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

fun AppSettings.withPlayerLookOf(source: AppSettings): AppSettings = withPlayerLook(source.toPlayerLook())
