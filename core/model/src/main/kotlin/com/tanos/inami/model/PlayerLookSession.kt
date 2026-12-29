package com.tanos.inami.model

data class PlayerLookSession(
    val look: PlayerLookSnapshot,
    val base: PlayerLookSnapshot? = null,
    val history: List<PlayerLookSnapshot> = emptyList(),
    val future: List<PlayerLookSnapshot> = emptyList(),
    val coalesceKey: String? = null,
) {
    val canUndo: Boolean get() = history.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()
    val edited: Boolean get() = base != null && base != look

    fun edit(key: String? = null, transform: (PlayerLookSnapshot) -> PlayerLookSnapshot): PlayerLookSession {
        val next = transform(look)
        if (next == look) return this
        val push = key == null || key != coalesceKey
        return copy(
            look = next,
            base = base ?: look,
            history = if (push) (history + look).takeLast(MAX_HISTORY) else history,
            future = emptyList(),
            coalesceKey = key,
        )
    }

    fun undo(): PlayerLookSession {
        val previous = history.lastOrNull() ?: return this
        return copy(
            look = previous,
            history = history.dropLast(1),
            future = (future + look).takeLast(MAX_HISTORY),
            coalesceKey = null,
        )
    }

    fun redo(): PlayerLookSession {
        val next = future.lastOrNull() ?: return this
        return copy(
            look = next,
            history = (history + look).takeLast(MAX_HISTORY),
            future = future.dropLast(1),
            coalesceKey = null,
        )
    }

    fun revert(): PlayerLookSession {
        val applied = base ?: return this
        if (applied == look) return copy(coalesceKey = null)
        return copy(
            look = applied,
            history = (history + look).takeLast(MAX_HISTORY),
            future = emptyList(),
            coalesceKey = null,
        )
    }

    fun restartedAt(applied: PlayerLookSnapshot): PlayerLookSession =
        PlayerLookSession(look = applied, base = applied)

    companion object {
        const val MAX_HISTORY = 10

        fun startingAt(applied: PlayerLookSnapshot): PlayerLookSession =
            PlayerLookSession(look = applied, base = applied)
    }
}

enum class PlayerLookArea { LAYOUT, COVER, DETAILS, PROGRESS, CONTROLS, TOP_BAR, BOTTOM, ACTIONS, OPTIONS }

enum class PlayerLookField(val area: PlayerLookArea, val read: (PlayerLookSnapshot) -> Any?) {
    UI_PRESET(PlayerLookArea.OPTIONS, { it.uiPreset }),
    VENDOR_ANIMATION_SPEED(PlayerLookArea.OPTIONS, { it.vendorAnimationSpeed }),
    DISCOD_SHRINK_COVER(PlayerLookArea.OPTIONS, { it.discodShrinkCoverOnPause }),
    CLASSIC_PLAYER_STYLE(PlayerLookArea.OPTIONS, { it.classicPlayerStyle }),

