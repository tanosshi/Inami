package com.tanos.inami.model

/**
 * One editing session over a look. Pure: [edit] returns a new session, [undo] walks back exactly one change, and
 * [revert] returns to whatever was applied (a preset or a saved look) without losing the undo trail.
 */
data class PlayerLookSession(
    val look: PlayerLookSnapshot,
    val base: PlayerLookSnapshot? = null,
    /** Older looks, newest last, capped at [MAX_HISTORY]. */
    val history: List<PlayerLookSnapshot> = emptyList(),
    val coalesceKey: String? = null,
) {
    val canUndo: Boolean get() = history.isNotEmpty()
    val edited: Boolean get() = base != null && base != look

    /**
     * Applies [transform]. Consecutive edits that share a [key] share one history entry, so a slider dragged
     * across many values undoes in one step.
     */
    fun edit(key: String? = null, transform: (PlayerLookSnapshot) -> PlayerLookSnapshot): PlayerLookSession {
        val next = transform(look)
        if (next == look) return this
        val push = key == null || key != coalesceKey
        return copy(
            look = next,
            base = base ?: look,
            history = if (push) (history + look).takeLast(MAX_HISTORY) else history,
            coalesceKey = key,
        )
    }

    fun undo(): PlayerLookSession {
        val previous = history.lastOrNull() ?: return this
        return copy(look = previous, history = history.dropLast(1), coalesceKey = null)
    }

    fun revert(): PlayerLookSession {
        val applied = base ?: return this
        if (applied == look) return copy(coalesceKey = null)
        return copy(look = applied, history = (history + look).takeLast(MAX_HISTORY), coalesceKey = null)
    }

    /** A session that has only just applied [applied]: nothing edited, nothing to undo. */
    fun restartedAt(applied: PlayerLookSnapshot): PlayerLookSession =
        PlayerLookSession(look = applied, base = applied)

    companion object {
        const val MAX_HISTORY = 10

        fun startingAt(applied: PlayerLookSnapshot): PlayerLookSession =
            PlayerLookSession(look = applied, base = applied)
    }
}

/** The parts of the player the editor is split into; each one matches a region of the player. */
enum class PlayerLookArea { COVER, DETAILS, PROGRESS, CONTROLS, TOP_BAR, BOTTOM, ACTIONS, OPTIONS }

/** One editable setting, with the reader that pulls it out of a look. */
enum class PlayerLookField(val area: PlayerLookArea, val read: (PlayerLookSnapshot) -> Any?) {
    UI_PRESET(PlayerLookArea.OPTIONS, { it.uiPreset }),
    VENDOR_ANIMATION_SPEED(PlayerLookArea.OPTIONS, { it.vendorAnimationSpeed }),
    DISCOD_SHRINK_COVER(PlayerLookArea.OPTIONS, { it.discodShrinkCoverOnPause }),
    CLASSIC_PLAYER_STYLE(PlayerLookArea.OPTIONS, { it.classicPlayerStyle }),

    DEFAULT_PLAYER_LAYOUT(PlayerLookArea.COVER, { it.defaultPlayerLayout }),
    COVER_STYLE(PlayerLookArea.COVER, { it.playerStyle.coverStyle }),
    COVER_SHAPE(PlayerLookArea.COVER, { it.playerStyle.coverShape }),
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

    CONTROL_STYLE(PlayerLookArea.CONTROLS, { it.playerStyle.controlStyle }),
    PLAY_BUTTON_STYLE(PlayerLookArea.CONTROLS, { it.playerStyle.playButtonStyle }),
    PLAY_BUTTON_RADIUS(PlayerLookArea.CONTROLS, { it.playerPlayButtonCornerRadiusDp }),
    PLAY_BUTTON_WIDE(PlayerLookArea.CONTROLS, { it.playerPlayButtonWide }),
    PLAY_BUTTON_MORPH(PlayerLookArea.CONTROLS, { it.playerPlayButtonAnimateRadius }),
    PLAY_BUTTON_PLAYING_RADIUS(PlayerLookArea.CONTROLS, { it.playerPlayButtonPlayingRadiusDp }),
    TRANSPORT_ICONS(PlayerLookArea.CONTROLS, { it.playerStyle.transportIcons }),
    VOLUME_SLIDER(PlayerLookArea.CONTROLS, { it.playerStyle.showVolumeSlider }),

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

fun PlayerLookSnapshot.sectionIsDefault(area: PlayerLookArea): Boolean =
    PlayerLookField.of(area).none { !fieldIsDefault(it) }
