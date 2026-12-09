package com.tanos.inami.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Defaults = AppSettings()

/** Every setting that makes up the player's look, and nothing else; presets, saved looks and Undo all move this. */
@Serializable
data class PlayerLookSnapshot(
    val uiPreset: UiPreset = Defaults.uiPreset,
    val defaultPlayerLayout: DefaultPlayerLayout = Defaults.defaultPlayerLayout,
    val progressBarStyle: ProgressBarStyle = Defaults.progressBarStyle,
    val fluidProgressEnabled: Boolean = Defaults.fluidProgressEnabled,
    val playerTopBarStyle: PlayerTopBarStyle = Defaults.playerTopBarStyle,
    val playerTopShowBack: Boolean = Defaults.playerTopShowBack,
    val playerTopShowSongProperties: Boolean = Defaults.playerTopShowSongProperties,
    val playerTopShowSleepTimer: Boolean = Defaults.playerTopShowSleepTimer,
    val playerTopShowLyrics: Boolean = Defaults.playerTopShowLyrics,
    val playerTopShowQueue: Boolean = Defaults.playerTopShowQueue,
    val playerShowShuffle: Boolean = Defaults.playerShowShuffle,
    val playerShowRepeat: Boolean = Defaults.playerShowRepeat,
    val playerShowLike: Boolean = Defaults.playerShowLike,
    val playerShowLyrics: Boolean = Defaults.playerShowLyrics,
    val playerCommentButtonEnabled: Boolean = Defaults.playerCommentButtonEnabled,
    val playerBottomPrefAutoArtworkFallback: Boolean = Defaults.playerBottomPrefAutoArtworkFallback,
    val playerLikePosition: PlayerActionPosition = Defaults.playerLikePosition,
    val playerSleepTimerPosition: PlayerActionPosition = Defaults.playerSleepTimerPosition,
    val playerLyricsPosition: PlayerActionPosition = Defaults.playerLyricsPosition,
    val playerQueuePosition: PlayerActionPosition = Defaults.playerQueuePosition,
    val playerShufflePosition: PlayerActionPosition = Defaults.playerShufflePosition,
    val playerRepeatPosition: PlayerActionPosition = Defaults.playerRepeatPosition,
    val playerCommentsPosition: PlayerActionPosition = Defaults.playerCommentsPosition,
    val playerArtworkTapShowsLyrics: Boolean = Defaults.playerArtworkTapShowsLyrics,
    val playerAlwaysShowLyrics: Boolean = Defaults.playerAlwaysShowLyrics,
    val playerCenterTrackInfo: Boolean = Defaults.playerCenterTrackInfo,
    val playerPlayButtonCornerRadiusDp: Int = Defaults.playerPlayButtonCornerRadiusDp,
    val playerPlayButtonWide: Boolean = Defaults.playerPlayButtonWide,
    val playerPlayButtonAnimateRadius: Boolean = Defaults.playerPlayButtonAnimateRadius,
    val playerPlayButtonPlayingRadiusDp: Int = Defaults.playerPlayButtonPlayingRadiusDp,
    val playerShowOneLineLyric: Boolean = Defaults.playerShowOneLineLyric,
    val playerOneLineLyricsFontScalePercent: Int = Defaults.playerOneLineLyricsFontScalePercent,
    val playerShowSectionSeparator: Boolean = Defaults.playerShowSectionSeparator,
    val playerShowDragHandle: Boolean = Defaults.playerShowDragHandle,
    val playerActionOrder: List<PlayerCustomAction> = Defaults.playerActionOrder,
    /** Ambience shares the placement storage with the player's own actions. */
    val playerAmbiencePosition: PlayerActionPosition = Defaults.ambience.playerPosition,
    val playerShowShare: Boolean = Defaults.playerShowShare,
    val playerShowDownload: Boolean = Defaults.playerShowDownload,
    val vendorAnimationSpeed: AnimationSpeed = Defaults.vendorAnimationSpeed,
    val discodShrinkCoverOnPause: Boolean = Defaults.discodShrinkCoverOnPause,
    val playerStyle: PlayerStyle = Defaults.playerStyle,
    val classicPlayerStyle: ClassicPlayerStyle = Defaults.classicPlayerStyle,
)

/** A look the user saved under their own name; it sits in the preset row next to the built-in looks. */
@Serializable
data class SavedPlayerLook(
    val id: String,
    val name: String,
    val look: PlayerLookSnapshot,
    val savedAtMs: Long = 0L,
) {
    fun matches(settings: AppSettings): Boolean = settings.withPlayerLook(look).lookIdentity() == settings.lookIdentity()
}

const val SAVED_PLAYER_LOOK_NAME_MAX = 32

/** A saved look as a shareable file: every look setting written out, so it applies the same on any install. */
@Serializable
data class PlayerLookFile(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val name: String,
    val look: PlayerLookSnapshot,
) {
    companion object {
        const val FORMAT = "inami-player-look"
        const val VERSION = 1
        const val EXTENSION = ".inami-look.json"

        private val json = Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        fun encode(saved: SavedPlayerLook): String =
            json.encodeToString(serializer(), PlayerLookFile(name = saved.name, look = saved.look))

        /** Null when [text] is not a player look file; the name comes back trimmed to the allowed length. */
        fun decode(text: String): PlayerLookFile? = runCatching { json.decodeFromString(serializer(), text) }
            .getOrNull()
            ?.takeIf { it.format == FORMAT }
            ?.let { it.copy(name = it.name.trim().take(SAVED_PLAYER_LOOK_NAME_MAX)) }
    }
}