    EXPRESSIVE_LAYOUT(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.layout }),
    EXPRESSIVE_SECTIONS(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.sectionOrder }),
    EXPRESSIVE_COLOUR(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.tone }),
    EXPRESSIVE_SHAPE(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.shape }),
    EXPRESSIVE_MORPH(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.morph }),
    EXPRESSIVE_MIRRORED(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.mirrored }),
    EXPRESSIVE_PICTURE_SIZE(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.pictureSizePercent }),
    EXPRESSIVE_TEXT_SIZE(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.textSizePercent }),
    EXPRESSIVE_CONTROL_SIZE(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.controlSizePercent }),
    EXPRESSIVE_BARS(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.barCount }),
    EXPRESSIVE_HIDE_BUTTONS(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.hideButtons }),
    EXPRESSIVE_TOUCH_SEEK(PlayerLookArea.LAYOUT, { it.playerStyle.expressive.touchSeek }),

    DEFAULT_PLAYER_LAYOUT(PlayerLookArea.COVER, { it.defaultPlayerLayout }),
    COVER_STYLE(PlayerLookArea.COVER, { it.playerStyle.coverStyle }),
    COVER_SHAPE(PlayerLookArea.COVER, { it.playerStyle.coverShape }),
    ROTATE_COVER(PlayerLookArea.COVER, { it.playerStyle.coverSpin.enabled }),
    COVER_TURNING_PART(PlayerLookArea.COVER, { it.playerStyle.coverSpin.part }),
    COVER_TURNS_PER_MINUTE(PlayerLookArea.COVER, { it.playerStyle.coverSpin.turnsPerMinute }),
    COVER_WHEN_PAUSED(PlayerLookArea.COVER, { it.playerStyle.coverSpin.onPause }),
    COVER_DIRECTION(PlayerLookArea.COVER, { it.playerStyle.coverSpin.direction }),
    COVER_FADE(PlayerLookArea.COVER, { it.playerStyle.coverFadePercent }),
    BACKDROP(PlayerLookArea.COVER, { it.playerStyle.backdrop }),
    BLUR(PlayerLookArea.COVER, { it.playerStyle.blurPercent }),
    DIM(PlayerLookArea.COVER, { it.playerStyle.dimPercent }),
    FLOWING_MOTION(PlayerLookArea.COVER, { it.playerStyle.animatedBackdrop }),
    ARTWORK_TAP_SHOWS_LYRICS(PlayerLookArea.COVER, { it.playerArtworkTapShowsLyrics }),
    ALWAYS_SHOW_LYRICS(PlayerLookArea.COVER, { it.playerAlwaysShowLyrics }),

    TITLE_SIZE(PlayerLookArea.DETAILS, { it.playerStyle.titleSize }),
    MARQUEE_TITLE(PlayerLookArea.DETAILS, { it.playerStyle.marqueeTitle }),
    CENTER_TRACK_INFO(PlayerLookArea.DETAILS, { it.playerCenterTrackInfo }),
    ONE_LINE_LYRIC(PlayerLookArea.DETAILS, { it.playerShowOneLineLyric }),
    ONE_LINE_LYRIC_SCALE(PlayerLookArea.DETAILS, { it.playerOneLineLyricsFontScalePercent }),
    LYRIC_LINE_POSITION(PlayerLookArea.DETAILS, { it.playerStyle.lyricLinePosition }),
    SECTION_SEPARATOR(PlayerLookArea.DETAILS, { it.playerShowSectionSeparator }),
    HEADER_STYLE(PlayerLookArea.DETAILS, { it.playerStyle.header }),
    HEADER_SCALE(PlayerLookArea.DETAILS, { it.playerStyle.headerScalePercent }),
    HEADER_WEIGHT(PlayerLookArea.DETAILS, { it.playerStyle.headerWeight }),

    PROGRESS_BAR_STYLE(PlayerLookArea.PROGRESS, { it.progressBarStyle }),
    FLUID_PROGRESS(PlayerLookArea.PROGRESS, { it.fluidProgressEnabled }),
    REMAINING_TIME(PlayerLookArea.PROGRESS, { it.playerStyle.remainingTime }),
    PROGRESS_MICRO_TRANSITIONS(PlayerLookArea.PROGRESS, { it.playerStyle.microTransitions }),
    QUALITY_BADGE(PlayerLookArea.PROGRESS, { it.playerStyle.qualityBadge }),
    QUALITY_BADGE_POSITION(PlayerLookArea.PROGRESS, { it.playerStyle.qualityBadgePosition }),
    QUALITY_BADGE_LOOK(PlayerLookArea.PROGRESS, { it.playerStyle.qualityBadgeLook }),
    QUALITY_BADGE_SOURCE(PlayerLookArea.PROGRESS, { it.playerStyle.qualityBadgeSource }),

    CONTROL_STYLE(PlayerLookArea.CONTROLS, { it.playerStyle.controlStyle }),
    PLAY_BUTTON_STYLE(PlayerLookArea.CONTROLS, { it.playerStyle.playButtonStyle }),
    PLAY_BUTTON_RADIUS(PlayerLookArea.CONTROLS, { it.playerPlayButtonCornerRadiusDp }),
    PLAY_BUTTON_WIDE(PlayerLookArea.CONTROLS, { it.playerPlayButtonWide }),
    PLAY_BUTTON_MORPH(PlayerLookArea.CONTROLS, { it.playerPlayButtonAnimateRadius }),
    PLAY_BUTTON_PLAYING_RADIUS(PlayerLookArea.CONTROLS, { it.playerPlayButtonPlayingRadiusDp }),
    TRANSPORT_ICONS(PlayerLookArea.CONTROLS, { it.playerStyle.transportIcons }),
    TRANSPORT_SHAPE(PlayerLookArea.CONTROLS, { it.playerStyle.transportShape }),
    VOLUME_SLIDER(PlayerLookArea.CONTROLS, { it.playerStyle.showVolumeSlider }),
    PLAIN_LAYOUT(PlayerLookArea.CONTROLS, { it.playerStyle.plainLayout }),

    TOP_BAR_STYLE(PlayerLookArea.TOP_BAR, { it.playerTopBarStyle }),
    DRAG_HANDLE(PlayerLookArea.TOP_BAR, { it.playerShowDragHandle }),
    TOP_BACK(PlayerLookArea.TOP_BAR, { it.playerTopShowBack }),
    TOP_SONG_PROPERTIES(PlayerLookArea.TOP_BAR, { it.playerTopShowSongProperties }),
    TOP_SLEEP_TIMER(PlayerLookArea.TOP_BAR, { it.playerTopShowSleepTimer }),
    TOP_LYRICS(PlayerLookArea.TOP_BAR, { it.playerTopShowLyrics }),
    TOP_QUEUE(PlayerLookArea.TOP_BAR, { it.playerTopShowQueue }),
    LYRICS_ENABLED(PlayerLookArea.TOP_BAR, { it.playerShowLyrics }),
    COMMENTS(PlayerLookArea.TOP_BAR, { it.playerCommentButtonEnabled }),
    OVERFLOW_POSITION(PlayerLookArea.TOP_BAR, { it.playerStyle.overflowPosition }),
    SPEED_AND_PITCH(PlayerLookArea.TOP_BAR, { it.playerStyle.showSpeedNote }),
    SPEED_AND_PITCH_PILL(PlayerLookArea.TOP_BAR, { it.playerStyle.speedNoteInPill }),

    OUTPUT_DEVICE(PlayerLookArea.BOTTOM, { it.playerStyle.showOutputDevice }),
    OUTPUT_DEVICE_POSITION(PlayerLookArea.BOTTOM, { it.playerStyle.outputDevicePosition }),
    OUTPUT_DEVICE_LOOK(PlayerLookArea.BOTTOM, { it.playerStyle.outputDeviceLook }),
    OUTPUT_DEVICE_ONLY_WITH_DEVICES(PlayerLookArea.BOTTOM, { it.playerStyle.outputDeviceOnlyWithDevices }),
    SEPARATED_BOTTOM_ACTIONS(PlayerLookArea.BOTTOM, { it.playerStyle.separatedBottomActions }),
    BOTTOM_AUTO_ARTWORK_FALLBACK(PlayerLookArea.BOTTOM, { it.playerBottomPrefAutoArtworkFallback }),

    SHUFFLE(PlayerLookArea.ACTIONS, { it.playerShowShuffle }),
    REPEAT(PlayerLookArea.ACTIONS, { it.playerShowRepeat }),
    LIKE(PlayerLookArea.ACTIONS, { it.playerShowLike }),
    SHARE(PlayerLookArea.ACTIONS, { it.playerShowShare }),
    DOWNLOAD(PlayerLookArea.ACTIONS, { it.playerShowDownload }),
    LIKE_POSITION(PlayerLookArea.ACTIONS, { it.playerLikePosition }),
    SLEEP_TIMER_POSITION(PlayerLookArea.ACTIONS, { it.playerSleepTimerPosition }),
    LYRICS_POSITION(PlayerLookArea.ACTIONS, { it.playerLyricsPosition }),
    QUEUE_POSITION(PlayerLookArea.ACTIONS, { it.playerQueuePosition }),
    SHUFFLE_POSITION(PlayerLookArea.ACTIONS, { it.playerShufflePosition }),
    REPEAT_POSITION(PlayerLookArea.ACTIONS, { it.playerRepeatPosition }),
    COMMENTS_POSITION(PlayerLookArea.ACTIONS, { it.playerCommentsPosition }),
    AMBIENCE_POSITION(PlayerLookArea.ACTIONS, { it.playerAmbiencePosition }),
    ACTION_ORDER(PlayerLookArea.ACTIONS, { it.playerActionOrder }),
    ;

    companion object {
        fun of(area: PlayerLookArea): List<PlayerLookField> = entries.filter { it.area == area }
    }
}

