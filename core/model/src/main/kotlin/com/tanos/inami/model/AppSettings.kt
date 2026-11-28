package com.tanos.inami.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

const val DEFAULT_YT_DLP_CUSTOM_ARGUMENTS = "--extractor-retries 3 --fragment-retries 3"

@Serializable
enum class NormalizationMode {
    OFF,
    TRACK,
    ALBUM,
}

@Serializable
data class NetworkingSettings(
    val offlineMode: Boolean = false,
    val lastFmTrackingEnabled: Boolean = true,
    val automaticCommentFetchEnabled: Boolean = true,
    val commentProfilePicturesEnabled: Boolean = true,
    val translationsEnabled: Boolean = true,
    val singleTranslationEngine: Boolean = false,
    val onlineSongPreloadingEnabled: Boolean = true,
    /** Live device connectivity, never stored. */
    @Transient val connected: Boolean = true,
) {
    /** Offline mode is on or the device has no internet; gate every online feature on this. */
    val isOffline: Boolean get() = offlineMode || !connected
}

/**
 * What Inami may try when a song's own source cannot play it. Every fallback is tried in order and only after the
 * one before it failed, so a song plays from its original source whenever that source works.
 */
@Serializable
data class StreamingFallbackSettings(
    val directClientFallback: Boolean = true,
    /** Repeats a refused YouTube search on YouTube Music. */
    val youTubeMusicSearchFallback: Boolean = true,
    /** Streams YouTube through Invidious instances, so YouTube never sees this device's address. Off by default
     *  because the chosen instance learns what is played. */
    val invidiousFallback: Boolean = false,
    /** Invidious instance URLs separated by commas or new lines; blank uses the public instance directory. */
    val invidiousInstances: String = "",
    /** Plays the closest SoundCloud upload of a song no YouTube source can play. */
    val soundCloudFallback: Boolean = true,
    /** Looks for a SoundCloud song on YouTube when SoundCloud cannot stream it. */
    val youTubeFallbackForSoundCloud: Boolean = true,
    /** Moves on to the next song quietly when no source can play the current one. */
    val skipUnplayable: Boolean = true,
    val parallelFallbacks: Int = 1,
    /** Off turns every fallback source off at once while keeping each choice for when it comes back on. */
    val enabled: Boolean = true,
) {
    /** What resolving actually uses: the saved choices, or none of the fallback sources while [enabled] is off. */
    fun effective(): StreamingFallbackSettings = if (enabled) {
        this
    } else {
        copy(
            directClientFallback = false,
            youTubeMusicSearchFallback = false,
            invidiousFallback = false,
            soundCloudFallback = false,
            youTubeFallbackForSoundCloud = false,
            parallelFallbacks = 1,
        )
    }

    companion object {
        val ParallelFallbacksRange = 1..2
    }
}

