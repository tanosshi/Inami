package com.tanos.inami.data.internal

import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.tanos.inami.model.ActivityIndicatorStyle
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.model.CacheLimits
import com.tanos.inami.model.ClassicPlayerStyle
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.CornerPart
import com.tanos.inami.model.CornerSettings
import com.tanos.inami.model.CoverTint
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.DnsService
import com.tanos.inami.model.YtDlpAutoUpdate
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.EqualizerAppSettings
import com.tanos.inami.model.ExternalAudioSettings
import com.tanos.inami.model.FloatingLyricAnimation
import com.tanos.inami.model.FloatingLyricsLayout
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.model.LibraryDisplaySettings
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.ListeningHabitsSettings
import com.tanos.inami.model.LyricsIndexSnapshot
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.LyricsStyle
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.NormalizationMode
import com.tanos.inami.model.NotificationPlayerAction
import com.tanos.inami.model.NotificationSmallIcon
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT
import com.tanos.inami.model.PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT
import com.tanos.inami.model.PlaybackRate
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerStyle
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.PlayerTopBarStyle
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.QueueEnd
import com.tanos.inami.model.ReduceMotion
import com.tanos.inami.model.SavedPlayerLook
import com.tanos.inami.model.SongGapRange
import com.tanos.inami.model.SoundShape
import com.tanos.inami.model.SongTransition
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.UserGoal
import com.tanos.inami.model.normalizeLyricsTimingOffsetMs
import com.tanos.inami.model.normalizeMaxConcurrentDownloads
import com.tanos.inami.model.normalizeNotificationPlayerActions
import com.tanos.inami.model.repairedTranslationOrder
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json