private val SnapshotDefaults = PlayerLookSnapshot()

fun PlayerLookSnapshot.fieldIsDefault(field: PlayerLookField): Boolean =
    field.read(this) == field.read(SnapshotDefaults)

private val ChosenInGallery = setOf(PlayerLookField.UI_PRESET, PlayerLookField.EXPRESSIVE_LAYOUT)

/** The skin itself is chosen in the gallery, so resetting a section never counts or changes it. */
fun PlayerLookSnapshot.sectionIsDefault(area: PlayerLookArea): Boolean =
    PlayerLookField.of(area).none { it !in ChosenInGallery && !fieldIsDefault(it) }

fun PlayerLookField.label(): String = name.lowercase().split('_').joinToString(" ").replaceFirstChar { it.uppercase() }

private fun Any?.readable(): String = when (this) {
    null -> "off"
    is Boolean -> if (this) "on" else "off"
    is Enum<*> -> name.lowercase().split('_').joinToString(" ").replaceFirstChar { it.uppercase() }
    else -> toString()
}

fun PlayerLookSnapshot.changeFrom(previous: PlayerLookSnapshot): String? {
    if (this == previous) return null
    val changed = PlayerLookField.entries.filter { it.read(this) != it.read(previous) }
    val first = changed.firstOrNull() ?: return "Look change"
    val head = "${first.label()}: ${first.read(this).readable()}"
    return if (changed.size == 1) head else "$head +${changed.size - 1} more"
}