@Serializable
data class AppSettings(
    val navMode: NavMode = NavMode.TOP_AUXIO,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themePresetId: ThemePresetId = ThemePresetId.DYNAMIC,
    val useDynamicColor: Boolean = true,
    val amoledDark: Boolean = true,
    val customSeedColor: Long? = null,
    val syncThemeToAlbum: Boolean = true,
    val launcherIconId: String = LauncherIcon.DEFAULT.id,
    val launcherNameId: String = LauncherName.INAMI.id,
    val uiPreset: UiPreset = UiPreset.DEFAULT,
    val appFont: AppFont = AppFont.AUTO,
    val customFont: CustomFont? = null,
    val progressBarStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    val progressBarStateStyles: ProgressBarStateStyles = ProgressBarStateStyles(),
    val defaultPlayerLayout: DefaultPlayerLayout = DefaultPlayerLayout.CLASSIC,
    val fluidProgressEnabled: Boolean = true,
    val animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    val vendorAnimationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    val reduceMotion: ReduceMotion = ReduceMotion.SYSTEM,
    val cornerRadiusDp: Int? = null,
    val tabIndicatorStyle: TabIndicatorStyle = TabIndicatorStyle.UNDERLINE,
    val bottomBarStyle: BottomBarStyle = BottomBarStyle.STANDARD,
    val bottomBarLabels: Boolean = false,
    val bottomBarAlbumBackdrop: Boolean = true,
    val miniPlayerSkipButton: Boolean = true,
    val miniPlayerPlayButtonFilled: Boolean = true,
    val activityIndicatorStyle: ActivityIndicatorStyle = ActivityIndicatorStyle.FLOATING_BUTTON,
    val expressiveVibrationsEnabled: Boolean = true,
    val enabledTabs: List<LibraryTab> = LibraryTab.DEFAULT_ENABLED,

    val normalizationMode: NormalizationMode = NormalizationMode.OFF,
    val preAmpDb: Float = 0f,
    val skipSilence: Boolean = false,
    val sleepTimerFadeOut: Boolean = true,
    val automaticSleepTimerEnabled: Boolean = false,
    val automaticSleepTimerSchedule: AutomaticSleepTimerSchedule = AutomaticSleepTimerSchedule.MIDNIGHT,
    val automaticSleepTimerBedtimeMinutes: Int = 120,
    val automaticSleepTimerInactivityChecks: Set<AutomaticSleepTimerInactivityCheck> =
        AutomaticSleepTimerInactivityCheck.DEFAULTS,
    val gaplessPlaybackEnabled: Boolean = true,
    val smartShuffleEnabled: Boolean = false,
    val listeningHabits: ListeningHabitsSettings = ListeningHabitsSettings(),
    val crossfadeEnabled: Boolean = false,
    val crossfadeDurationMs: Int = 6000,
    val crossfadeCurve: CrossfadeCurve = CrossfadeCurve.EQUAL_POWER,
    val customCrossfadeCurveStrength: Float = 1.5f,
    val volumeNormalizationEnabled: Boolean = false,
    val volumeNormalizationStrength: VolumeNormalizationStrength = VolumeNormalizationStrength.SOFTLY,
    val equalizer: EqualizerAppSettings = EqualizerAppSettings(),
    val externalAudio: ExternalAudioSettings = ExternalAudioSettings(),
    val headGestures: HeadGestureSettings = HeadGestureSettings(),

    val improveStreamedAlbumCovers: Boolean = true,
    val autoEnrichEnabled: Boolean = false,
    val autoEnrichOnlineOnly: Boolean = false,
    val autoRescanOnPermissionGrant: Boolean = true,
    val metadataEnricherOptions: Set<MetadataEnricherOption> = emptySet(),
    val installedSources: InstalledSources = InstalledSources(),
    val minimalQuickFilterEnabled: Boolean = true,
    val customMetadataProviders: List<CustomMetadataProvider> = emptyList(),
    val floatingLyricsEnabled: Boolean = false,
    val floatingLyricsBgColor: Long? = null,
    val floatingLyricsTextColor: Long? = null,
    val floatingLyricsFont: AppFont = AppFont.AUTO,
    val floatingLyricsFontSizeSp: Int = 14,
    val floatingLyricsCornerRadiusDp: Int = 8,
    val floatingLyricsPaddingDp: Int = 12,
    val floatingLyricsLocked: Boolean = false,
    val floatingLyricsLineCount: Int = 1,
    val floatingLyricsAnimation: FloatingLyricAnimation = FloatingLyricAnimation.FADE,
    val floatingLyricsOpacity: Int = 100,
    val floatingLyricsNoBackground: Boolean = false,
    val floatingLyricsAutoContrast: Boolean = false,
    val lyricsSource: LyricsSource = LyricsSource.LOCAL_ONLY,
    val lyricsLooseFileMatching: Boolean = true,
    /** Positive values show lines earlier, negative values later. */
    val lyricsTimingOffsetMs: Int = 0,
    val translationProvidersEnabled: Set<TranslationProvider> = emptySet(),
    val translationProviderOrder: List<TranslationProvider> = TranslationProvider.DEFAULT_ORDER,
    /** ISO-639-1 target language; empty = follow the device language. */
    val translationTargetLanguage: String = "",
    val autoTranslateLyrics: Boolean = false,
    val autoTranslateComments: Boolean = false,
    val autoSaveTranslations: Boolean = false,
    val showTranslateIconOnLyrics: Boolean = true,
    val playerSwipeMode: PlayerSwipeMode = PlayerSwipeMode.ARTWORK,
    val hideDuplicatesEnabled: Boolean = true,
    val duplicateRules: DuplicateRules = DuplicateRules(),
    val enricherBehavior: EnricherBehavior = EnricherBehavior(),
    val sponsorBlock: SponsorBlockSettings = SponsorBlockSettings(),
    val ambience: AmbienceSettings = AmbienceSettings(),
    val telemetryEnabled: Boolean = true,
    val playerCommentButtonEnabled: Boolean = false,
    val playerTopShowBack: Boolean = true,
    val playerTopShowSongProperties: Boolean = true,
    val playerTopShowSleepTimer: Boolean = false,
    val playerTopShowLyrics: Boolean = true,
    val playerTopShowQueue: Boolean = true,
    val playerShowShuffle: Boolean = true,
    val playerShowRepeat: Boolean = true,
    val playerShowLike: Boolean = true,
    val playerShowShare: Boolean = true,
    val playerShowDownload: Boolean = true,
    val playerShowLyrics: Boolean = true,
    val playerBottomPrefAutoArtworkFallback: Boolean = true,
    val playerTopBarStyle: PlayerTopBarStyle = PlayerTopBarStyle.ACTIONS,
    val playerLikePosition: PlayerActionPosition = PlayerActionPosition.TRACK_INFO,
    val playerSleepTimerPosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    val playerLyricsPosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    val playerQueuePosition: PlayerActionPosition = PlayerActionPosition.TOP_BAR,
    val playerShufflePosition: PlayerActionPosition = PlayerActionPosition.TRANSPORT_START,
    val playerRepeatPosition: PlayerActionPosition = PlayerActionPosition.TRANSPORT_END,
    val playerCommentsPosition: PlayerActionPosition = PlayerActionPosition.HIDDEN,
    val playerArtworkTapShowsLyrics: Boolean = true,
    val playerAlwaysShowLyrics: Boolean = false,
    val playerCenterTrackInfo: Boolean = false,
    val playerPlayButtonCornerRadiusDp: Int = 36,
    val playerPlayButtonWide: Boolean = false,
    val playerPlayButtonAnimateRadius: Boolean = false,
    val playerPlayButtonPlayingRadiusDp: Int = 12,
    val playerShowOneLineLyric: Boolean = true,
    val lyricsLook: LyricsLook = LyricsLook.DEFAULT,
    val lyricsStyle: LyricsStyle = LyricsStyle(),
    val playerLyricsFontScalePercent: Int = DEFAULT_PLAYER_LYRICS_FONT_SCALE_PERCENT,
    val playerOneLineLyricsFontScalePercent: Int = DEFAULT_PLAYER_ONE_LINE_LYRICS_FONT_SCALE_PERCENT,
    val playerFloatingCard: Boolean = false,
    val playerShowSectionSeparator: Boolean = false,
    val playerShowDragHandle: Boolean = false,
    val playerActionOrder: List<PlayerCustomAction> = PlayerCustomAction.entries,
    val playerStyle: PlayerStyle = PlayerStyle(),
    val savedPlayerLooks: List<SavedPlayerLook> = emptyList(),
    val notificationPlayerActions: List<NotificationPlayerAction> = DEFAULT_NOTIFICATION_PLAYER_ACTIONS,
    val notificationSmallIcon: NotificationSmallIcon = NotificationSmallIcon.APP,
    val discodShrinkCoverOnPause: Boolean = true,
    val classicPlayerStyle: ClassicPlayerStyle = ClassicPlayerStyle(),

    val downloadTreeUri: String? = null,
    val defaultDownloadFormat: DownloadFormat = DownloadFormat.MP3,
    val streamLikeDownloadSource: StreamLikeDownloadSource = StreamLikeDownloadSource.YOUTUBE_MUSIC,
    val resolveImportDownloadsEnabled: Boolean = false,
    val likeActions: Set<LikeAction> = setOf(LikeAction.DOWNLOAD),
    /** [Long.MAX_VALUE] until unmuted; 0 when shown. */
    val activityIndicatorMutedUntilMs: Long = 0L,
    val allowLossyToFlac: Boolean = false,
    val maxConcurrentDownloads: Int = DEFAULT_MAX_CONCURRENT_DOWNLOADS,
    val downloadOnWifiOnly: Boolean = false,
    val legalDisclaimerAccepted: Boolean = false,
    val setupCompleted: Boolean = false,

    val networking: NetworkingSettings = NetworkingSettings(),
    val streamingFallbacks: StreamingFallbackSettings = StreamingFallbackSettings(),
    val soulseekSearchEnabled: Boolean = false,
    val soundCloudSearchEnabled: Boolean = false,
    val streamingEnabled: Boolean = false,
    val autoplaySimilarSongs: Boolean = true,
    val freshMixSuggestions: Boolean = true,
    val lastFmRecommendationImprovementEnabled: Boolean = false,
    val strictYouTubeSearchEnabled: Boolean = true,
    val ensureYouTubeMusicResults: Boolean = false,
    val youtubeMusicLightMetadata: Boolean = false,
    val youtubeMusicAutoDownloadPlaylists: Boolean = false,
    val youtubeMusicAutoDownloadLiked: Boolean = false,
    val newPipeResolveAmount: Int = 4,
    val ytDlpCustomArguments: String = DEFAULT_YT_DLP_CUSTOM_ARGUMENTS,
    val showExtraSearchInformation: Boolean = false,
    val deezerArtistSearchEnabled: Boolean = true,
    val findMissingAlbumSongs: Boolean = true,
    val processLyrics: Boolean = true,
    val wordSyncedLyrics: Boolean = true,
    val predictiveWordLyrics: Boolean = true,
    val searchByLyricsEnabled: Boolean = false,
    val lyricsPreIndexEnabled: Boolean = false,
    val lyricsIndexSnapshot: LyricsIndexSnapshot = LyricsIndexSnapshot(),
    val soulseekUsername: String = "",
    val soulseekHiddenUploaders: SoulseekHiddenUploaders = SoulseekHiddenUploaders(),
    val scrobblingEnabled: Boolean = false,
    val lastFm: LastFmPreferences = LastFmPreferences(),
    val homeLayout: HomeLayout = HomeLayout(),
    val replaceSettingsWithProfile: Boolean = true,
    val engagePublishEnabled: Boolean = false,
    val appFunctionsEnabled: Boolean = false,
    val recycleBinRetentionDays: Int = 3,
    val playlistShowCovers: Boolean = false,
    val libraryDisplay: LibraryDisplaySettings = LibraryDisplaySettings(),
    val crossSyncEnabled: Boolean = false,
    val crossSyncProviders: Set<SyncProvider> = emptySet(),
    val crossSyncStrategy: CrossSyncStrategy = CrossSyncStrategy.MAIN_SOURCE,
    val crossSyncTrigger: CrossSyncTrigger = CrossSyncTrigger.MANUAL,
    val crossSyncMethod: CrossSyncMethod = CrossSyncMethod.METHOD_A,
)