internal class SettingsDataStore(
    private val dataStore: DataStore<Preferences>,
    private val onlineMusic: Boolean = true,
    private val vendorLooks: Boolean = true,
) {
    private val data: Flow<Preferences> = dataStore.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val settings: Flow<AppSettings> = data.map { prefs ->
        prefs.toAppSettings().onlyInstalledSources()
            .let { settings -> if (onlineMusic) settings else settings.withoutOnlineMusic() }
            .let { settings -> if (vendorLooks || settings.uiPreset == UiPreset.DEFAULT) settings else settings.copy(uiPreset = UiPreset.DEFAULT) }
    }

    private fun AppSettings.onlyInstalledSources(): AppSettings = copy(
        metadataEnricherOptions = metadataEnricherOptions intersect installedSources.options,
        translationProvidersEnabled = translationProvidersEnabled intersect installedSources.translations,
    )

    /** A restored backup or an older install can't switch online music on in a build without it. */
    private fun AppSettings.withoutOnlineMusic(): AppSettings = copy(
        streamingEnabled = false,
        soundCloudSearchEnabled = false,
        soulseekSearchEnabled = false,
        soulseekStreamingEnabled = false,
        networking = networking.copy(onlineSongPreloadingEnabled = false),
        resolveImportDownloadsEnabled = false,
        youtubeMusicAutoDownloadPlaylists = false,
        youtubeMusicAutoDownloadLiked = false,
        playerShowDownload = false,
        playerCommentButtonEnabled = false,
        autoTranslateComments = false,
        autoEnrichOnlineOnly = false,
        homeLayout = homeLayout.copy(
            dataSources = homeLayout.dataSources - com.tanos.inami.model.HomeDataSource.STREAMED -
                com.tanos.inami.model.HomeDataSource.YOUTUBE_MUSIC,
        ),
    )

    /**
     * Raw preference snapshots for the telemetry diff collector, by key name. Keys the app writes on its own
     * (index progress, album colour, one-shot markers) are left out so they never count as user changes.
     */
    val userPreferences: Flow<Map<String, Any?>> = data
        .map { prefs ->
            prefs.asMap().entries
                .filter { it.key.name !in appWrittenKeys }
                .associate { it.key.name to it.value }
        }
        .distinctUntilChanged()

    private val appWrittenKeys = setOf(
        Keys.LYRICS_INDEX_SNAPSHOT.name,
        Keys.ALBUM_SEED.name,
        Keys.METADATA_BACKFILL_VERSION.name,
        Keys.DEBUG_CORRUPTED_SONG_IDS.name,
        Keys.INSTALLED_SOURCES.name,
    )

    val safTrees: Flow<Set<String>> = data.map { it[Keys.SAF_TREES] ?: emptySet() }

    val ignoredSafTrees: Flow<Set<String>> =
        data.map { it[Keys.IGNORED_SAF_TREES] ?: emptySet() }

    val debugCorruptedSongIds: Flow<Set<String>> =
        data.map { it[Keys.DEBUG_CORRUPTED_SONG_IDS] ?: emptySet() }

    /** Version of the one-shot local metadata backfill already completed (0 = never ran). */
    val metadataBackfillVersion: Flow<Int> =
        data.map { it[Keys.METADATA_BACKFILL_VERSION] ?: 0 }

    val hideDuplicatesEnabled: Flow<Boolean> =
        data.map { it[Keys.HIDE_DUPLICATES] ?: true }

    val duplicateRules: Flow<com.tanos.inami.model.DuplicateRules> =
        data.map { it.decodeDuplicateRules() }

    val albumSeed: Flow<Long?> = data.map { prefs ->
        prefs[Keys.ALBUM_SEED].takeIf { it != Long.MIN_VALUE }
    }

    suspend fun edit(block: suspend (MutablePreferencesScope) -> Unit) {
        dataStore.edit { prefs -> block(MutablePreferencesScope(prefs)) }
    }

    suspend fun rawSnapshot(): Preferences = data.first()

    suspend fun editRaw(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        dataStore.edit { prefs -> block(prefs) }
    }

    /** Runs [change] and puts every setting back when it fails, so a half finished change leaves nothing behind. */
    suspend fun <T> allOrNothing(change: suspend () -> T): T {
        val before = dataStore.data.first()
        return try {
            change()
        } catch (error: Throwable) {
            withContext(NonCancellable) {
                dataStore.edit { prefs ->
                    prefs.clear()
                    prefs += before
                }
            }
            throw error
        }
    }

    suspend fun updateSavedPlayerLooks(transform: (List<SavedPlayerLook>) -> List<SavedPlayerLook>) {
        dataStore.edit { prefs ->
            val current = prefs.toAppSettings().savedPlayerLooks
            val updated = transform(current)
            if (updated != current) MutablePreferencesScope(prefs).setSavedPlayerLooks(updated)
        }
    }

    suspend fun updatePlayerLook(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val current = prefs.toAppSettings()
            val updated = transform(current)
            if (updated != current) MutablePreferencesScope(prefs).setPlayerLook(updated)
        }
    }

    suspend fun updateCorners(transform: (CornerSettings) -> CornerSettings) {
        dataStore.edit { prefs ->
            val updated = transform(CornerSettings(prefs[Keys.CORNER_RADIUS], CornerSettings.decodeOwn(prefs[Keys.CORNER_OVERRIDES])))
            with(MutablePreferencesScope(prefs)) {
                setCornerRadiusDp(updated.general)
                setCornerOverrides(updated.own)
            }
        }
    }

    suspend fun updateGoalDefaults(transform: (AppSettings) -> AppSettings) {
        dataStore.edit { prefs ->
            val current = prefs.toAppSettings()
            val updated = transform(current)
            with(MutablePreferencesScope(prefs)) {
                if (updated.goals != current.goals) setGoals(updated.goals)
                if (updated.lyricsSource != current.lyricsSource) setLyricsSource(updated.lyricsSource)
                if (updated.homeLayout != current.homeLayout) setHomeLayout(updated.homeLayout)
                if (updated.streamLikeDownloadSource != current.streamLikeDownloadSource) {
                    setStreamLikeDownloadSource(updated.streamLikeDownloadSource)
                }
            }
        }
    }

    internal class MutablePreferencesScope(private val prefs: androidx.datastore.preferences.core.MutablePreferences) {
        fun setNavMode(mode: NavMode) { prefs[Keys.NAV_MODE] = mode.name }
        fun setThemeMode(mode: ThemeMode) { prefs[Keys.THEME_MODE] = mode.name }
        fun setThemePreset(id: ThemePresetId) { prefs[Keys.THEME_PRESET] = id.name }
        fun setUseDynamicColor(enabled: Boolean) { prefs[Keys.DYNAMIC_COLOR] = enabled }
        fun setAmoledDark(enabled: Boolean) { prefs[Keys.AMOLED_DARK] = enabled }
        fun setCustomSeedColor(argb: Long?) {
            if (argb == null) prefs.remove(Keys.CUSTOM_SEED) else prefs[Keys.CUSTOM_SEED] = argb
        }
        fun setSyncThemeToAlbum(enabled: Boolean) { prefs[Keys.SYNC_THEME_TO_ALBUM] = enabled }


        fun setAccent(preset: ThemePresetId?, seed: Long?) {
            if (preset != null) setThemePreset(preset)
            setCustomSeedColor(seed)
            prefs[Keys.DYNAMIC_COLOR] = false
        }

        fun setColorSource(source: ColorSource) {
            prefs[Keys.SYNC_THEME_TO_ALBUM] = source == ColorSource.ALBUM_COVER
            if (source != ColorSource.ALBUM_COVER) setRestingColorSource(source)
        }

        /** The wallpaper only shows without an own accent, so that one is put aside until "My colour" asks for it. */
        fun setRestingColorSource(source: ColorSource) {
            val ownAccent = prefs[Keys.CUSTOM_SEED] != null ||
                (prefs[Keys.THEME_PRESET] ?: ThemePresetId.DYNAMIC.name) != ThemePresetId.DYNAMIC.name
            val wallpaper = source == ColorSource.WALLPAPER
            if (wallpaper && ownAccent) {
                move(Keys.CUSTOM_SEED, Keys.OWN_SEED)
                move(Keys.THEME_PRESET, Keys.OWN_PRESET)
            } else if (!wallpaper && !ownAccent) {
                move(Keys.OWN_SEED, Keys.CUSTOM_SEED)
                move(Keys.OWN_PRESET, Keys.THEME_PRESET)
            }
            prefs[Keys.DYNAMIC_COLOR] = wallpaper
        }

        private fun <T> move(from: Preferences.Key<T>, to: Preferences.Key<T>) {
            val value = prefs[from]
            if (value == null) prefs.remove(to) else prefs[to] = value
            prefs.remove(from)
        }

        fun setCoverTint(tint: CoverTint) {
            prefs[Keys.COVER_TINTED_BACKGROUNDS] = tint != CoverTint.OFF
            if (tint != CoverTint.OFF) prefs[Keys.COVER_TINTED_PLAYER] = tint == CoverTint.APP_AND_PLAYER
        }

        fun setSongTransition(transition: SongTransition) {
            prefs[Keys.CROSSFADE_ENABLED] = transition == SongTransition.CROSSFADE
            if (transition != SongTransition.CROSSFADE) {
                prefs[Keys.GAPLESS_PLAYBACK_ENABLED] = transition == SongTransition.GAPLESS
            }
        }

        fun setLauncherIdentity(iconId: String, nameId: String) {
            prefs[Keys.LAUNCHER_ICON] = iconId
            prefs[Keys.LAUNCHER_NAME] = nameId
        }
        fun setUiPreset(preset: UiPreset) { prefs[Keys.UI_PRESET] = preset.name }
        fun setAppFont(font: AppFont) { prefs[Keys.APP_FONT] = font.name }
        fun setInstalledSources(sources: com.tanos.inami.model.InstalledSources) {
            prefs[Keys.INSTALLED_SOURCES] = settingsJson.encodeToString(sources)
        }
        fun enableSources(sources: com.tanos.inami.model.InstalledSources) {
            prefs[Keys.METADATA_ENRICHER_OPTIONS] = prefs[Keys.METADATA_ENRICHER_OPTIONS].orEmpty() + sources.options.map { it.name }
            prefs[Keys.TRANSLATION_PROVIDERS_ENABLED] =
                prefs[Keys.TRANSLATION_PROVIDERS_ENABLED].orEmpty() + sources.translations.map { it.name }
        }
        fun setCustomFont(font: com.tanos.inami.model.CustomFont?) {
            if (font == null) prefs.remove(Keys.CUSTOM_FONT) else prefs[Keys.CUSTOM_FONT] = settingsJson.encodeToString(font)
        }
        fun setProgressBarStyle(style: ProgressBarStyle) { prefs[Keys.PROGRESS_BAR_STYLE] = style.name }
        fun setProgressBarStateStyles(styles: ProgressBarStateStyles) {
            prefs[Keys.PROGRESS_BAR_DRAGGING_ENABLED] = styles.draggingEnabled
            prefs[Keys.PROGRESS_BAR_DRAGGING_STYLE] = styles.draggingStyle.name
            prefs[Keys.PROGRESS_BAR_PAUSED_ENABLED] = styles.pausedEnabled
            prefs[Keys.PROGRESS_BAR_PAUSED_STYLE] = styles.pausedStyle.name
        }
        fun setDefaultPlayerLayout(layout: DefaultPlayerLayout) { prefs[Keys.DEFAULT_PLAYER_LAYOUT] = layout.name }
        fun setFluidProgressEnabled(enabled: Boolean) { prefs[Keys.FLUID_PROGRESS] = enabled }
        fun setAnimationSpeed(speed: AnimationSpeed) { prefs[Keys.ANIMATION_SPEED] = speed.name }
        fun setVendorAnimationSpeed(speed: AnimationSpeed) {
            prefs[Keys.VENDOR_ANIMATION_SPEED] = speed.name
        }
        fun setReduceMotion(mode: ReduceMotion) { prefs[Keys.REDUCE_MOTION] = mode.name }
        fun setCornerRadiusDp(dp: Int?) {
            if (dp == null) prefs.remove(Keys.CORNER_RADIUS) else prefs[Keys.CORNER_RADIUS] = dp
        }
        fun setCornerOverrides(own: Map<CornerPart, Int>) {
            if (own.isEmpty()) prefs.remove(Keys.CORNER_OVERRIDES) else prefs[Keys.CORNER_OVERRIDES] = CornerSettings.encodeOwn(own)
        }
        fun setTabIndicatorStyle(style: TabIndicatorStyle) {
            prefs[Keys.TAB_INDICATOR_STYLE] = style.name
        }
        fun setNavRailSide(side: com.tanos.inami.model.NavRailSide) {
            prefs[Keys.NAV_RAIL_SIDE] = side.name
        }
        fun setSideNavStyle(style: com.tanos.inami.model.SideNavStyle) {
            prefs[Keys.SIDE_NAV_STYLE] = style.name
        }
        fun setBottomBarStyle(style: com.tanos.inami.model.BottomBarStyle) {
            prefs[Keys.BOTTOM_BAR_STYLE] = style.name
        }
        fun setBottomBarLabels(enabled: Boolean) {
            prefs[Keys.BOTTOM_BAR_LABELS] = enabled
        }
        fun setBottomBarAlbumBackdrop(enabled: Boolean) {
            prefs[Keys.BOTTOM_BAR_ALBUM_BACKDROP] = enabled
        }
        fun setMiniPlayerSkipButton(enabled: Boolean) {
            prefs[Keys.MINI_PLAYER_SKIP_BUTTON] = enabled
        }
        fun setMiniPlayerPlayButtonFilled(enabled: Boolean) {
            prefs[Keys.MINI_PLAYER_PLAY_BUTTON_FILLED] = enabled
        }
        fun setActivityIndicatorStyle(style: ActivityIndicatorStyle) {
            prefs[Keys.ACTIVITY_INDICATOR_STYLE] = style.name
        }
        fun setExpressiveVibrationsEnabled(enabled: Boolean) {
            prefs[Keys.EXPRESSIVE_VIBRATIONS] = enabled
        }
        fun setEnabledTabs(tabs: List<LibraryTab>) {
            prefs[Keys.ENABLED_TABS] = tabs.joinToString(",") { it.name }
        }

        fun setNormalizationMode(mode: NormalizationMode) { prefs[Keys.NORMALIZATION] = mode.name }
        fun setPreAmpDb(db: Float) { prefs[Keys.PRE_AMP_DB] = db }
        fun setFadeOnPause(enabled: Boolean) { prefs[Keys.FADE_ON_PAUSE] = enabled }
        fun setPlayOnHeadphones(enabled: Boolean) { prefs[Keys.PLAY_ON_HEADPHONES] = enabled }
        fun setPlayAlongsideApps(enabled: Boolean) { prefs[Keys.PLAY_ALONGSIDE_APPS] = enabled }
        fun setSoundShape(shape: SoundShape) { prefs[Keys.SOUND_SHAPE] = settingsJson.encodeToString(shape.sanitized()) }
        fun setSongGapSeconds(seconds: Int) { prefs[Keys.SONG_GAP_SECONDS] = seconds.coerceIn(SongGapRange) }
        fun setHideExplicitSongs(enabled: Boolean) { prefs[Keys.HIDE_EXPLICIT_SONGS] = enabled }
        fun setSkipSilence(enabled: Boolean) { prefs[Keys.SKIP_SILENCE] = enabled }
        fun setPlaybackRate(rate: PlaybackRate) {
            prefs[Keys.PLAYBACK_SPEED] = rate.speed
            prefs[Keys.PLAYBACK_PITCH_SEMITONES] = rate.semitones
            prefs[Keys.SPEED_PITCH_LINKED] = rate.linked
        }
        fun setAutomaticSleepTimerEnabled(enabled: Boolean) {
            prefs[Keys.AUTO_SLEEP_TIMER_ENABLED] = enabled
        }
        fun setAutomaticSleepTimerSchedule(schedule: AutomaticSleepTimerSchedule) {
            prefs[Keys.AUTO_SLEEP_TIMER_SCHEDULE] = schedule.name
        }
        fun setAutomaticSleepTimerBedtimeMinutes(minutes: Int) {
            prefs[Keys.AUTO_SLEEP_TIMER_BEDTIME_MINUTES] = minutes.coerceIn(0, 23 * 60 + 59)
        }
        fun setAutomaticSleepTimerInactivityChecks(checks: Set<AutomaticSleepTimerInactivityCheck>) {
            prefs[Keys.AUTO_SLEEP_TIMER_INACTIVITY_CHECKS] = checks.mapTo(mutableSetOf()) { it.name }
        }
        fun toggleSleepSign(sign: AutomaticSleepTimerInactivityCheck) {
            val current = Keys.sleepSigns(prefs) ?: AppSettings().automaticSleepTimerInactivityChecks
            setAutomaticSleepTimerInactivityChecks(if (sign in current) current - sign else current + sign)
        }
        fun setGaplessPlaybackEnabled(enabled: Boolean) { prefs[Keys.GAPLESS_PLAYBACK_ENABLED] = enabled }
        fun setSmartShuffleEnabled(enabled: Boolean) { prefs[Keys.SMART_SHUFFLE_ENABLED] = enabled }
        fun setCrossfadeEnabled(enabled: Boolean) { prefs[Keys.CROSSFADE_ENABLED] = enabled }
        fun setCrossfadeDurationMs(ms: Int) { prefs[Keys.CROSSFADE_DURATION] = ms }
        fun setVolumeNormalizationEnabled(enabled: Boolean) { prefs[Keys.VOLUME_NORM_ENABLED] = enabled }
        fun setEqualizer(settings: EqualizerAppSettings) {
            prefs[Keys.EQUALIZER_SETTINGS] = settingsJson.encodeToString(settings)
        }
        fun setExternalAudio(settings: ExternalAudioSettings) {
            prefs[Keys.EXTERNAL_AUDIO_SETTINGS] = settingsJson.encodeToString(settings)
        }
        fun updateExternalAudio(transform: (ExternalAudioSettings) -> ExternalAudioSettings) {
            val current = prefs[Keys.EXTERNAL_AUDIO_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<ExternalAudioSettings>(encoded) }.getOrNull() }
                ?: AppSettings().externalAudio
            setExternalAudio(transform(current))
        }
        fun setHeadGestures(settings: HeadGestureSettings) {
            prefs[Keys.HEAD_GESTURE_SETTINGS] = settingsJson.encodeToString(settings)
        }
        fun updateHeadGestures(transform: (HeadGestureSettings) -> HeadGestureSettings) {
            val current = prefs[Keys.HEAD_GESTURE_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<HeadGestureSettings>(encoded) }.getOrNull() }
                ?: AppSettings().headGestures
            setHeadGestures(transform(current))
        }
        fun setNetworking(settings: NetworkingSettings) {
            prefs[Keys.NETWORKING_SETTINGS] = settingsJson.encodeToString(settings)
        }
        fun updateNetworking(transform: (NetworkingSettings) -> NetworkingSettings) {
            val current = prefs[Keys.NETWORKING_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<NetworkingSettings>(encoded) }.getOrNull() }
                ?: AppSettings().networking
            setNetworking(transform(current))
        }
        fun setStreamingFallbacks(settings: StreamingFallbackSettings) {
            prefs[Keys.STREAMING_FALLBACK_SETTINGS] = settingsJson.encodeToString(settings)
        }
        fun updateStreamingFallbacks(transform: (StreamingFallbackSettings) -> StreamingFallbackSettings) {
            val current = prefs[Keys.STREAMING_FALLBACK_SETTINGS]
                ?.let { encoded ->
                    runCatching { settingsJson.decodeFromString<StreamingFallbackSettings>(encoded) }.getOrNull()
                }
                ?: AppSettings().streamingFallbacks
            setStreamingFallbacks(transform(current))
        }
        fun setRecycleBinRetentionDays(days: Int) { prefs[Keys.RECYCLE_RETENTION_DAYS] = days }
        fun setCacheLimits(limits: CacheLimits) {
            prefs[Keys.COVER_CACHE_LIMIT_MB] = limits.coversMb
            prefs[Keys.STREAM_CACHE_LIMIT_MB] = limits.streamsMb
        }
        fun updateListeningHabits(transform: (ListeningHabitsSettings) -> ListeningHabitsSettings) {
            val current = prefs[Keys.LISTENING_HABITS_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<ListeningHabitsSettings>(encoded) }.getOrNull() }
                ?: AppSettings().listeningHabits
            prefs[Keys.LISTENING_HABITS_SETTINGS] = settingsJson.encodeToString(transform(current))
        }
        fun setPlaylistShowCovers(enabled: Boolean) { prefs[Keys.PLAYLIST_SHOW_COVERS] = enabled }
        fun updateLibraryDisplay(transform: (LibraryDisplaySettings) -> LibraryDisplaySettings) {
            val current = prefs[Keys.LIBRARY_DISPLAY_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<LibraryDisplaySettings>(encoded) }.getOrNull() }
                ?: AppSettings().libraryDisplay
            prefs[Keys.LIBRARY_DISPLAY_SETTINGS] = settingsJson.encodeToString(transform(current))
        }
        fun setCrossSyncEnabled(enabled: Boolean) { prefs[Keys.CROSS_SYNC_ENABLED] = enabled }
        fun setCrossSyncTrigger(trigger: CrossSyncTrigger) { prefs[Keys.CROSS_SYNC_TRIGGER] = trigger.name }
        fun setImproveStreamedAlbumCovers(enabled: Boolean) { prefs[Keys.IMPROVE_STREAMED_COVERS] = enabled }
        fun setAutoEnrich(enabled: Boolean) { prefs[Keys.AUTO_ENRICH] = enabled }
        fun setAutoEnrichOnlineOnly(enabled: Boolean) { prefs[Keys.AUTO_ENRICH_ONLINE_ONLY] = enabled }
        fun setAutoRescanOnPermissionGrant(enabled: Boolean) { prefs[Keys.AUTO_RESCAN_ON_PERMISSION_GRANT] = enabled }
        fun setMetadataBackfillVersion(version: Int) { prefs[Keys.METADATA_BACKFILL_VERSION] = version }
        fun setMinimalQuickFilterEnabled(enabled: Boolean) { prefs[Keys.MINIMAL_QUICK_FILTER] = enabled }
        fun setMetadataEnricherOptions(options: Set<MetadataEnricherOption>) {
            prefs[Keys.METADATA_ENRICHER_OPTIONS] = options.mapTo(mutableSetOf()) { it.name }
        }
        fun setMetadataSources(options: Set<MetadataEnricherOption>, enabled: Boolean) {
            val current = prefs[Keys.METADATA_ENRICHER_OPTIONS].orEmpty()
            val names = options.mapTo(HashSet()) { it.name }
            prefs[Keys.METADATA_ENRICHER_OPTIONS] = if (enabled) current + names else current - names
        }
        fun setCustomMetadataProviders(providers: List<CustomMetadataProvider>) {
            prefs[Keys.CUSTOM_METADATA_PROVIDERS] = settingsJson.encodeToString(providers)
        }
        fun setFloatingLyrics(enabled: Boolean) { prefs[Keys.FLOATING_LYRICS] = enabled }
        fun updateFloatingLyrics(transform: (FloatingLyricsSettings) -> FloatingLyricsSettings) =
            FloatingLyricsStore.write(prefs, transform(FloatingLyricsStore.read(prefs)).normalized())
        fun setLyricsSource(source: LyricsSource) { prefs[Keys.LYRICS_SOURCE] = source.name }
        fun setTranslationProvidersEnabled(providers: Set<TranslationProvider>) {
            prefs[Keys.TRANSLATION_PROVIDERS_ENABLED] = providers.mapTo(mutableSetOf()) { it.name }
        }
        fun setTranslationEngines(used: List<TranslationProvider>) {
            val current = prefs[Keys.TRANSLATION_PROVIDER_ORDER]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<List<String>>(encoded) }.getOrNull() }
                .orEmpty()
                .mapNotNull { name -> TranslationProvider.entries.firstOrNull { it.name == name } }
            setTranslationProviderOrder(repairedTranslationOrder(used + current))
            setTranslationProvidersEnabled(used.toSet())
        }
        fun setTranslationProviderOrder(order: List<TranslationProvider>) {
            prefs[Keys.TRANSLATION_PROVIDER_ORDER] = settingsJson.encodeToString(order.map { it.name })
        }
        fun setTranslationTargetLanguage(code: String) { prefs[Keys.TRANSLATION_TARGET_LANGUAGE] = code }
        fun setAutoTranslateLyrics(enabled: Boolean) { prefs[Keys.AUTO_TRANSLATE_LYRICS] = enabled }
        fun setAutoTranslateComments(enabled: Boolean) { prefs[Keys.AUTO_TRANSLATE_COMMENTS] = enabled }
        fun setAutoSaveTranslations(enabled: Boolean) { prefs[Keys.AUTO_SAVE_TRANSLATIONS] = enabled }
        fun setAutomaticUpdateCheck(enabled: Boolean) { prefs[Keys.AUTOMATIC_UPDATE_CHECK] = enabled }
        fun setHideDuplicatesEnabled(enabled: Boolean) { prefs[Keys.HIDE_DUPLICATES] = enabled }
        fun setTelemetryEnabled(enabled: Boolean) { prefs[Keys.TELEMETRY_ENABLED] = enabled }
        fun setPlayerSwipeMode(mode: PlayerSwipeMode) { prefs[Keys.PLAYER_SWIPE_MODE] = mode.name }
        fun setShowTranslateIconOnLyrics(enabled: Boolean) { prefs[Keys.SHOW_TRANSLATE_ICON_ON_LYRICS] = enabled }
        fun setTranslatedLyricsPlace(place: com.tanos.inami.model.TranslatedLyricsPlace) { prefs[Keys.TRANSLATED_LYRICS_PLACE] = place.name }
        fun setLyricsRomanization(mode: com.tanos.inami.model.LyricsRomanization) { prefs[Keys.LYRICS_ROMANIZATION] = mode.name }
        fun setLyricsLook(look: LyricsLook) { prefs[Keys.LYRICS_LOOK] = look.name }
        fun updateLyricsStyle(transform: (LyricsStyle) -> LyricsStyle) {
            val current = prefs[Keys.LYRICS_STYLE]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<LyricsStyle>(encoded) }.getOrNull() }
                ?: AppSettings().lyricsStyle
            prefs[Keys.LYRICS_STYLE] = settingsJson.encodeToString(transform(current).normalized())
        }
        fun setLyricsLooseFileMatching(enabled: Boolean) { prefs[Keys.LYRICS_LOOSE_FILE_MATCHING] = enabled }
        fun setLyricsTimingOffsetMs(offsetMs: Int) {
            prefs[Keys.LYRICS_TIMING_OFFSET_MS] = normalizeLyricsTimingOffsetMs(offsetMs)
        }
        fun setPlayerLyricsFontScalePercent(percent: Int) {
            prefs[Keys.PLAYER_LYRICS_FONT_SCALE] = percent.coerceIn(
                PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT,
                PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT,
            )
        }
        fun setPlayerOneLineLyricsFontScalePercent(percent: Int) {
            prefs[Keys.PLAYER_ONE_LINE_LYRICS_FONT_SCALE] = percent.coerceIn(
                PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT,
                PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT,
            )
        }
        fun setPlayerCommentButton(enabled: Boolean) { prefs[Keys.PLAYER_COMMENT_BUTTON] = enabled }
        fun setPlayerTopBack(enabled: Boolean) { prefs[Keys.PLAYER_TOP_BACK] = enabled }
        fun setPlayerTopSongProperties(enabled: Boolean) { prefs[Keys.PLAYER_TOP_SONG_PROPERTIES] = enabled }
        fun setPlayerTopSleep(enabled: Boolean) { prefs[Keys.PLAYER_TOP_SLEEP] = enabled }
        fun setPlayerTopLyrics(enabled: Boolean) { prefs[Keys.PLAYER_TOP_LYRICS] = enabled }
        fun setPlayerTopQueue(enabled: Boolean) { prefs[Keys.PLAYER_TOP_QUEUE] = enabled }
        fun setPlayerShowShuffle(enabled: Boolean) { prefs[Keys.PLAYER_SHOW_SHUFFLE] = enabled }
        fun setPlayerShowRepeat(enabled: Boolean) { prefs[Keys.PLAYER_SHOW_REPEAT] = enabled }
        fun setPlayerShowLike(enabled: Boolean) { prefs[Keys.PLAYER_SHOW_LIKE] = enabled }
        fun setPlayerShowShare(enabled: Boolean) { prefs[Keys.PLAYER_SHOW_SHARE] = enabled }
        fun setPlayerShowDownload(enabled: Boolean) { prefs[Keys.PLAYER_SHOW_DOWNLOAD] = enabled }
        fun setPlayerShowLyrics(enabled: Boolean) { prefs[Keys.PLAYER_SHOW_LYRICS] = enabled }
        fun setPlayerBottomPrefAutoArtworkFallback(enabled: Boolean) {
            prefs[Keys.PLAYER_BOTTOM_PREF_AUTO_ARTWORK_FALLBACK] = enabled
        }
        fun setPlayerTopBarStyle(style: PlayerTopBarStyle) { prefs[Keys.PLAYER_TOP_BAR_STYLE] = style.name }
        fun setPlayerLikePosition(position: PlayerActionPosition) { prefs[Keys.PLAYER_LIKE_POSITION] = position.name }
        fun setPlayerSleepTimerPosition(position: PlayerActionPosition) { prefs[Keys.PLAYER_SLEEP_POSITION] = position.name }
        fun setPlayerLyricsPosition(position: PlayerActionPosition) { prefs[Keys.PLAYER_LYRICS_POSITION] = position.name }
        fun setPlayerQueuePosition(position: PlayerActionPosition) { prefs[Keys.PLAYER_QUEUE_POSITION] = position.name }
        fun setPlayerShufflePosition(position: PlayerActionPosition) { prefs[Keys.PLAYER_SHUFFLE_POSITION] = position.name }
        fun setPlayerRepeatPosition(position: PlayerActionPosition) { prefs[Keys.PLAYER_REPEAT_POSITION] = position.name }
        fun setPlayerCommentsPosition(position: PlayerActionPosition) { prefs[Keys.PLAYER_COMMENTS_POSITION] = position.name }
        fun setPlayerArtworkTapShowsLyrics(enabled: Boolean) { prefs[Keys.PLAYER_ARTWORK_TAP_LYRICS] = enabled }
        fun setPlayerAlwaysShowLyrics(enabled: Boolean) { prefs[Keys.PLAYER_ALWAYS_SHOW_LYRICS] = enabled }
        fun setPlayerCenterTrackInfo(enabled: Boolean) { prefs[Keys.PLAYER_CENTER_TRACK_INFO] = enabled }
        fun setPlayerPlayButtonCornerRadiusDp(radius: Int) {
            prefs[Keys.PLAYER_PLAY_CORNER_RADIUS] = radius.coerceIn(0, 36)
        }
        fun setPlayerPlayButtonWide(enabled: Boolean) { prefs[Keys.PLAYER_PLAY_WIDE] = enabled }
        fun setPlayerPlayButtonAnimateRadius(enabled: Boolean) { prefs[Keys.PLAYER_PLAY_ANIM_RADIUS] = enabled }
        fun setPlayerPlayButtonPlayingRadiusDp(radius: Int) {
            prefs[Keys.PLAYER_PLAY_PLAYING_RADIUS] = radius.coerceIn(0, 36)
        }
        fun setPlayerShowOneLineLyric(enabled: Boolean) { prefs[Keys.PLAYER_ONE_LINE_LYRIC] = enabled }
        fun setPlayerFloatingCard(enabled: Boolean) { prefs[Keys.PLAYER_FLOATING_CARD] = enabled }
        fun setPlayerShowSectionSeparator(enabled: Boolean) { prefs[Keys.PLAYER_SHOW_SEPARATOR] = enabled }
        fun setPlayerShowDragHandle(enabled: Boolean) { prefs[Keys.PLAYER_SHOW_DRAG_HANDLE] = enabled }
        fun setPlayerActionOrder(order: List<PlayerCustomAction>) {
            prefs[Keys.PLAYER_ACTION_ORDER] = order.distinct().joinToString(",") { it.name }
        }
        fun setPlayerStyle(style: PlayerStyle) {
            prefs[Keys.PLAYER_STYLE] = settingsJson.encodeToString(style)
        }
        fun setSavedPlayerLooks(looks: List<SavedPlayerLook>) {
            if (looks.isEmpty()) prefs.remove(Keys.SAVED_PLAYER_LOOKS) else prefs[Keys.SAVED_PLAYER_LOOKS] = settingsJson.encodeToString(looks)
        }
        fun setPlayerLook(look: AppSettings) {
            setUiPreset(look.uiPreset)
            setDefaultPlayerLayout(look.defaultPlayerLayout)
            setProgressBarStyle(look.progressBarStyle)
            setFluidProgressEnabled(look.fluidProgressEnabled)
            setPlayerTopBarStyle(look.playerTopBarStyle)
            setPlayerTopBack(look.playerTopShowBack)
            setPlayerTopSongProperties(look.playerTopShowSongProperties)
            setPlayerTopSleep(look.playerTopShowSleepTimer)
            setPlayerTopLyrics(look.playerTopShowLyrics)
            setPlayerTopQueue(look.playerTopShowQueue)
            setPlayerShowShuffle(look.playerShowShuffle)
            setPlayerShowRepeat(look.playerShowRepeat)
            setPlayerShowLike(look.playerShowLike)
            setPlayerShowLyrics(look.playerShowLyrics)
            setPlayerCommentButton(look.playerCommentButtonEnabled)
            setPlayerBottomPrefAutoArtworkFallback(look.playerBottomPrefAutoArtworkFallback)
            setPlayerLikePosition(look.playerLikePosition)
            setPlayerSleepTimerPosition(look.playerSleepTimerPosition)
            setPlayerLyricsPosition(look.playerLyricsPosition)
            setPlayerQueuePosition(look.playerQueuePosition)
            setPlayerShufflePosition(look.playerShufflePosition)
            setPlayerRepeatPosition(look.playerRepeatPosition)
            setPlayerCommentsPosition(look.playerCommentsPosition)
            setPlayerArtworkTapShowsLyrics(look.playerArtworkTapShowsLyrics)
            setPlayerAlwaysShowLyrics(look.playerAlwaysShowLyrics)
            setPlayerCenterTrackInfo(look.playerCenterTrackInfo)
            setPlayerPlayButtonCornerRadiusDp(look.playerPlayButtonCornerRadiusDp)
            setPlayerPlayButtonWide(look.playerPlayButtonWide)
            setPlayerPlayButtonAnimateRadius(look.playerPlayButtonAnimateRadius)
            setPlayerPlayButtonPlayingRadiusDp(look.playerPlayButtonPlayingRadiusDp)
            setPlayerShowOneLineLyric(look.playerShowOneLineLyric)
            setPlayerOneLineLyricsFontScalePercent(look.playerOneLineLyricsFontScalePercent)
            setPlayerShowSectionSeparator(look.playerShowSectionSeparator)
            setPlayerShowDragHandle(look.playerShowDragHandle)
            setPlayerActionOrder(look.playerActionOrder)
            setPlayerStyle(look.playerStyle)
            setClassicPlayerStyle(look.classicPlayerStyle)
            setPlayerShowShare(look.playerShowShare)
            setPlayerShowDownload(look.playerShowDownload)
            setVendorAnimationSpeed(look.vendorAnimationSpeed)
            setDiscodShrinkCoverOnPause(look.discodShrinkCoverOnPause)
            updateAmbience { it.copy(playerPosition = look.ambience.playerPosition) }
        }
        fun setClassicPlayerStyle(style: ClassicPlayerStyle) {
            prefs[Keys.CLASSIC_PLAYER_STYLE] = settingsJson.encodeToString(style)
        }
        fun setNotificationSmallIcon(icon: NotificationSmallIcon) {
            prefs[Keys.NOTIFICATION_SMALL_ICON] = icon.name
        }

        fun setNotificationPlayerActions(actions: List<NotificationPlayerAction>) {
            prefs[Keys.NOTIFICATION_PLAYER_ACTIONS] =
                normalizeNotificationPlayerActions(actions).joinToString(",") { it.name }
        }
        fun setDiscodShrinkCoverOnPause(enabled: Boolean) {
            prefs[Keys.DISCOD_SHRINK_COVER_ON_PAUSE] = enabled
        }

        fun setDownloadTreeUri(uri: String?) {
            if (uri == null) prefs.remove(Keys.DOWNLOAD_TREE) else prefs[Keys.DOWNLOAD_TREE] = uri
        }
        fun setDefaultDownloadFormat(format: DownloadFormat) { prefs[Keys.DOWNLOAD_FORMAT] = format.name }
        fun setMaxConcurrentDownloads(value: Int) {
            prefs[Keys.MAX_CONCURRENT_DOWNLOADS] = normalizeMaxConcurrentDownloads(value)
        }
        fun setDownloadOnWifiOnly(enabled: Boolean) { prefs[Keys.DOWNLOAD_WIFI_ONLY] = enabled }
        fun setStreamLikeDownloadSource(source: StreamLikeDownloadSource) {
            prefs[Keys.STREAM_LIKE_DOWNLOAD_SOURCE] = source.name
        }
        fun setSongRecognitionConsent(given: Boolean) { prefs[Keys.SONG_RECOGNITION_CONSENT] = given }
        fun setLegalDisclaimerAccepted(accepted: Boolean) { prefs[Keys.LEGAL_ACCEPTED] = accepted }
        fun setSetupCompleted(completed: Boolean) {
            // The key is only missing on a new install: running setup again stores false first.
            val firstTime = completed && prefs[Keys.SETUP_COMPLETED] == null
            if (firstTime && prefs[Keys.ENABLED_TABS] == null) setEnabledTabs(LibraryTab.NEW_INSTALL)
            prefs[Keys.SETUP_COMPLETED] = completed
        }
        fun setGoals(goals: Set<UserGoal>) { prefs[Keys.GOALS] = goals.mapTo(HashSet()) { it.name } }

        fun setSoulseekSearchEnabled(enabled: Boolean) { prefs[Keys.SOULSEEK_SEARCH] = enabled }
        fun setSoulseekStreamingEnabled(enabled: Boolean) { prefs[Keys.SOULSEEK_STREAMING] = enabled }
        fun setSoundCloudSearchEnabled(enabled: Boolean) { prefs[Keys.SOUNDCLOUD_SEARCH] = enabled }
        fun setResolveImportDownloadsEnabled(enabled: Boolean) { prefs[Keys.RESOLVE_IMPORT_DOWNLOADS] = enabled }
        fun setLikeAction(action: LikeAction, enabled: Boolean) {
            val current = Keys.likeActions(prefs) ?: AppSettings().likeActions
            prefs[Keys.LIKE_ACTIONS] = (if (enabled) current + action else current - action).mapTo(HashSet()) { it.name }
        }
        fun setActivityIndicatorMutedUntil(untilMs: Long) { prefs[Keys.ACTIVITY_MUTED_UNTIL] = untilMs }
        fun setStreamingEnabled(enabled: Boolean) { prefs[Keys.STREAMING_ENABLED] = enabled }
        fun setQueueEnd(choice: QueueEnd) {
            settleOldAutoplaySwitch()
            prefs[Keys.QUEUE_END] = choice.name
        }
        fun setFreshMixSuggestions(enabled: Boolean) {
            settleOldAutoplaySwitch()
            prefs[Keys.FRESH_MIX_SUGGESTIONS] = enabled
        }

        /** The autoplay switch this choice replaced also held back fresh mixes; someone who had it off keeps both off. */
        private fun settleOldAutoplaySwitch() {
            if (prefs[Keys.QUEUE_END] != null || prefs[Keys.AUTOPLAY_SIMILAR_SONGS] != false) return
            prefs[Keys.QUEUE_END] = QueueEnd.STOP.name
            prefs[Keys.FRESH_MIX_SUGGESTIONS] = false
        }
        fun setLastFmRecommendationImprovementEnabled(enabled: Boolean) {
            prefs[Keys.LASTFM_RECOMMENDATION_IMPROVEMENT] = enabled
        }
        fun setStrictYouTubeSearchEnabled(enabled: Boolean) { prefs[Keys.STRICT_YOUTUBE_SEARCH] = enabled }
        fun setEnsureYouTubeMusicResults(enabled: Boolean) { prefs[Keys.ENSURE_YOUTUBE_MUSIC_RESULTS] = enabled }
        fun setYouTubeMusicAutoDownloadPlaylists(enabled: Boolean) {
            prefs[Keys.YOUTUBE_MUSIC_AUTO_DOWNLOAD_PLAYLISTS] = enabled
        }
        fun setYouTubeMusicAutoDownloadLiked(enabled: Boolean) {
            prefs[Keys.YOUTUBE_MUSIC_AUTO_DOWNLOAD_LIKED] = enabled
        }
        fun setYouTubeDns(service: DnsService) { prefs[Keys.YOUTUBE_DNS] = service.name }
        fun setYtDlpAutoUpdate(mode: YtDlpAutoUpdate) { prefs[Keys.YT_DLP_AUTO_UPDATE] = mode.name }
        fun setAiMusic(settings: com.tanos.inami.model.AiMusicSettings) { prefs[Keys.AI_MUSIC] = settingsJson.encodeToString(settings) }
        fun setNewPipeResolveAmount(amount: Int) {
            prefs[Keys.NEWPIPE_RESOLVE_AMOUNT] = amount.coerceIn(1, 24)
        }
        fun setYtDlpCustomArguments(arguments: String) {
            prefs[Keys.YT_DLP_CUSTOM_ARGUMENTS] = arguments
        }
        fun setShowExtraSearchInformation(enabled: Boolean) {
            prefs[Keys.SHOW_EXTRA_SEARCH_INFORMATION] = enabled
        }
        fun setDeezerArtistSearchEnabled(enabled: Boolean) {
            prefs[Keys.DEEZER_ARTIST_SEARCH_ENABLED] = enabled
        }
        fun setFindMissingAlbumSongs(enabled: Boolean) {
            prefs[Keys.FIND_MISSING_ALBUM_SONGS] = enabled
        }
        fun setProcessLyrics(enabled: Boolean) { prefs[Keys.PROCESS_LYRICS] = enabled }
        fun setWordSyncedLyrics(enabled: Boolean) { prefs[Keys.WORD_SYNCED_LYRICS] = enabled }
        fun setPredictiveWordLyrics(enabled: Boolean) { prefs[Keys.PREDICTIVE_WORD_LYRICS] = enabled }
        fun setSearchByLyricsEnabled(enabled: Boolean) { prefs[Keys.SEARCH_BY_LYRICS_ENABLED] = enabled }
        fun setLyricsPreIndexEnabled(enabled: Boolean) { prefs[Keys.LYRICS_PRE_INDEX_ENABLED] = enabled }
        fun setLyricsIndexSnapshot(snapshot: LyricsIndexSnapshot) {
            prefs[Keys.LYRICS_INDEX_SNAPSHOT] = settingsJson.encodeToString(snapshot)
        }
        fun setSoulseekUsername(username: String) { prefs[Keys.SOULSEEK_USERNAME] = username }
        fun updateSoulseekHiddenUploaders(
            transform: (com.tanos.inami.model.SoulseekHiddenUploaders) -> com.tanos.inami.model.SoulseekHiddenUploaders,
        ) {
            val current = prefs[Keys.SOULSEEK_HIDDEN_UPLOADERS].toSoulseekHiddenUploaders()
            prefs[Keys.SOULSEEK_HIDDEN_UPLOADERS] = settingsJson.encodeToString(transform(current))
        }
        fun setScrobblingEnabled(enabled: Boolean) { prefs[Keys.SCROBBLING] = enabled }
        fun setLastFmPreferences(preferences: com.tanos.inami.model.LastFmPreferences) {
            prefs[Keys.LASTFM_PREFERENCES] = settingsJson.encodeToString(preferences)
        }
        fun updateLastFmPreferences(transform: (com.tanos.inami.model.LastFmPreferences) -> com.tanos.inami.model.LastFmPreferences) {
            val current = prefs[Keys.LASTFM_PREFERENCES]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<com.tanos.inami.model.LastFmPreferences>(encoded) }.getOrNull() }
            setLastFmPreferences(transform(current ?: AppSettings().lastFm))
        }
        fun setHomeLayout(layout: com.tanos.inami.model.HomeLayout) {
            prefs[Keys.HOME_LAYOUT] = settingsJson.encodeToString(layout)
        }
        fun updateHomeLayout(transform: (com.tanos.inami.model.HomeLayout) -> com.tanos.inami.model.HomeLayout) {
            val current = prefs[Keys.HOME_LAYOUT]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<com.tanos.inami.model.HomeLayout>(encoded) }.getOrNull() }
            setHomeLayout(transform(current ?: AppSettings().homeLayout))
        }
        fun setDuplicateRules(rules: com.tanos.inami.model.DuplicateRules) {
            prefs[Keys.DUPLICATE_RULES] = settingsJson.encodeToString(rules)
        }
        fun updateEnricherBehavior(
            transform: (com.tanos.inami.model.EnricherBehavior) -> com.tanos.inami.model.EnricherBehavior,
        ) {
            prefs[Keys.ENRICHER_BEHAVIOR] = settingsJson.encodeToString(transform(prefs[Keys.ENRICHER_BEHAVIOR].toEnricherBehavior()))
        }
        fun setSponsorBlock(settings: com.tanos.inami.model.SponsorBlockSettings) {
            prefs[Keys.SPONSOR_BLOCK] = settingsJson.encodeToString(settings)
        }
        fun updateAmbience(transform: (com.tanos.inami.model.AmbienceSettings) -> com.tanos.inami.model.AmbienceSettings) {
            val current = prefs[Keys.AMBIENCE]
                ?.let { runCatching { settingsJson.decodeFromString<com.tanos.inami.model.AmbienceSettings>(it) }.getOrNull() }
                ?: com.tanos.inami.model.AmbienceSettings()
            val updated = transform(current)
            if (updated != current) prefs[Keys.AMBIENCE] = settingsJson.encodeToString(updated)
        }
        fun setReplaceSettingsWithProfile(enabled: Boolean) {
            prefs[Keys.REPLACE_SETTINGS_WITH_PROFILE] = enabled
        }

        fun updateSafTrees(change: (Set<String>) -> Set<String>) { prefs[Keys.SAF_TREES] = change(prefs[Keys.SAF_TREES].orEmpty()) }
        fun updateIgnoredSafTrees(change: (Set<String>) -> Set<String>) {
            prefs[Keys.IGNORED_SAF_TREES] = change(prefs[Keys.IGNORED_SAF_TREES].orEmpty())
        }
        fun setDebugCorruptedSongIds(ids: Set<String>) { prefs[Keys.DEBUG_CORRUPTED_SONG_IDS] = ids }
    }

    private object FloatingLyricsStore {
        fun read(prefs: Preferences): FloatingLyricsSettings {
            val defaults = FloatingLyricsSettings()
            return FloatingLyricsSettings(
                cardColor = prefs[Keys.FL_BG_COLOR],
                textColor = prefs[Keys.FL_TEXT_COLOR],
                font = AppFont.fromStored(prefs[Keys.FL_FONT]) ?: defaults.font,
                fontSizeSp = prefs[Keys.FL_FONT_SIZE] ?: defaults.fontSizeSp,
                cornerRadiusDp = prefs[Keys.FL_CORNER_RADIUS] ?: defaults.cornerRadiusDp,
                paddingDp = prefs[Keys.FL_PADDING] ?: defaults.paddingDp,
                locked = prefs[Keys.FL_LOCKED] ?: defaults.locked,
                lineCount = prefs[Keys.FL_LINE_COUNT] ?: defaults.lineCount,
                animation = FloatingLyricAnimation.entries.find { it.name == prefs[Keys.FL_ANIMATION] } ?: defaults.animation,
                opacityPercent = prefs[Keys.FL_OPACITY] ?: defaults.opacityPercent,
                noBackground = prefs[Keys.FL_NO_BG] ?: defaults.noBackground,
                autoContrast = prefs[Keys.FL_AUTO_CONTRAST] ?: defaults.autoContrast,
                layout = prefs[Keys.FL_LAYOUT]
                    ?.let { encoded -> runCatching { settingsJson.decodeFromString<FloatingLyricsLayout>(encoded) }.getOrNull() }
                    ?: defaults.layout,
            ).normalized()
        }

        fun write(prefs: androidx.datastore.preferences.core.MutablePreferences, settings: FloatingLyricsSettings) {
            fun put(key: Preferences.Key<Long>, color: Long?) {
                if (color == null) prefs.remove(key) else prefs[key] = color
            }
            put(Keys.FL_BG_COLOR, settings.cardColor)
            put(Keys.FL_TEXT_COLOR, settings.textColor)
            prefs[Keys.FL_FONT] = settings.font.name
            prefs[Keys.FL_FONT_SIZE] = settings.fontSizeSp
            prefs[Keys.FL_CORNER_RADIUS] = settings.cornerRadiusDp
            prefs[Keys.FL_PADDING] = settings.paddingDp
            prefs[Keys.FL_LOCKED] = settings.locked
            prefs[Keys.FL_LINE_COUNT] = settings.lineCount
            prefs[Keys.FL_ANIMATION] = settings.animation.name
            prefs[Keys.FL_OPACITY] = settings.opacityPercent
            prefs[Keys.FL_NO_BG] = settings.noBackground
            prefs[Keys.FL_AUTO_CONTRAST] = settings.autoContrast
            prefs[Keys.FL_LAYOUT] = settingsJson.encodeToString(settings.layout)
        }
    }

    private object Keys {
        fun likeActions(prefs: Preferences): Set<LikeAction>? =
            prefs[LIKE_ACTIONS]?.mapNotNullTo(HashSet()) { name -> LikeAction.entries.firstOrNull { it.name == name } }

        fun sleepSigns(prefs: Preferences): Set<AutomaticSleepTimerInactivityCheck>? = prefs[AUTO_SLEEP_TIMER_INACTIVITY_CHECKS]
            ?.mapNotNullTo(HashSet()) { name -> AutomaticSleepTimerInactivityCheck.entries.firstOrNull { it.name == name } }

        val NAV_MODE = stringPreferencesKey("nav_mode")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val AMOLED_DARK = booleanPreferencesKey("amoled_dark")
        val CUSTOM_SEED = androidx.datastore.preferences.core.longPreferencesKey("custom_seed_argb")

        /** The own accent while the wallpaper colours are in use. */
        val OWN_SEED = androidx.datastore.preferences.core.longPreferencesKey("own_seed_argb")
        val OWN_PRESET = stringPreferencesKey("own_theme_preset")
        val SYNC_THEME_TO_ALBUM = booleanPreferencesKey("sync_theme_to_album")
        val COVER_TINTED_BACKGROUNDS = booleanPreferencesKey("cover_tinted_backgrounds")
        val COVER_TINTED_PLAYER = booleanPreferencesKey("cover_tinted_player")
        val LAUNCHER_ICON = stringPreferencesKey("launcher_icon")
        val LAUNCHER_NAME = stringPreferencesKey("launcher_name")
        val NORMALIZATION = stringPreferencesKey("normalization_mode")
        val PRE_AMP_DB = floatPreferencesKey("pre_amp_db")
        val FADE_ON_PAUSE = booleanPreferencesKey("fade_on_pause")
        val PLAY_ON_HEADPHONES = booleanPreferencesKey("play_on_headphones")
        val PLAY_ALONGSIDE_APPS = booleanPreferencesKey("play_alongside_apps")
        val SOUND_SHAPE = stringPreferencesKey("sound_shape")
        val SONG_GAP_SECONDS = intPreferencesKey("song_gap_seconds")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val PLAYBACK_PITCH_SEMITONES = intPreferencesKey("playback_pitch_semitones")
        val SPEED_PITCH_LINKED = booleanPreferencesKey("speed_pitch_linked")
        val AUTO_SLEEP_TIMER_ENABLED = booleanPreferencesKey("auto_sleep_timer_enabled")
        val AUTO_SLEEP_TIMER_SCHEDULE = stringPreferencesKey("auto_sleep_timer_schedule")
        val AUTO_SLEEP_TIMER_BEDTIME_MINUTES =
            androidx.datastore.preferences.core.intPreferencesKey("auto_sleep_timer_bedtime_minutes")
        val AUTO_SLEEP_TIMER_INACTIVITY_CHECKS =
            stringSetPreferencesKey("auto_sleep_timer_inactivity_checks")
        val GAPLESS_PLAYBACK_ENABLED = booleanPreferencesKey("gapless_playback_enabled")
        val SMART_SHUFFLE_ENABLED = booleanPreferencesKey("smart_shuffle_enabled")
        val CROSSFADE_ENABLED = booleanPreferencesKey("crossfade_enabled")
        val CROSSFADE_DURATION = androidx.datastore.preferences.core.intPreferencesKey("crossfade_duration_ms")
        val VOLUME_NORM_ENABLED = booleanPreferencesKey("volume_normalization_enabled")
        val EQUALIZER_SETTINGS = stringPreferencesKey("equalizer_settings")
        val EXTERNAL_AUDIO_SETTINGS = stringPreferencesKey("external_audio_settings")
        val NETWORKING_SETTINGS = stringPreferencesKey("networking_settings")
        val HEAD_GESTURE_SETTINGS = stringPreferencesKey("head_gesture_settings")
        val STREAMING_FALLBACK_SETTINGS = stringPreferencesKey("streaming_fallback_settings")
        val LISTENING_HABITS_SETTINGS = stringPreferencesKey("listening_habits_settings")
        val LIBRARY_DISPLAY_SETTINGS = stringPreferencesKey("library_display_settings")
        val RECYCLE_RETENTION_DAYS = androidx.datastore.preferences.core.intPreferencesKey("recycle_bin_retention_days")
        val COVER_CACHE_LIMIT_MB = intPreferencesKey("cover_cache_limit_mb")
        val STREAM_CACHE_LIMIT_MB = intPreferencesKey("stream_cache_limit_mb")
        val PLAYLIST_SHOW_COVERS = androidx.datastore.preferences.core.booleanPreferencesKey("playlist_show_covers")
        val CROSS_SYNC_ENABLED = booleanPreferencesKey("cross_sync_enabled")
        val CROSS_SYNC_TRIGGER = stringPreferencesKey("cross_sync_trigger")
        val IMPROVE_STREAMED_COVERS = booleanPreferencesKey("improve_streamed_covers")
        val AUTO_ENRICH = booleanPreferencesKey("auto_enrich")
        val AUTO_ENRICH_ONLINE_ONLY = booleanPreferencesKey("auto_enrich_online_only")
        val AUTO_RESCAN_ON_PERMISSION_GRANT = booleanPreferencesKey("auto_rescan_on_permission_grant")
        val METADATA_BACKFILL_VERSION = androidx.datastore.preferences.core.intPreferencesKey("metadata_backfill_version")
        val MINIMAL_QUICK_FILTER = booleanPreferencesKey("minimal_quick_filter")
        val METADATA_ENRICHER_OPTIONS = stringSetPreferencesKey("metadata_enricher_options")
        val CUSTOM_METADATA_PROVIDERS = stringPreferencesKey("custom_metadata_providers")
        val FLOATING_LYRICS = booleanPreferencesKey("floating_lyrics")
        val FL_BG_COLOR = androidx.datastore.preferences.core.longPreferencesKey("floating_lyrics_bg_color")
        val FL_TEXT_COLOR = androidx.datastore.preferences.core.longPreferencesKey("floating_lyrics_text_color")
        val FL_FONT = stringPreferencesKey("floating_lyrics_font")
        val FL_FONT_SIZE = androidx.datastore.preferences.core.intPreferencesKey("floating_lyrics_font_size_sp")
        val FL_CORNER_RADIUS = androidx.datastore.preferences.core.intPreferencesKey("floating_lyrics_corner_radius_dp")
        val FL_PADDING = androidx.datastore.preferences.core.intPreferencesKey("floating_lyrics_padding_dp")
        val FL_LOCKED = booleanPreferencesKey("floating_lyrics_locked")
        val FL_LINE_COUNT = androidx.datastore.preferences.core.intPreferencesKey("floating_lyrics_line_count")
        val FL_ANIMATION = stringPreferencesKey("floating_lyrics_animation")
        val FL_OPACITY = androidx.datastore.preferences.core.intPreferencesKey("floating_lyrics_opacity")
        val FL_NO_BG = booleanPreferencesKey("floating_lyrics_no_background")
        val FL_AUTO_CONTRAST = booleanPreferencesKey("floating_lyrics_auto_contrast")
        val FL_LAYOUT = stringPreferencesKey("floating_lyrics_layout")
        val LYRICS_SOURCE = stringPreferencesKey("lyrics_source")
        val TRANSLATION_PROVIDERS_ENABLED = stringSetPreferencesKey("translation_providers_enabled")
        val TRANSLATION_PROVIDER_ORDER = stringPreferencesKey("translation_provider_order")
        val TRANSLATION_TARGET_LANGUAGE = stringPreferencesKey("translation_target_language")
        val AUTO_TRANSLATE_LYRICS = booleanPreferencesKey("auto_translate_lyrics")
        val AUTO_TRANSLATE_COMMENTS = booleanPreferencesKey("auto_translate_comments")
        val AUTO_SAVE_TRANSLATIONS = booleanPreferencesKey("auto_save_translations")
        val AUTOMATIC_UPDATE_CHECK = booleanPreferencesKey("automatic_update_check")
        val HIDE_DUPLICATES = booleanPreferencesKey("hide_duplicates")
        val TELEMETRY_ENABLED = booleanPreferencesKey("telemetry_enabled")
        val PLAYER_SWIPE_MODE = stringPreferencesKey("player_swipe_mode")
        val SHOW_TRANSLATE_ICON_ON_LYRICS = booleanPreferencesKey("show_translate_icon_on_lyrics")
        val TRANSLATED_LYRICS_PLACE = stringPreferencesKey("translated_lyrics_place")
        val LYRICS_ROMANIZATION = stringPreferencesKey("lyrics_romanization")
        val LYRICS_LOOK = stringPreferencesKey("lyrics_look")
        val LYRICS_STYLE = stringPreferencesKey("lyrics_style")
        val LYRICS_LOOSE_FILE_MATCHING = booleanPreferencesKey("lyrics_loose_file_matching")
        val LYRICS_TIMING_OFFSET_MS = intPreferencesKey("lyrics_timing_offset_ms")
        val PLAYER_LYRICS_FONT_SCALE = intPreferencesKey("player_lyrics_font_scale_percent")
        val PLAYER_ONE_LINE_LYRICS_FONT_SCALE = intPreferencesKey("player_one_line_lyrics_font_scale_percent")
        val PLAYER_COMMENT_BUTTON = booleanPreferencesKey("player_comment_button")
        val PLAYER_TOP_BACK = booleanPreferencesKey("player_top_back")
        val PLAYER_TOP_SONG_PROPERTIES = booleanPreferencesKey("player_top_song_properties")
        val PLAYER_TOP_SLEEP = booleanPreferencesKey("player_top_sleep")
        val PLAYER_TOP_LYRICS = booleanPreferencesKey("player_top_lyrics")
        val PLAYER_TOP_QUEUE = booleanPreferencesKey("player_top_queue")
        val PLAYER_SHOW_SHUFFLE = booleanPreferencesKey("player_show_shuffle")
        val PLAYER_SHOW_REPEAT = booleanPreferencesKey("player_show_repeat")
        val PLAYER_SHOW_LIKE = booleanPreferencesKey("player_show_like")
        val PLAYER_SHOW_SHARE = booleanPreferencesKey("player_show_share")
        val PLAYER_SHOW_DOWNLOAD = booleanPreferencesKey("player_show_download")
        val PLAYER_SHOW_LYRICS = booleanPreferencesKey("player_show_lyrics")
        val PLAYER_BOTTOM_PREF_AUTO_ARTWORK_FALLBACK = booleanPreferencesKey("player_bottom_pref_auto_artwork_fallback")
        val PLAYER_TOP_BAR_STYLE = stringPreferencesKey("player_top_bar_style")
        val PLAYER_LIKE_POSITION = stringPreferencesKey("player_like_position")
        val PLAYER_SLEEP_POSITION = stringPreferencesKey("player_sleep_position")
        val PLAYER_LYRICS_POSITION = stringPreferencesKey("player_lyrics_position")
        val PLAYER_QUEUE_POSITION = stringPreferencesKey("player_queue_position")
        val PLAYER_SHUFFLE_POSITION = stringPreferencesKey("player_shuffle_position")
        val PLAYER_REPEAT_POSITION = stringPreferencesKey("player_repeat_position")
        val PLAYER_COMMENTS_POSITION = stringPreferencesKey("player_comments_position")
        val PLAYER_ARTWORK_TAP_LYRICS = booleanPreferencesKey("player_artwork_tap_lyrics")
        val PLAYER_ALWAYS_SHOW_LYRICS = booleanPreferencesKey("player_always_show_lyrics")
        val PLAYER_CENTER_TRACK_INFO = booleanPreferencesKey("player_center_track_info")
        val PLAYER_PLAY_CORNER_RADIUS = androidx.datastore.preferences.core.intPreferencesKey("player_play_corner_radius")
        val PLAYER_PLAY_WIDE = androidx.datastore.preferences.core.booleanPreferencesKey("player_play_wide")
        val PLAYER_PLAY_ANIM_RADIUS = androidx.datastore.preferences.core.booleanPreferencesKey("player_play_anim_radius")
        val PLAYER_PLAY_PLAYING_RADIUS = androidx.datastore.preferences.core.intPreferencesKey("player_play_playing_radius")
        val PLAYER_ONE_LINE_LYRIC = androidx.datastore.preferences.core.booleanPreferencesKey("player_one_line_lyric")
        val PLAYER_FLOATING_CARD = androidx.datastore.preferences.core.booleanPreferencesKey("player_floating_card")
        val PLAYER_SHOW_SEPARATOR = booleanPreferencesKey("player_show_separator")
        val PLAYER_SHOW_DRAG_HANDLE = booleanPreferencesKey("player_show_drag_handle")
        val PLAYER_ACTION_ORDER = stringPreferencesKey("player_action_order")
        val PLAYER_STYLE = stringPreferencesKey("player_style")
        val CLASSIC_PLAYER_STYLE = stringPreferencesKey("classic_player_style")
        val SAVED_PLAYER_LOOKS = stringPreferencesKey("saved_player_looks")
        val NOTIFICATION_PLAYER_ACTIONS = stringPreferencesKey("notification_player_actions")
        val NOTIFICATION_SMALL_ICON = stringPreferencesKey("notification_small_icon")
        val DISCOD_SHRINK_COVER_ON_PAUSE = booleanPreferencesKey("samsung_shrink_cover_on_pause")
        val DOWNLOAD_TREE = stringPreferencesKey("download_tree_uri")
        val DOWNLOAD_FORMAT = stringPreferencesKey("download_format")
        val MAX_CONCURRENT_DOWNLOADS = intPreferencesKey("max_concurrent_downloads")
        val DOWNLOAD_WIFI_ONLY = booleanPreferencesKey("download_wifi_only")
        val STREAM_LIKE_DOWNLOAD_SOURCE = stringPreferencesKey("stream_like_download_source")
        val SONG_RECOGNITION_CONSENT = booleanPreferencesKey("song_recognition_consent")
        val LEGAL_ACCEPTED = booleanPreferencesKey("legal_disclaimer_accepted")
        val SETUP_COMPLETED = booleanPreferencesKey("setup_completed")
        val GOALS = stringSetPreferencesKey("goals")
        val SOULSEEK_SEARCH = booleanPreferencesKey("soulseek_search_enabled")
        val SOULSEEK_STREAMING = booleanPreferencesKey("soulseek_streaming_enabled")
        val SOUNDCLOUD_SEARCH = booleanPreferencesKey("soundcloud_search_enabled")
        val RESOLVE_IMPORT_DOWNLOADS = booleanPreferencesKey("resolve_import_downloads_enabled")
        val LIKE_ACTIONS = stringSetPreferencesKey("like_actions")
        val ACTIVITY_MUTED_UNTIL = androidx.datastore.preferences.core.longPreferencesKey("activity_indicator_muted_until")
        val STREAMING_ENABLED = booleanPreferencesKey("streaming_enabled")
        val AUTOPLAY_SIMILAR_SONGS = booleanPreferencesKey("autoplay_similar_songs")
        val QUEUE_END = stringPreferencesKey("queue_end")
        val FRESH_MIX_SUGGESTIONS = booleanPreferencesKey("fresh_mix_suggestions")
        val LASTFM_RECOMMENDATION_IMPROVEMENT = booleanPreferencesKey("lastfm_recommendation_improvement")
        val YOUTUBE_DNS = stringPreferencesKey("youtube_dns")
        val YT_DLP_AUTO_UPDATE = stringPreferencesKey("yt_dlp_auto_update")
        val HIDE_EXPLICIT_SONGS = booleanPreferencesKey("hide_explicit_songs")
        val AI_MUSIC = stringPreferencesKey("ai_music")
        val STRICT_YOUTUBE_SEARCH = booleanPreferencesKey("strict_youtube_search_enabled")
        val ENSURE_YOUTUBE_MUSIC_RESULTS = booleanPreferencesKey("ensure_youtube_music_results")
        val YOUTUBE_MUSIC_AUTO_DOWNLOAD_PLAYLISTS =
            booleanPreferencesKey("youtube_music_auto_download_playlists")
        val YOUTUBE_MUSIC_AUTO_DOWNLOAD_LIKED =
            booleanPreferencesKey("youtube_music_auto_download_liked")
        val NEWPIPE_RESOLVE_AMOUNT = androidx.datastore.preferences.core.intPreferencesKey("newpipe_resolve_amount")
        val YT_DLP_CUSTOM_ARGUMENTS = stringPreferencesKey("yt_dlp_custom_arguments")
        val SHOW_EXTRA_SEARCH_INFORMATION = booleanPreferencesKey("show_extra_search_information")
        val DEEZER_ARTIST_SEARCH_ENABLED = booleanPreferencesKey("deezer_artist_search_enabled")
        val FIND_MISSING_ALBUM_SONGS = booleanPreferencesKey("find_missing_album_songs")
        val PROCESS_LYRICS = booleanPreferencesKey("process_lyrics")
        val WORD_SYNCED_LYRICS = booleanPreferencesKey("word_synced_lyrics")
        val PREDICTIVE_WORD_LYRICS = booleanPreferencesKey("predictive_word_lyrics")
        val SEARCH_BY_LYRICS_ENABLED = booleanPreferencesKey("search_by_lyrics_enabled")
        val LYRICS_PRE_INDEX_ENABLED = booleanPreferencesKey("lyrics_pre_index_enabled")
        val LYRICS_INDEX_SNAPSHOT = stringPreferencesKey("lyrics_index_snapshot")
        val SOULSEEK_USERNAME = stringPreferencesKey("soulseek_username")
        val SOULSEEK_HIDDEN_UPLOADERS = stringPreferencesKey("soulseek_hidden_uploaders")
        val SCROBBLING = booleanPreferencesKey("scrobbling_enabled")
        val LASTFM_PREFERENCES = stringPreferencesKey("lastfm_preferences")
        val HOME_LAYOUT = stringPreferencesKey("home_layout")
        val DUPLICATE_RULES = stringPreferencesKey("duplicate_rules")
        val ENRICHER_BEHAVIOR = stringPreferencesKey("enricher_behavior")
        val SPONSOR_BLOCK = stringPreferencesKey("sponsor_block")
        val AMBIENCE = stringPreferencesKey("ambience")
        val REPLACE_SETTINGS_WITH_PROFILE = booleanPreferencesKey("replace_settings_with_profile")
        val ALBUM_SEED = androidx.datastore.preferences.core.longPreferencesKey("album_seed_argb")
        val SAF_TREES = stringSetPreferencesKey("saf_trees")
        val IGNORED_SAF_TREES = stringSetPreferencesKey("ignored_saf_trees")
        val DEBUG_CORRUPTED_SONG_IDS = stringSetPreferencesKey("debug_corrupted_song_ids")
        val UI_PRESET = stringPreferencesKey("ui_preset")
        val APP_FONT = stringPreferencesKey("app_font")
        val CUSTOM_FONT = stringPreferencesKey("custom_font")
        val INSTALLED_SOURCES = stringPreferencesKey("installed_sources")
        val PROGRESS_BAR_STYLE = stringPreferencesKey("progress_bar_style")
        val PROGRESS_BAR_DRAGGING_ENABLED = booleanPreferencesKey("progress_bar_dragging_enabled")
        val PROGRESS_BAR_DRAGGING_STYLE = stringPreferencesKey("progress_bar_dragging_style")
        val PROGRESS_BAR_PAUSED_ENABLED = booleanPreferencesKey("progress_bar_paused_enabled")
        val PROGRESS_BAR_PAUSED_STYLE = stringPreferencesKey("progress_bar_paused_style")
        val DEFAULT_PLAYER_LAYOUT = stringPreferencesKey("default_player_layout")
        val FLUID_PROGRESS = booleanPreferencesKey("fluid_progress")
        val ANIMATION_SPEED = stringPreferencesKey("animation_speed")
        val VENDOR_ANIMATION_SPEED = stringPreferencesKey("vendor_animation_speed")
        val REDUCE_MOTION = stringPreferencesKey("reduce_motion")
        val CORNER_RADIUS = androidx.datastore.preferences.core.intPreferencesKey("corner_radius_dp")
        val CORNER_OVERRIDES = stringPreferencesKey("corner_overrides")
        val TAB_INDICATOR_STYLE = stringPreferencesKey("tab_indicator_style")
        val NAV_RAIL_SIDE = stringPreferencesKey("nav_rail_side")
        val SIDE_NAV_STYLE = stringPreferencesKey("side_nav_style")
        val BOTTOM_BAR_STYLE = stringPreferencesKey("bottom_bar_style")
        val BOTTOM_BAR_LABELS = booleanPreferencesKey("bottom_bar_labels")
        val BOTTOM_BAR_ALBUM_BACKDROP = booleanPreferencesKey("bottom_bar_album_backdrop")
        val MINI_PLAYER_SKIP_BUTTON = booleanPreferencesKey("mini_player_skip_button")
        val MINI_PLAYER_PLAY_BUTTON_FILLED = booleanPreferencesKey("mini_player_play_button_filled")
        val ACTIVITY_INDICATOR_STYLE = stringPreferencesKey("activity_indicator_style")
        val EXPRESSIVE_VIBRATIONS = booleanPreferencesKey("expressive_vibrations")
        val ENABLED_TABS = stringPreferencesKey("enabled_tabs")
    }

    private fun Preferences.decodeDuplicateRules(): com.tanos.inami.model.DuplicateRules =
        this[Keys.DUPLICATE_RULES]
            ?.let { encoded -> runCatching { settingsJson.decodeFromString<com.tanos.inami.model.DuplicateRules>(encoded) }.getOrNull() }
            ?: com.tanos.inami.model.DuplicateRules()

    private fun Preferences.toAppSettings(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            navMode = enumOrDefault(this[Keys.NAV_MODE], defaults.navMode),
            themeMode = enumOrDefault(this[Keys.THEME_MODE], defaults.themeMode),
            themePresetId = ThemePresetId.fromStored(this[Keys.THEME_PRESET]) ?: defaults.themePresetId,
            useDynamicColor = this[Keys.DYNAMIC_COLOR] ?: defaults.useDynamicColor,
            amoledDark = this[Keys.AMOLED_DARK] ?: defaults.amoledDark,
            customSeedColor = this[Keys.CUSTOM_SEED],
            syncThemeToAlbum = this[Keys.SYNC_THEME_TO_ALBUM] ?: defaults.syncThemeToAlbum,
            coverTintedBackgrounds = this[Keys.COVER_TINTED_BACKGROUNDS] ?: defaults.coverTintedBackgrounds,
            coverTintedPlayer = this[Keys.COVER_TINTED_PLAYER] ?: defaults.coverTintedPlayer,
            launcherIconId = this[Keys.LAUNCHER_ICON] ?: defaults.launcherIconId,
            launcherNameId = this[Keys.LAUNCHER_NAME] ?: defaults.launcherNameId,
            uiPreset = UiPreset.fromStored(this[Keys.UI_PRESET]) ?: defaults.uiPreset,
            appFont = AppFont.fromStored(this[Keys.APP_FONT]) ?: defaults.appFont,
            installedSources = this[Keys.INSTALLED_SOURCES]?.let { encoded ->
                runCatching { settingsJson.decodeFromString<com.tanos.inami.model.InstalledSources>(encoded) }.getOrNull()
            } ?: defaults.installedSources,
            customFont = this[Keys.CUSTOM_FONT]?.let { encoded ->
                runCatching { settingsJson.decodeFromString<com.tanos.inami.model.CustomFont>(encoded) }.getOrNull()
            },
            progressBarStyle = enumOrDefault(this[Keys.PROGRESS_BAR_STYLE], defaults.progressBarStyle),
            progressBarStateStyles = ProgressBarStateStyles(
                draggingEnabled = this[Keys.PROGRESS_BAR_DRAGGING_ENABLED]
                    ?: defaults.progressBarStateStyles.draggingEnabled,
                draggingStyle = enumOrDefault(
                    this[Keys.PROGRESS_BAR_DRAGGING_STYLE],
                    defaults.progressBarStateStyles.draggingStyle,
                ),
                pausedEnabled = this[Keys.PROGRESS_BAR_PAUSED_ENABLED]
                    ?: defaults.progressBarStateStyles.pausedEnabled,
                pausedStyle = enumOrDefault(
                    this[Keys.PROGRESS_BAR_PAUSED_STYLE],
                    defaults.progressBarStateStyles.pausedStyle,
                ),
            ),
            defaultPlayerLayout = enumOrDefault(this[Keys.DEFAULT_PLAYER_LAYOUT], defaults.defaultPlayerLayout),
            fluidProgressEnabled = this[Keys.FLUID_PROGRESS] ?: defaults.fluidProgressEnabled,
            animationSpeed = enumOrDefault(this[Keys.ANIMATION_SPEED], defaults.animationSpeed),
            vendorAnimationSpeed = enumOrDefault(
                this[Keys.VENDOR_ANIMATION_SPEED],
                defaults.vendorAnimationSpeed,
            ),
            reduceMotion = enumOrDefault(this[Keys.REDUCE_MOTION], defaults.reduceMotion),
            cornerRadiusDp = this[Keys.CORNER_RADIUS],
            cornerOverrides = CornerSettings.decodeOwn(this[Keys.CORNER_OVERRIDES]),
            tabIndicatorStyle = enumOrDefault(
                this[Keys.TAB_INDICATOR_STYLE],
                defaults.tabIndicatorStyle,
            ),
            navRailSide = enumOrDefault(this[Keys.NAV_RAIL_SIDE], defaults.navRailSide),
            sideNavStyle = enumOrDefault(this[Keys.SIDE_NAV_STYLE], defaults.sideNavStyle),
            bottomBarStyle = enumOrDefault(this[Keys.BOTTOM_BAR_STYLE], defaults.bottomBarStyle),
            bottomBarLabels = this[Keys.BOTTOM_BAR_LABELS] ?: defaults.bottomBarLabels,
            bottomBarAlbumBackdrop = this[Keys.BOTTOM_BAR_ALBUM_BACKDROP] ?: defaults.bottomBarAlbumBackdrop,
            miniPlayerSkipButton = this[Keys.MINI_PLAYER_SKIP_BUTTON] ?: defaults.miniPlayerSkipButton,
            miniPlayerPlayButtonFilled = this[Keys.MINI_PLAYER_PLAY_BUTTON_FILLED] ?: defaults.miniPlayerPlayButtonFilled,
            activityIndicatorStyle = enumOrDefault(
                this[Keys.ACTIVITY_INDICATOR_STYLE],
                defaults.activityIndicatorStyle,
            ),
            expressiveVibrationsEnabled = this[Keys.EXPRESSIVE_VIBRATIONS]
                ?: defaults.expressiveVibrationsEnabled,
            enabledTabs = this[Keys.ENABLED_TABS]
                ?.split(",")
                ?.mapNotNull { name -> runCatching { LibraryTab.valueOf(name) }.getOrNull() }
                ?.takeIf { it.isNotEmpty() }
                ?: defaults.enabledTabs,
            normalizationMode = enumOrDefault(this[Keys.NORMALIZATION], defaults.normalizationMode),
            preAmpDb = this[Keys.PRE_AMP_DB] ?: defaults.preAmpDb,
            fadeOnPause = this[Keys.FADE_ON_PAUSE] ?: defaults.fadeOnPause,
            playOnHeadphones = this[Keys.PLAY_ON_HEADPHONES] ?: defaults.playOnHeadphones,
            playAlongsideApps = this[Keys.PLAY_ALONGSIDE_APPS] ?: defaults.playAlongsideApps,
            soundShape = this[Keys.SOUND_SHAPE]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<SoundShape>(encoded).sanitized() }.getOrNull() }
                ?: defaults.soundShape,
            songGapSeconds = (this[Keys.SONG_GAP_SECONDS] ?: defaults.songGapSeconds).coerceIn(SongGapRange),
            skipSilence = this[Keys.SKIP_SILENCE] ?: defaults.skipSilence,
            playbackRate = PlaybackRate.of(
                this[Keys.PLAYBACK_SPEED],
                this[Keys.PLAYBACK_PITCH_SEMITONES],
                this[Keys.SPEED_PITCH_LINKED],
            ),
            automaticSleepTimerEnabled = this[Keys.AUTO_SLEEP_TIMER_ENABLED]
                ?: defaults.automaticSleepTimerEnabled,
            automaticSleepTimerSchedule = enumOrDefault(
                this[Keys.AUTO_SLEEP_TIMER_SCHEDULE],
                defaults.automaticSleepTimerSchedule,
            ),
            automaticSleepTimerBedtimeMinutes = (this[Keys.AUTO_SLEEP_TIMER_BEDTIME_MINUTES]
                ?: defaults.automaticSleepTimerBedtimeMinutes).coerceIn(0, 23 * 60 + 59),
            automaticSleepTimerInactivityChecks = Keys.sleepSigns(this) ?: defaults.automaticSleepTimerInactivityChecks,
            gaplessPlaybackEnabled = this[Keys.GAPLESS_PLAYBACK_ENABLED] ?: defaults.gaplessPlaybackEnabled,
            smartShuffleEnabled = this[Keys.SMART_SHUFFLE_ENABLED] ?: defaults.smartShuffleEnabled,
            crossfadeEnabled = this[Keys.CROSSFADE_ENABLED] ?: defaults.crossfadeEnabled,
            crossfadeDurationMs = this[Keys.CROSSFADE_DURATION] ?: defaults.crossfadeDurationMs,
            volumeNormalizationEnabled = this[Keys.VOLUME_NORM_ENABLED] ?: defaults.volumeNormalizationEnabled,
            equalizer = this[Keys.EQUALIZER_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<EqualizerAppSettings>(encoded) }.getOrNull() }
                ?: defaults.equalizer,
            externalAudio = this[Keys.EXTERNAL_AUDIO_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<ExternalAudioSettings>(encoded) }.getOrNull() }
                ?: defaults.externalAudio,
            headGestures = this[Keys.HEAD_GESTURE_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<HeadGestureSettings>(encoded) }.getOrNull() }
                ?: defaults.headGestures,
            networking = this[Keys.NETWORKING_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<NetworkingSettings>(encoded) }.getOrNull() }
                ?: defaults.networking,
            streamingFallbacks = this[Keys.STREAMING_FALLBACK_SETTINGS]
                ?.let { encoded ->
                    runCatching { settingsJson.decodeFromString<StreamingFallbackSettings>(encoded) }.getOrNull()
                }
                ?: defaults.streamingFallbacks,
            listeningHabits = this[Keys.LISTENING_HABITS_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<ListeningHabitsSettings>(encoded) }.getOrNull() }
                ?: defaults.listeningHabits,
            recycleBinRetentionDays = this[Keys.RECYCLE_RETENTION_DAYS] ?: defaults.recycleBinRetentionDays,
            cacheLimits = CacheLimits(
                coversMb = this[Keys.COVER_CACHE_LIMIT_MB] ?: defaults.cacheLimits.coversMb,
                streamsMb = this[Keys.STREAM_CACHE_LIMIT_MB] ?: defaults.cacheLimits.streamsMb,
            ),
            playlistShowCovers = this[Keys.PLAYLIST_SHOW_COVERS] ?: defaults.playlistShowCovers,
            libraryDisplay = this[Keys.LIBRARY_DISPLAY_SETTINGS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<LibraryDisplaySettings>(encoded) }.getOrNull() }
                ?: defaults.libraryDisplay,
            crossSyncEnabled = this[Keys.CROSS_SYNC_ENABLED] ?: defaults.crossSyncEnabled,
            crossSyncTrigger = enumOrDefault(this[Keys.CROSS_SYNC_TRIGGER], defaults.crossSyncTrigger),
            improveStreamedAlbumCovers = this[Keys.IMPROVE_STREAMED_COVERS] ?: defaults.improveStreamedAlbumCovers,
            autoEnrichEnabled = this[Keys.AUTO_ENRICH] ?: defaults.autoEnrichEnabled,
            autoEnrichOnlineOnly = this[Keys.AUTO_ENRICH_ONLINE_ONLY] ?: defaults.autoEnrichOnlineOnly,
            autoRescanOnPermissionGrant = this[Keys.AUTO_RESCAN_ON_PERMISSION_GRANT]
                ?: defaults.autoRescanOnPermissionGrant,
            minimalQuickFilterEnabled = this[Keys.MINIMAL_QUICK_FILTER]
                ?: defaults.minimalQuickFilterEnabled,
            metadataEnricherOptions = this[Keys.METADATA_ENRICHER_OPTIONS]
                ?.mapNotNullTo(mutableSetOf()) { name ->
                    runCatching { MetadataEnricherOption.valueOf(name) }.getOrNull()
                }
                ?: defaults.metadataEnricherOptions,
            customMetadataProviders = this[Keys.CUSTOM_METADATA_PROVIDERS]
                ?.let { encoded ->
                    runCatching {
                        settingsJson.decodeFromString<List<CustomMetadataProvider>>(encoded)
                    }.getOrNull()
                }
                ?: defaults.customMetadataProviders,
            floatingLyricsEnabled = this[Keys.FLOATING_LYRICS] ?: defaults.floatingLyricsEnabled,
            floatingLyrics = FloatingLyricsStore.read(this),
            lyricsSource = enumOrDefault(this[Keys.LYRICS_SOURCE], defaults.lyricsSource),
            translationProvidersEnabled = this[Keys.TRANSLATION_PROVIDERS_ENABLED]
                ?.mapNotNullTo(mutableSetOf()) { runCatching { TranslationProvider.valueOf(it) }.getOrNull() }
                ?: defaults.translationProvidersEnabled,
            translationProviderOrder = this[Keys.TRANSLATION_PROVIDER_ORDER]
                ?.let { encoded ->
                    runCatching { settingsJson.decodeFromString<List<String>>(encoded) }.getOrNull()
                        ?.mapNotNull { name -> runCatching { TranslationProvider.valueOf(name) }.getOrNull() }
                        ?.let(::repairedTranslationOrder)
                }
                ?: defaults.translationProviderOrder,
            translationTargetLanguage = this[Keys.TRANSLATION_TARGET_LANGUAGE]
                ?: defaults.translationTargetLanguage,
            autoTranslateLyrics = this[Keys.AUTO_TRANSLATE_LYRICS] ?: defaults.autoTranslateLyrics,
            autoTranslateComments = this[Keys.AUTO_TRANSLATE_COMMENTS] ?: defaults.autoTranslateComments,
            autoSaveTranslations = this[Keys.AUTO_SAVE_TRANSLATIONS] ?: defaults.autoSaveTranslations,
            automaticUpdateCheck = this[Keys.AUTOMATIC_UPDATE_CHECK] ?: defaults.automaticUpdateCheck,
            hideDuplicatesEnabled = this[Keys.HIDE_DUPLICATES] ?: defaults.hideDuplicatesEnabled,
            duplicateRules = decodeDuplicateRules(),
            enricherBehavior = this[Keys.ENRICHER_BEHAVIOR].toEnricherBehavior(),
            sponsorBlock = this[Keys.SPONSOR_BLOCK]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<com.tanos.inami.model.SponsorBlockSettings>(encoded) }.getOrNull() }
                ?: com.tanos.inami.model.SponsorBlockSettings(),
            ambience = this[Keys.AMBIENCE]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<com.tanos.inami.model.AmbienceSettings>(encoded) }.getOrNull() }
                ?: com.tanos.inami.model.AmbienceSettings(),
            telemetryEnabled = this[Keys.TELEMETRY_ENABLED] ?: defaults.telemetryEnabled,
            playerSwipeMode = enumOrDefault(this[Keys.PLAYER_SWIPE_MODE], defaults.playerSwipeMode),
            showTranslateIconOnLyrics = this[Keys.SHOW_TRANSLATE_ICON_ON_LYRICS]
                ?: defaults.showTranslateIconOnLyrics,
            translatedLyricsPlace = enumOrDefault(this[Keys.TRANSLATED_LYRICS_PLACE], defaults.translatedLyricsPlace),
            lyricsRomanization = enumOrDefault(this[Keys.LYRICS_ROMANIZATION], defaults.lyricsRomanization),
            lyricsLook = enumOrDefault(this[Keys.LYRICS_LOOK], defaults.lyricsLook),
            lyricsStyle = this[Keys.LYRICS_STYLE]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<LyricsStyle>(encoded) }.getOrNull() }
                ?.normalized()
                ?: defaults.lyricsStyle,
            lyricsLooseFileMatching = this[Keys.LYRICS_LOOSE_FILE_MATCHING] ?: defaults.lyricsLooseFileMatching,
            lyricsTimingOffsetMs = this[Keys.LYRICS_TIMING_OFFSET_MS]
                ?.let(::normalizeLyricsTimingOffsetMs)
                ?: defaults.lyricsTimingOffsetMs,
            playerLyricsFontScalePercent = (this[Keys.PLAYER_LYRICS_FONT_SCALE]
                ?: defaults.playerLyricsFontScalePercent).coerceIn(
                PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT,
                PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT,
            ),
            playerOneLineLyricsFontScalePercent = (this[Keys.PLAYER_ONE_LINE_LYRICS_FONT_SCALE]
                ?: defaults.playerOneLineLyricsFontScalePercent).coerceIn(
                PLAYER_LYRICS_FONT_SCALE_MIN_PERCENT,
                PLAYER_LYRICS_FONT_SCALE_MAX_PERCENT,
            ),
            playerCommentButtonEnabled = this[Keys.PLAYER_COMMENT_BUTTON] ?: defaults.playerCommentButtonEnabled,
            playerTopShowBack = this[Keys.PLAYER_TOP_BACK] ?: defaults.playerTopShowBack,
            playerTopShowSongProperties = this[Keys.PLAYER_TOP_SONG_PROPERTIES]
                ?: defaults.playerTopShowSongProperties,
            playerTopShowSleepTimer = this[Keys.PLAYER_TOP_SLEEP] ?: defaults.playerTopShowSleepTimer,
            playerTopShowLyrics = this[Keys.PLAYER_TOP_LYRICS] ?: defaults.playerTopShowLyrics,
            playerTopShowQueue = this[Keys.PLAYER_TOP_QUEUE] ?: defaults.playerTopShowQueue,
            playerShowShuffle = this[Keys.PLAYER_SHOW_SHUFFLE] ?: defaults.playerShowShuffle,
            playerShowRepeat = this[Keys.PLAYER_SHOW_REPEAT] ?: defaults.playerShowRepeat,
            playerShowLike = this[Keys.PLAYER_SHOW_LIKE] ?: defaults.playerShowLike,
            playerShowShare = this[Keys.PLAYER_SHOW_SHARE] ?: defaults.playerShowShare,
            playerShowDownload = this[Keys.PLAYER_SHOW_DOWNLOAD] ?: defaults.playerShowDownload,
            playerShowLyrics = this[Keys.PLAYER_SHOW_LYRICS] ?: defaults.playerShowLyrics,
            playerBottomPrefAutoArtworkFallback = this[Keys.PLAYER_BOTTOM_PREF_AUTO_ARTWORK_FALLBACK]
                ?: defaults.playerBottomPrefAutoArtworkFallback,
            playerTopBarStyle = enumOrDefault(this[Keys.PLAYER_TOP_BAR_STYLE], defaults.playerTopBarStyle),
            playerLikePosition = enumOrDefault(this[Keys.PLAYER_LIKE_POSITION], defaults.playerLikePosition),
            playerSleepTimerPosition = enumOrDefault(
                this[Keys.PLAYER_SLEEP_POSITION],
                defaults.playerSleepTimerPosition,
            ),
            playerLyricsPosition = enumOrDefault(this[Keys.PLAYER_LYRICS_POSITION], defaults.playerLyricsPosition),
            playerQueuePosition = enumOrDefault(this[Keys.PLAYER_QUEUE_POSITION], defaults.playerQueuePosition),
            playerShufflePosition = enumOrDefault(this[Keys.PLAYER_SHUFFLE_POSITION], defaults.playerShufflePosition),
            playerRepeatPosition = enumOrDefault(this[Keys.PLAYER_REPEAT_POSITION], defaults.playerRepeatPosition),
            playerCommentsPosition = enumOrDefault(this[Keys.PLAYER_COMMENTS_POSITION], defaults.playerCommentsPosition),
            playerArtworkTapShowsLyrics = this[Keys.PLAYER_ARTWORK_TAP_LYRICS]
                ?: defaults.playerArtworkTapShowsLyrics,
            playerAlwaysShowLyrics = this[Keys.PLAYER_ALWAYS_SHOW_LYRICS]
                ?: defaults.playerAlwaysShowLyrics,
            playerCenterTrackInfo = this[Keys.PLAYER_CENTER_TRACK_INFO] ?: defaults.playerCenterTrackInfo,
            playerPlayButtonCornerRadiusDp = this[Keys.PLAYER_PLAY_CORNER_RADIUS]
                ?: defaults.playerPlayButtonCornerRadiusDp,
            playerPlayButtonWide = this[Keys.PLAYER_PLAY_WIDE] ?: defaults.playerPlayButtonWide,
            playerPlayButtonAnimateRadius = this[Keys.PLAYER_PLAY_ANIM_RADIUS] ?: defaults.playerPlayButtonAnimateRadius,
            playerPlayButtonPlayingRadiusDp = this[Keys.PLAYER_PLAY_PLAYING_RADIUS]
                ?: defaults.playerPlayButtonPlayingRadiusDp,
            playerShowOneLineLyric = this[Keys.PLAYER_ONE_LINE_LYRIC] ?: defaults.playerShowOneLineLyric,
            playerFloatingCard = this[Keys.PLAYER_FLOATING_CARD] ?: defaults.playerFloatingCard,
            playerShowSectionSeparator = this[Keys.PLAYER_SHOW_SEPARATOR]
                ?: defaults.playerShowSectionSeparator,
            playerShowDragHandle = this[Keys.PLAYER_SHOW_DRAG_HANDLE] ?: defaults.playerShowDragHandle,
            playerActionOrder = this[Keys.PLAYER_ACTION_ORDER]
                ?.split(",")
                ?.mapNotNull { name -> runCatching { PlayerCustomAction.valueOf(name) }.getOrNull() }
                ?.let { saved -> saved + PlayerCustomAction.entries.filterNot(saved::contains) }
                ?: defaults.playerActionOrder,
            playerStyle = this[Keys.PLAYER_STYLE]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<PlayerStyle>(encoded) }.getOrNull() }
                ?: defaults.playerStyle,
            classicPlayerStyle = this[Keys.CLASSIC_PLAYER_STYLE]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<ClassicPlayerStyle>(encoded) }.getOrNull() }
                ?: defaults.classicPlayerStyle,
            savedPlayerLooks = this[Keys.SAVED_PLAYER_LOOKS]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<List<SavedPlayerLook>>(encoded) }.getOrNull() }
                ?: defaults.savedPlayerLooks,
            notificationPlayerActions = this[Keys.NOTIFICATION_PLAYER_ACTIONS]
                ?.split(",")
                ?.mapNotNull { name ->
                    if (name == "AUTO") {
                        NotificationPlayerAction.AUTOPLAY
                    } else {
                        runCatching { NotificationPlayerAction.valueOf(name) }.getOrNull()
                    }
                }
                ?.let(::normalizeNotificationPlayerActions)
                ?: defaults.notificationPlayerActions,
            notificationSmallIcon = enumOrDefault(
                this[Keys.NOTIFICATION_SMALL_ICON],
                defaults.notificationSmallIcon,
            ),
            discodShrinkCoverOnPause = this[Keys.DISCOD_SHRINK_COVER_ON_PAUSE]
                ?: defaults.discodShrinkCoverOnPause,
            downloadTreeUri = this[Keys.DOWNLOAD_TREE],
            defaultDownloadFormat = enumOrDefault(this[Keys.DOWNLOAD_FORMAT], defaults.defaultDownloadFormat),
            maxConcurrentDownloads = normalizeMaxConcurrentDownloads(
                this[Keys.MAX_CONCURRENT_DOWNLOADS] ?: defaults.maxConcurrentDownloads,
            ),
            downloadOnWifiOnly = this[Keys.DOWNLOAD_WIFI_ONLY] ?: defaults.downloadOnWifiOnly,
            streamLikeDownloadSource = enumOrDefault(
                this[Keys.STREAM_LIKE_DOWNLOAD_SOURCE],
                defaults.streamLikeDownloadSource,
            ),
            songRecognitionConsent = this[Keys.SONG_RECOGNITION_CONSENT] ?: defaults.songRecognitionConsent,
            legalDisclaimerAccepted = this[Keys.LEGAL_ACCEPTED] ?: defaults.legalDisclaimerAccepted,
            setupCompleted = this[Keys.SETUP_COMPLETED] ?: defaults.setupCompleted,
            goals = this[Keys.GOALS]
                ?.mapNotNullTo(LinkedHashSet()) { name -> UserGoal.entries.firstOrNull { it.name == name } }
                ?: defaults.goals,
            soulseekSearchEnabled = this[Keys.SOULSEEK_SEARCH] ?: defaults.soulseekSearchEnabled,
            soulseekStreamingEnabled = this[Keys.SOULSEEK_STREAMING] ?: defaults.soulseekStreamingEnabled,
            soundCloudSearchEnabled = this[Keys.SOUNDCLOUD_SEARCH] ?: defaults.soundCloudSearchEnabled,
            resolveImportDownloadsEnabled = this[Keys.RESOLVE_IMPORT_DOWNLOADS]
                ?: defaults.resolveImportDownloadsEnabled,
            likeActions = Keys.likeActions(this) ?: defaults.likeActions,
            activityIndicatorMutedUntilMs = this[Keys.ACTIVITY_MUTED_UNTIL] ?: defaults.activityIndicatorMutedUntilMs,
            streamingEnabled = this[Keys.STREAMING_ENABLED] ?: defaults.streamingEnabled,
            queueEnd = this[Keys.QUEUE_END]?.let { name -> QueueEnd.entries.firstOrNull { it.name == name } }
                ?: if (this[Keys.AUTOPLAY_SIMILAR_SONGS] == false) QueueEnd.STOP else defaults.queueEnd,
            freshMixSuggestions = (this[Keys.FRESH_MIX_SUGGESTIONS] ?: defaults.freshMixSuggestions) &&
                (this[Keys.QUEUE_END] != null || this[Keys.AUTOPLAY_SIMILAR_SONGS] != false),
            lastFmRecommendationImprovementEnabled = this[Keys.LASTFM_RECOMMENDATION_IMPROVEMENT]
                ?: defaults.lastFmRecommendationImprovementEnabled,
            youTubeDns = enumOrDefault(this[Keys.YOUTUBE_DNS], defaults.youTubeDns),
            ytDlpAutoUpdate = enumOrDefault(this[Keys.YT_DLP_AUTO_UPDATE], defaults.ytDlpAutoUpdate),
            hideExplicitSongs = this[Keys.HIDE_EXPLICIT_SONGS] ?: defaults.hideExplicitSongs,
            aiMusic = this[Keys.AI_MUSIC]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<com.tanos.inami.model.AiMusicSettings>(encoded) }.getOrNull() }
                ?: defaults.aiMusic,
            strictYouTubeSearchEnabled = this[Keys.STRICT_YOUTUBE_SEARCH]
                ?: defaults.strictYouTubeSearchEnabled,
            ensureYouTubeMusicResults = this[Keys.ENSURE_YOUTUBE_MUSIC_RESULTS]
                ?: defaults.ensureYouTubeMusicResults,
            youtubeMusicAutoDownloadPlaylists = this[Keys.YOUTUBE_MUSIC_AUTO_DOWNLOAD_PLAYLISTS]
                ?: defaults.youtubeMusicAutoDownloadPlaylists,
            youtubeMusicAutoDownloadLiked = this[Keys.YOUTUBE_MUSIC_AUTO_DOWNLOAD_LIKED]
                ?: defaults.youtubeMusicAutoDownloadLiked,
            newPipeResolveAmount = (this[Keys.NEWPIPE_RESOLVE_AMOUNT]
                ?: defaults.newPipeResolveAmount).coerceIn(1, 24),
            ytDlpCustomArguments = this[Keys.YT_DLP_CUSTOM_ARGUMENTS]
                ?: defaults.ytDlpCustomArguments,
            showExtraSearchInformation = this[Keys.SHOW_EXTRA_SEARCH_INFORMATION]
                ?: defaults.showExtraSearchInformation,
            deezerArtistSearchEnabled = this[Keys.DEEZER_ARTIST_SEARCH_ENABLED]
                ?: defaults.deezerArtistSearchEnabled,
            findMissingAlbumSongs = this[Keys.FIND_MISSING_ALBUM_SONGS] ?: defaults.findMissingAlbumSongs,
            processLyrics = this[Keys.PROCESS_LYRICS] ?: defaults.processLyrics,
            wordSyncedLyrics = this[Keys.WORD_SYNCED_LYRICS] ?: defaults.wordSyncedLyrics,
            predictiveWordLyrics = this[Keys.PREDICTIVE_WORD_LYRICS] ?: defaults.predictiveWordLyrics,
            searchByLyricsEnabled = this[Keys.SEARCH_BY_LYRICS_ENABLED] ?: defaults.searchByLyricsEnabled,
            lyricsPreIndexEnabled = this[Keys.LYRICS_PRE_INDEX_ENABLED] ?: defaults.lyricsPreIndexEnabled,
            lyricsIndexSnapshot = this[Keys.LYRICS_INDEX_SNAPSHOT]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<LyricsIndexSnapshot>(encoded) }.getOrNull() }
                ?: defaults.lyricsIndexSnapshot,
            soulseekUsername = this[Keys.SOULSEEK_USERNAME] ?: defaults.soulseekUsername,
            soulseekHiddenUploaders = this[Keys.SOULSEEK_HIDDEN_UPLOADERS].toSoulseekHiddenUploaders(),
            scrobblingEnabled = this[Keys.SCROBBLING] ?: defaults.scrobblingEnabled,
            lastFm = this[Keys.LASTFM_PREFERENCES]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<com.tanos.inami.model.LastFmPreferences>(encoded) }.getOrNull() }
                ?: defaults.lastFm,
            homeLayout = this[Keys.HOME_LAYOUT]
                ?.let { encoded -> runCatching { settingsJson.decodeFromString<com.tanos.inami.model.HomeLayout>(encoded) }.getOrNull() }
                ?: defaults.homeLayout,
            replaceSettingsWithProfile = this[Keys.REPLACE_SETTINGS_WITH_PROFILE]
                ?: defaults.replaceSettingsWithProfile,
        )
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(name: String?, default: E): E =
        name?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: default
}

private val settingsJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
}

private fun String?.toEnricherBehavior(): com.tanos.inami.model.EnricherBehavior =
    this?.let { encoded ->
        runCatching { settingsJson.decodeFromString<com.tanos.inami.model.EnricherBehavior>(encoded) }.getOrNull()
    } ?: com.tanos.inami.model.EnricherBehavior()

private fun String?.toSoulseekHiddenUploaders(): com.tanos.inami.model.SoulseekHiddenUploaders =
    this?.let { encoded ->
        runCatching { settingsJson.decodeFromString<com.tanos.inami.model.SoulseekHiddenUploaders>(encoded) }.getOrNull()
    } ?: com.tanos.inami.model.SoulseekHiddenUploaders()