fun PlayerLookSnapshot.resetArea(area: PlayerLookArea): PlayerLookSnapshot {
    val d = SnapshotDefaults
    val s = playerStyle
    return when (area) {
        PlayerLookArea.LAYOUT -> copy(playerStyle = s.copy(expressive = s.expressive.reset()))
        PlayerLookArea.OPTIONS -> copy(
            vendorAnimationSpeed = d.vendorAnimationSpeed,
            discodShrinkCoverOnPause = d.discodShrinkCoverOnPause,
            classicPlayerStyle = d.classicPlayerStyle,
        )
        PlayerLookArea.COVER -> copy(
            defaultPlayerLayout = d.defaultPlayerLayout,
            playerArtworkTapShowsLyrics = d.playerArtworkTapShowsLyrics,
            playerAlwaysShowLyrics = d.playerAlwaysShowLyrics,
            playerStyle = s.copy(
                coverStyle = d.playerStyle.coverStyle,
                coverShape = d.playerStyle.coverShape,
                coverSpin = d.playerStyle.coverSpin,
                coverFadePercent = d.playerStyle.coverFadePercent,
                backdrop = d.playerStyle.backdrop,
                blurPercent = d.playerStyle.blurPercent,
                dimPercent = d.playerStyle.dimPercent,
                animatedBackdrop = d.playerStyle.animatedBackdrop,
            ),
        )
        PlayerLookArea.DETAILS -> copy(
            playerCenterTrackInfo = d.playerCenterTrackInfo,
            playerShowOneLineLyric = d.playerShowOneLineLyric,
            playerOneLineLyricsFontScalePercent = d.playerOneLineLyricsFontScalePercent,
            playerShowSectionSeparator = d.playerShowSectionSeparator,
            playerStyle = s.copy(
                titleSize = d.playerStyle.titleSize,
                marqueeTitle = d.playerStyle.marqueeTitle,
                lyricLinePosition = d.playerStyle.lyricLinePosition,
                header = d.playerStyle.header,
                headerScalePercent = d.playerStyle.headerScalePercent,
                headerWeight = d.playerStyle.headerWeight,
            ),
        )
        PlayerLookArea.PROGRESS -> copy(
            progressBarStyle = d.progressBarStyle,
            fluidProgressEnabled = d.fluidProgressEnabled,
            playerStyle = s.copy(
                remainingTime = d.playerStyle.remainingTime,
                microTransitions = d.playerStyle.microTransitions,
                qualityBadge = d.playerStyle.qualityBadge,
                qualityBadgePosition = d.playerStyle.qualityBadgePosition,
                qualityBadgeLook = d.playerStyle.qualityBadgeLook,
                qualityBadgeSource = d.playerStyle.qualityBadgeSource,
            ),
        )
        PlayerLookArea.CONTROLS -> copy(
            playerPlayButtonCornerRadiusDp = d.playerPlayButtonCornerRadiusDp,
            playerPlayButtonWide = d.playerPlayButtonWide,
            playerPlayButtonAnimateRadius = d.playerPlayButtonAnimateRadius,
            playerPlayButtonPlayingRadiusDp = d.playerPlayButtonPlayingRadiusDp,
            playerStyle = s.copy(
                controlStyle = d.playerStyle.controlStyle,
                playButtonStyle = d.playerStyle.playButtonStyle,
                transportIcons = d.playerStyle.transportIcons,
                transportShape = d.playerStyle.transportShape,
                showVolumeSlider = d.playerStyle.showVolumeSlider,
                plainLayout = d.playerStyle.plainLayout,
            ),
        )
        PlayerLookArea.TOP_BAR -> copy(
            playerTopBarStyle = d.playerTopBarStyle,
            playerShowDragHandle = d.playerShowDragHandle,
            playerTopShowBack = d.playerTopShowBack,
            playerTopShowSongProperties = d.playerTopShowSongProperties,
            playerTopShowSleepTimer = d.playerTopShowSleepTimer,
            playerTopShowLyrics = d.playerTopShowLyrics,
            playerTopShowQueue = d.playerTopShowQueue,
            playerShowLyrics = d.playerShowLyrics,
            playerCommentButtonEnabled = d.playerCommentButtonEnabled,
            playerStyle = s.copy(
                overflowPosition = d.playerStyle.overflowPosition,
                showSpeedNote = d.playerStyle.showSpeedNote,
                speedNoteInPill = d.playerStyle.speedNoteInPill,
            ),
        )
        PlayerLookArea.BOTTOM -> copy(
            playerBottomPrefAutoArtworkFallback = d.playerBottomPrefAutoArtworkFallback,
            playerStyle = s.copy(
                showOutputDevice = d.playerStyle.showOutputDevice,
                outputDevicePosition = d.playerStyle.outputDevicePosition,
                outputDeviceLook = d.playerStyle.outputDeviceLook,
                outputDeviceOnlyWithDevices = d.playerStyle.outputDeviceOnlyWithDevices,
                separatedBottomActions = d.playerStyle.separatedBottomActions,
            ),
        )
        PlayerLookArea.ACTIONS -> copy(
            playerShowShuffle = d.playerShowShuffle,
            playerShowRepeat = d.playerShowRepeat,
            playerShowLike = d.playerShowLike,
            playerShowShare = d.playerShowShare,
            playerShowDownload = d.playerShowDownload,
            playerAmbiencePosition = d.playerAmbiencePosition,
            playerActionOrder = d.playerActionOrder,
            playerLikePosition = d.playerLikePosition,
            playerSleepTimerPosition = d.playerSleepTimerPosition,
            playerLyricsPosition = d.playerLyricsPosition,
            playerQueuePosition = d.playerQueuePosition,
            playerShufflePosition = d.playerShufflePosition,
            playerRepeatPosition = d.playerRepeatPosition,
            playerCommentsPosition = d.playerCommentsPosition,
        )
    }
}