@Serializable
enum class AutomaticSleepTimerSchedule {
    MIDNIGHT,
    PHONE_INACTIVITY,
}

@Serializable
enum class AutomaticSleepTimerInactivityCheck {
    WIFI_DISABLED,
    PHONE_LOCKED_5_MIN,
    NO_MANUAL_TRACK_CHANGE_3_SONGS,
    SCREEN_OFF_10_MIN,
    NO_TOUCH_INPUT_15_MIN,
    LOW_MOTION,
    DO_NOT_DISTURB_ON,
    NOT_CHARGING,
    HEADPHONES_DISCONNECTED,
    ;

    companion object {
        val DEFAULTS = setOf(
            PHONE_LOCKED_5_MIN,
            NO_MANUAL_TRACK_CHANGE_3_SONGS,
            SCREEN_OFF_10_MIN,
        )
    }
}

@Serializable
enum class VolumeNormalizationStrength {
    SOFTLY,
    ROUGH,
}

@Serializable
enum class SyncProvider {
    YOUTUBE_MUSIC,
    SPOTIFY,
}

@Serializable
enum class CrossSyncStrategy {
    ADDED_DATE,
    MAIN_SOURCE,
}

@Serializable
enum class CrossSyncTrigger {
    MANUAL,
    ON_LAUNCH,
    PERIODIC,
}