fun AppSettings.toPlayerLook(): PlayerLookSnapshot = PlayerLookSnapshot(
    uiPreset = uiPreset,
    defaultPlayerLayout = defaultPlayerLayout,
    progressBarStyle = progressBarStyle,
    fluidProgressEnabled = fluidProgressEnabled,
    playerTopBarStyle = playerTopBarStyle,
    playerTopShowBack = playerTopShowBack,
    playerTopShowSongProperties = playerTopShowSongProperties,
    playerTopShowSleepTimer = playerTopShowSleepTimer,
    playerTopShowLyrics = playerTopShowLyrics,
    playerTopShowQueue = playerTopShowQueue,
    playerShowShuffle = playerShowShuffle,
    playerShowRepeat = playerShowRepeat,
    playerShowLike = playerShowLike,
    playerShowLyrics = playerShowLyrics,
    playerCommentButtonEnabled = playerCommentButtonEnabled,
    playerBottomPrefAutoArtworkFallback = playerBottomPrefAutoArtworkFallback,
    playerLikePosition = playerLikePosition,
    playerSleepTimerPosition = playerSleepTimerPosition,
    playerLyricsPosition = playerLyricsPosition,
    playerQueuePosition = playerQueuePosition,
    playerShufflePosition = playerShufflePosition,
    playerRepeatPosition = playerRepeatPosition,
    playerCommentsPosition = playerCommentsPosition,
    playerArtworkTapShowsLyrics = playerArtworkTapShowsLyrics,
    playerAlwaysShowLyrics = playerAlwaysShowLyrics,
    playerCenterTrackInfo = playerCenterTrackInfo,
    playerPlayButtonCornerRadiusDp = playerPlayButtonCornerRadiusDp,
    playerPlayButtonWide = playerPlayButtonWide,
    playerPlayButtonAnimateRadius = playerPlayButtonAnimateRadius,
    playerPlayButtonPlayingRadiusDp = playerPlayButtonPlayingRadiusDp,
    playerShowOneLineLyric = playerShowOneLineLyric,
    playerOneLineLyricsFontScalePercent = playerOneLineLyricsFontScalePercent,
    playerShowSectionSeparator = playerShowSectionSeparator,
    playerShowDragHandle = playerShowDragHandle,
    playerActionOrder = playerActionOrder,
    playerAmbiencePosition = ambience.playerPosition,
    playerShowShare = playerShowShare,
    playerShowDownload = playerShowDownload,
    vendorAnimationSpeed = vendorAnimationSpeed,
    discodShrinkCoverOnPause = discodShrinkCoverOnPause,
    playerStyle = playerStyle,
    classicPlayerStyle = classicPlayerStyle,
)

fun AppSettings.withPlayerLook(look: PlayerLookSnapshot): AppSettings = copy(
    uiPreset = look.uiPreset,
    defaultPlayerLayout = look.defaultPlayerLayout,
    progressBarStyle = look.progressBarStyle,
    fluidProgressEnabled = look.fluidProgressEnabled,
    playerTopBarStyle = look.playerTopBarStyle,
    playerTopShowBack = look.playerTopShowBack,
    playerTopShowSongProperties = look.playerTopShowSongProperties,
    playerTopShowSleepTimer = look.playerTopShowSleepTimer,
    playerTopShowLyrics = look.playerTopShowLyrics,
    playerTopShowQueue = look.playerTopShowQueue,
    playerShowShuffle = look.playerShowShuffle,
    playerShowRepeat = look.playerShowRepeat,
    playerShowLike = look.playerShowLike,
    playerShowLyrics = look.playerShowLyrics,
    playerCommentButtonEnabled = look.playerCommentButtonEnabled,
    playerBottomPrefAutoArtworkFallback = look.playerBottomPrefAutoArtworkFallback,
    playerLikePosition = look.playerLikePosition,
    playerSleepTimerPosition = look.playerSleepTimerPosition,
    playerLyricsPosition = look.playerLyricsPosition,
    playerQueuePosition = look.playerQueuePosition,
    playerShufflePosition = look.playerShufflePosition,
    playerRepeatPosition = look.playerRepeatPosition,
    playerCommentsPosition = look.playerCommentsPosition,
    playerArtworkTapShowsLyrics = look.playerArtworkTapShowsLyrics,
    playerAlwaysShowLyrics = look.playerAlwaysShowLyrics,
    playerCenterTrackInfo = look.playerCenterTrackInfo,
    playerPlayButtonCornerRadiusDp = look.playerPlayButtonCornerRadiusDp,
    playerPlayButtonWide = look.playerPlayButtonWide,
    playerPlayButtonAnimateRadius = look.playerPlayButtonAnimateRadius,
    playerPlayButtonPlayingRadiusDp = look.playerPlayButtonPlayingRadiusDp,
    playerShowOneLineLyric = look.playerShowOneLineLyric,
    playerOneLineLyricsFontScalePercent = look.playerOneLineLyricsFontScalePercent,
    playerShowSectionSeparator = look.playerShowSectionSeparator,
    playerShowDragHandle = look.playerShowDragHandle,
    playerActionOrder = look.playerActionOrder,
    ambience = ambience.copy(playerPosition = look.playerAmbiencePosition),
    playerShowShare = look.playerShowShare,
    playerShowDownload = look.playerShowDownload,
    vendorAnimationSpeed = look.vendorAnimationSpeed,
    discodShrinkCoverOnPause = look.discodShrinkCoverOnPause,
    playerStyle = look.playerStyle,
    classicPlayerStyle = look.classicPlayerStyle,
)