@Serializable
enum class CrossSyncMethod {
    METHOD_A,
    METHOD_B,
}

@Serializable
enum class LyricsIndexStatus {
    IDLE,
    INDEXING,
    PAUSED,
    COMPLETED,
    ERROR,
}

@Serializable
data class LyricsIndexSnapshot(
    val status: LyricsIndexStatus = LyricsIndexStatus.IDLE,
    val currentSong: String = "",
    val progress: Float = 0f,
    val indexedCount: Int = 0,
    val totalCount: Int = 0,
    val estimatedTimeRemainingMs: Long = 0L,
    val durationMs: Long = 0L,
    val error: String? = null,
)

@Serializable
enum class CrossfadeCurve {
    LINEAR,
    EQUAL_POWER,
    SMOOTH,
    CUSTOM,
}

@Serializable
enum class FloatingLyricAnimation {
    CAROUSEL,
    MORPH,
    APPEAR,
    BLOCKY,
    FADE,
    NONE,
}

@Serializable
enum class MetadataEnricherOption {
    LYRICS_LRCLIB,
    LYRICS_NETEASE,
    LYRICS_VOCADB,
    LYRICS_QQ,
    LYRICS_MUSIXMATCH,
    LYRICS_KUGOU,
    LYRICS_GENIUS,
    LYRICS_LRC_RED,
    LYRICS_BETTER_LYRICS,
    LYRICS_LYRICS_PLUS,
    LYRICS_APPLE_MUSIC,
    COVERS_ITUNES,
    COVERS_BANDCAMP,
    COVERS_COVER_ART_ARCHIVE,
    COVERS_DEEZER,
    TAGS_ITUNES,
    TAGS_LAST_FM,
    TAGS_MUSICBRAINZ,
    TAGS_DISCOGS,
    ARTIST_IMAGES_WIKIMEDIA,
    ARTIST_IMAGES_DEEZER,
    COMMENTS_YOUTUBE_MUSIC,
    COMMENTS_SOUNDCLOUD,
    COMMENTS_LAST_FM,

    /** An artist's Tumblr avatar when their metadata links a blog. */
    ARTIST_IMAGES_TUMBLR,
}

@Serializable
enum class AppFont {
    AUTO,
    SYSTEM,
    DEFAULT_SANS,
    GOOGLE_SANS_FLEX,
    FIGTREE,
    NUNITO_SANS,
    INTER,
    ROBOTO,

    /** The font in [AppSettings.customFont]: imported by the user or picked from the phone's own fonts. */
    CUSTOM,
    ;

    companion object {
        /** Reads a stored name, including the names older versions saved before the bundled fonts were replaced. */
        fun fromStored(name: String?): AppFont? = when (name) {
            null -> null
            "GOOGLE_SANS" -> GOOGLE_SANS_FLEX
            "SPOTIFY_CIRCULAR" -> FIGTREE
            "SPOTIFY_AVENIR_NEXT" -> NUNITO_SANS
            "SAMSUNG_SANS", "SAMSUNG_ONE" -> INTER
            "YOUTUBE_ROBOTO" -> ROBOTO
            else -> entries.firstOrNull { it.name == name }
        }
    }
}

@Serializable
data class CustomFontFace(
    val path: String,
    val weight: Int = 400,
    val italic: Boolean = false,
    /** Variable fonts get their weight through the `wght` axis instead of one file per weight. */
    val variable: Boolean = false,
)

@Serializable
data class CustomFont(
    val id: String,
    val name: String,
    val faces: List<CustomFontFace>,
    /** System fonts stay where Android keeps them; imported fonts live in the app's own storage. */
    val system: Boolean = false,
)

@Serializable
/** Where a horizontal song-change swipe is recognized in the full player. */
enum class PlayerSwipeMode {
    /** Only the album art / lyrics pane reacts to the swipe. */
    ARTWORK,

    /** The whole player page reacts to the swipe. */
    FULL_PAGE,
}

enum class ProgressBarStyle {
    ROUNDED,
    WAVY,
    FLAT,
    SEGMENTED,
    DOTS,
    CAPSULE,
    SPLIT_MARKER,
    WAVEFORM,
    SLIM,

    RIBBON,
}

@Serializable
data class ProgressBarStateStyles(
    val draggingEnabled: Boolean = false,
    val draggingStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
    val pausedEnabled: Boolean = false,
    val pausedStyle: ProgressBarStyle = ProgressBarStyle.CAPSULE,
) {
    fun resolve(
        defaultStyle: ProgressBarStyle,
        isDragging: Boolean,
        isPlaying: Boolean,
    ): ProgressBarStyle = when {
        isDragging && draggingEnabled -> draggingStyle
        !isPlaying && pausedEnabled -> pausedStyle
        else -> defaultStyle
    }
}

@Serializable
enum class DefaultPlayerLayout {
    CLASSIC,
    BOTTOM_PREF,
}

@Serializable
enum class LyricsLook(val label: String, val description: String) {
    DEFAULT("Default", "A tidy card that scrolls line by line"),
    FADED("Faded", "Centered lines that fade into the player"),
    CIRCLE("Circle", "Lines roll around a wheel"),
    KARAOKE("Karaoke", "Every line fills in with your accent as it's sung"),
    SCROLLING("Scrolling", "Glides continuously like a teleprompter"),
    STATIC("Static", "The current line swaps in place, with the next one below"),
}

const val PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT = 70
const val PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT = 160
const val DEFAULT_PLAYER_LYRICS_FONT_SCALE_PERCENT = 85
const val DEFAULT_PLAYER_ONE_LINE_LYRICS_FONT_SCALE_PERCENT = 115

fun playerLyricsFontScale(percent: Int): Float =
    percent.coerceIn(
        PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT,
        PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT,
    ) / 100f

@Serializable
enum class PlayerTopBarStyle {
    ACTIONS,
    OVERFLOW,
    COLLAPSIBLE,
}

@Serializable
enum class PlayerActionPosition {
    HIDDEN,
    TOP_BAR,
    TRACK_INFO_START,
    TRACK_INFO,
    TRANSPORT_START,
    TRANSPORT_END,
    BOTTOM,
}

@Serializable
enum class PlayerCustomAction {
    LIKE,
    SLEEP_TIMER,
    LYRICS,
    QUEUE,
    SHUFFLE,
    REPEAT,
    COMMENTS,
    AMBIENCE,
}

/**
 * Bottom-row order: lyrics opens the row and the queue closes it, so the queue sits at the right edge or right beside
 * an output device placed there, following the device wherever it moves.
 */
fun List<PlayerCustomAction>.withEdgeActions(): List<PlayerCustomAction> = sortedBy {
    when (it) {
        PlayerCustomAction.LYRICS -> 0
        PlayerCustomAction.QUEUE -> 2
        else -> 1
    }
}

@Serializable
enum class NotificationSmallIcon(val label: String) {
    APP("Inami mark"),
    HEADPHONES("Headphones"),
    EQUALIZER("Equalizer"),
    ALBUM("Record"),
    PLAY("Play"),
}

@Serializable
enum class NotificationPlayerAction {
    SHUFFLE,
    PREVIOUS,
    STOP,
    NEXT,
    AUTOPLAY,
    AMBIENCE,
}

val DEFAULT_NOTIFICATION_PLAYER_ACTIONS: List<NotificationPlayerAction> = listOf(
    NotificationPlayerAction.SHUFFLE,
    NotificationPlayerAction.PREVIOUS,
    NotificationPlayerAction.NEXT,
    NotificationPlayerAction.AUTOPLAY,
)

fun normalizeNotificationPlayerActions(
    actions: List<NotificationPlayerAction>,
): List<NotificationPlayerAction> = actions.distinct().take(4).ifEmpty {
    listOf(NotificationPlayerAction.AUTOPLAY)
}

const val DEFAULT_MAX_CONCURRENT_DOWNLOADS = 4
const val MIN_CONCURRENT_DOWNLOADS = 1
const val MAX_CONCURRENT_DOWNLOADS = 16

fun normalizeMaxConcurrentDownloads(value: Int): Int =
    value.coerceIn(MIN_CONCURRENT_DOWNLOADS, MAX_CONCURRENT_DOWNLOADS)

@Serializable
enum class StreamLikeDownloadSource {
    SOULSEEK,
    YOUTUBE_MUSIC,
}

@Serializable
enum class LikeAction {
    DOWNLOAD,
    LAST_FM_LOVE,
}

@Serializable
enum class LyricsSource {
    LOCAL_ONLY,
    PREFER_ONLINE,
    PREFER_LOCAL,
    NONE,
}
