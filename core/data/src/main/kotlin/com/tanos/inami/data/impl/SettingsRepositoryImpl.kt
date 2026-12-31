package com.tanos.inami.data.impl

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.internal.CustomProviderSecretStore
import com.tanos.inami.data.internal.LauncherAliasSwitcher
import com.tanos.inami.data.internal.SettingsDataStore
import com.tanos.inami.data.internal.withoutStoredHeaders
import com.tanos.inami.model.ActivityIndicatorStyle
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.model.CacheLimits
import com.tanos.inami.model.ColorSource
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
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.GoalDefaults
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.model.LauncherIcon
import com.tanos.inami.model.LauncherName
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
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.PlayerTopBarStyle
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.QueueEnd
import com.tanos.inami.model.ReduceMotion
import com.tanos.inami.model.SaverTopic
import com.tanos.inami.model.SongTransition
import com.tanos.inami.model.SoundShape
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.UiPreset
import com.tanos.inami.model.UserGoal
import com.tanos.inami.network.http.ConnectivityMonitor
import com.tanos.inami.network.http.NetworkAccessPolicy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
internal class SettingsRepositoryImpl @Inject constructor(
    private val store: SettingsDataStore,
    private val customProviderSecretStore: CustomProviderSecretStore,
    private val networkAccessPolicy: NetworkAccessPolicy,
    private val connectivityMonitor: ConnectivityMonitor,
    private val launcherAliasSwitcher: LauncherAliasSwitcher,
    @ApplicationScope applicationScope: CoroutineScope,
) : SettingsRepository {

    private val customProviderEdits = Mutex()

    private val settings = store.settings
        .map { current ->
            networkAccessPolicy.setOffline(current.networking.offlineMode)
            secureCustomProviderHeaders(current)
        }
        .combine(combine(connectivityMonitor.isConnected, connectivityMonitor.isUnmetered, ::Pair)) { current, (connected, unmetered) ->
            val networking = current.networking.copy(connected = connected, metered = !unmetered)
            networkAccessPolicy.coversWait = networking.holdsBack(SaverTopic.COVERS)
            if (networking == current.networking) current else current.copy(networking = networking)
        }
        .distinctUntilChanged()
        .shareIn(
            scope = applicationScope,
            started = SharingStarted.Lazily,
            replay = 1,
        )

    override fun observeSettings(): Flow<AppSettings> = settings

    override fun observeRawPreferences(): Flow<Map<String, Any?>> = store.userPreferences

    private suspend fun secureCustomProviderHeaders(settings: AppSettings): AppSettings {
        val providers = settings.customMetadataProviders
        if (providers.isEmpty()) return settings
        if (providers.none { it.headers.isNotEmpty() }) {
            return settings.copy(
                customMetadataProviders = customProviderSecretStore.hydrate(providers),
            )
        }
        val secured = customProviderSecretStore.replace(providers)
        val persisted = providers.withoutStoredHeaders().let { stripped ->
            if (secured) stripped else stripped.map { it.copy(enabled = false) }
        }
        store.edit { it.setCustomMetadataProviders(persisted) }
        return settings.copy(
            customMetadataProviders = if (secured) providers else persisted,
        )
    }

    override suspend fun setNavMode(mode: NavMode) = store.edit { it.setNavMode(mode) }
    override suspend fun setThemeMode(mode: ThemeMode) = store.edit { it.setThemeMode(mode) }
    override suspend fun setThemePreset(id: ThemePresetId) = store.edit { it.setThemePreset(id) }
    override suspend fun setUseDynamicColor(enabled: Boolean) = store.edit { it.setUseDynamicColor(enabled) }
    override suspend fun setAmoledDark(enabled: Boolean) = store.edit { it.setAmoledDark(enabled) }
    override suspend fun setCustomSeedColor(color: Long?) = store.edit { it.setCustomSeedColor(color) }
    override suspend fun setSyncThemeToAlbum(enabled: Boolean) = store.edit { it.setSyncThemeToAlbum(enabled) }
    override suspend fun setAccent(preset: ThemePresetId?, seed: Long?) = store.edit { it.setAccent(preset, seed) }
    override suspend fun setColorSource(source: ColorSource) = store.edit { it.setColorSource(source) }
    override suspend fun setRestingColorSource(source: ColorSource) = store.edit { it.setRestingColorSource(source) }
    override suspend fun setCoverTint(tint: CoverTint) = store.edit { it.setCoverTint(tint) }
    override suspend fun setSongTransition(transition: SongTransition) = store.edit { it.setSongTransition(transition) }
    override suspend fun setLauncherIdentity(iconId: String, nameId: String) {
        val icon = LauncherIcon.fromId(iconId)
        val name = LauncherName.fromId(nameId)
        store.edit { it.setLauncherIdentity(icon.id, name.id) }
        launcherAliasSwitcher.apply(icon, name)
    }

    override suspend fun repairLauncherEntry() {
        val current = settings.first()
        val icon = LauncherIcon.fromId(current.launcherIconId)
        val name = LauncherName.fromId(current.launcherNameId)
        if (icon.id == current.launcherIconId && name.id == current.launcherNameId) return
        // The entry first: a run that is cut short between the two is repeated at the next start.
        launcherAliasSwitcher.apply(icon, name)
        store.edit { it.setLauncherIdentity(icon.id, name.id) }
    }
    override suspend fun setUiPreset(preset: UiPreset) = store.edit { it.setUiPreset(preset) }
    override suspend fun setAppFont(font: AppFont) = store.edit { it.setAppFont(font) }
    override suspend fun applyInstalledSources(
        installed: com.tanos.inami.model.InstalledSources,
        added: com.tanos.inami.model.InstalledSources,
    ) = store.edit {
        it.setInstalledSources(installed)
        it.enableSources(added)
    }
    override suspend fun enableSources(sources: com.tanos.inami.model.InstalledSources) =
        store.edit { it.enableSources(sources) }
    override suspend fun applyCustomFont(font: com.tanos.inami.model.CustomFont?) = store.edit {
        it.setCustomFont(font)
        it.setAppFont(if (font != null) AppFont.CUSTOM else AppFont.AUTO)
    }
    override suspend fun setProgressBarStyle(style: ProgressBarStyle) =
        store.edit { it.setProgressBarStyle(style) }
    override suspend fun setProgressBarStateStyles(styles: ProgressBarStateStyles) =
        store.edit { it.setProgressBarStateStyles(styles) }
    override suspend fun setDefaultPlayerLayout(layout: DefaultPlayerLayout) =
        store.edit { it.setDefaultPlayerLayout(layout) }
    override suspend fun updateSavedPlayerLooks(
        transform: (List<com.tanos.inami.model.SavedPlayerLook>) -> List<com.tanos.inami.model.SavedPlayerLook>,
    ) = store.updateSavedPlayerLooks(transform)

    override suspend fun updatePlayerLook(transform: (AppSettings) -> AppSettings) =
        store.updatePlayerLook(transform)
    override suspend fun setFluidProgressEnabled(enabled: Boolean) =
        store.edit { it.setFluidProgressEnabled(enabled) }
    override suspend fun setAnimationSpeed(speed: AnimationSpeed) = store.edit { it.setAnimationSpeed(speed) }
    override suspend fun setVendorAnimationSpeed(speed: AnimationSpeed) = store.edit { it.setVendorAnimationSpeed(speed) }
    override suspend fun setReduceMotion(mode: ReduceMotion) = store.edit { it.setReduceMotion(mode) }
    override suspend fun setCornerRadiusDp(dp: Int?) = store.edit { it.setCornerRadiusDp(dp) }
    override suspend fun updateCorners(transform: (CornerSettings) -> CornerSettings) =
        store.updateCorners(transform)
    override suspend fun setTabIndicatorStyle(style: TabIndicatorStyle) =
        store.edit { it.setTabIndicatorStyle(style) }
    override suspend fun setNavRailSide(side: com.tanos.inami.model.NavRailSide) =
        store.edit { it.setNavRailSide(side) }
    override suspend fun setSideNavStyle(style: com.tanos.inami.model.SideNavStyle) =
        store.edit { it.setSideNavStyle(style) }
    override suspend fun setBottomBarStyle(style: com.tanos.inami.model.BottomBarStyle) =
        store.edit { it.setBottomBarStyle(style) }
    override suspend fun setBottomBarLabels(enabled: Boolean) =
        store.edit { it.setBottomBarLabels(enabled) }
    override suspend fun setBottomBarAlbumBackdrop(enabled: Boolean) =
        store.edit { it.setBottomBarAlbumBackdrop(enabled) }
    override suspend fun setMiniPlayerSkipButton(enabled: Boolean) =
        store.edit { it.setMiniPlayerSkipButton(enabled) }
    override suspend fun setMiniPlayerPlayButtonFilled(enabled: Boolean) =
        store.edit { it.setMiniPlayerPlayButtonFilled(enabled) }

    override suspend fun setActivityIndicatorStyle(style: ActivityIndicatorStyle) =
        store.edit { it.setActivityIndicatorStyle(style) }
    override suspend fun setExpressiveVibrationsEnabled(enabled: Boolean) =
        store.edit { it.setExpressiveVibrationsEnabled(enabled) }
    override suspend fun setEnabledTabs(tabs: List<LibraryTab>) = store.edit { it.setEnabledTabs(tabs) }

    override suspend fun setNormalizationMode(mode: NormalizationMode) = store.edit { it.setNormalizationMode(mode) }
    override suspend fun setPreAmpDb(db: Float) = store.edit { it.setPreAmpDb(db) }
    override suspend fun setFadeOnPause(enabled: Boolean) = store.edit { it.setFadeOnPause(enabled) }
    override suspend fun setPlayOnHeadphones(enabled: Boolean) = store.edit { it.setPlayOnHeadphones(enabled) }
    override suspend fun setPlayAlongsideApps(enabled: Boolean) = store.edit { it.setPlayAlongsideApps(enabled) }
    override suspend fun setSongGapSeconds(seconds: Int) = store.edit { it.setSongGapSeconds(seconds) }
    override suspend fun setSoundShape(shape: SoundShape) = store.edit { it.setSoundShape(shape) }
    override suspend fun setHideExplicitSongs(enabled: Boolean) = store.edit { it.setHideExplicitSongs(enabled) }
    override suspend fun setSkipSilence(enabled: Boolean) = store.edit { it.setSkipSilence(enabled) }
    override suspend fun setPlaybackRate(rate: com.tanos.inami.model.PlaybackRate) = store.edit { it.setPlaybackRate(rate) }
    override suspend fun setAutomaticSleepTimerEnabled(enabled: Boolean) =
        store.edit { it.setAutomaticSleepTimerEnabled(enabled) }
    override suspend fun setAutomaticSleepTimer(schedule: AutomaticSleepTimerSchedule?) = store.edit {
        if (schedule != null) it.setAutomaticSleepTimerSchedule(schedule)
        it.setAutomaticSleepTimerEnabled(schedule != null)
    }
    override suspend fun setAutomaticSleepTimerSchedule(schedule: AutomaticSleepTimerSchedule) =
        store.edit { it.setAutomaticSleepTimerSchedule(schedule) }
    override suspend fun setAutomaticSleepTimerBedtimeMinutes(minutes: Int) =
        store.edit { it.setAutomaticSleepTimerBedtimeMinutes(minutes) }
    override suspend fun setAutomaticSleepTimerInactivityChecks(
        checks: Set<AutomaticSleepTimerInactivityCheck>,
    ) = store.edit { it.setAutomaticSleepTimerInactivityChecks(checks) }
    override suspend fun setGaplessPlaybackEnabled(enabled: Boolean) =
        store.edit { it.setGaplessPlaybackEnabled(enabled) }
    override suspend fun setSmartShuffleEnabled(enabled: Boolean) =
        store.edit { it.setSmartShuffleEnabled(enabled) }
    override suspend fun setCrossfadeEnabled(enabled: Boolean) = store.edit { it.setCrossfadeEnabled(enabled) }
    override suspend fun setCrossfadeDurationMs(ms: Int) = store.edit { it.setCrossfadeDurationMs(ms) }
    override suspend fun setVolumeNormalizationEnabled(enabled: Boolean) =
        store.edit { it.setVolumeNormalizationEnabled(enabled) }

    override suspend fun setEqualizer(settings: EqualizerAppSettings) =
        store.edit { it.setEqualizer(settings) }
    override suspend fun setExternalAudio(settings: ExternalAudioSettings) =
        store.edit { it.setExternalAudio(settings) }
    override suspend fun updateExternalAudio(transform: (ExternalAudioSettings) -> ExternalAudioSettings) =
        store.edit { it.updateExternalAudio(transform) }
    override suspend fun setHeadGestures(settings: HeadGestureSettings) =
        store.edit { it.setHeadGestures(settings) }
    override suspend fun updateHeadGestures(transform: (HeadGestureSettings) -> HeadGestureSettings) =
        store.edit { it.updateHeadGestures(transform) }
    override suspend fun setNetworking(settings: NetworkingSettings) =
        store.edit { it.setNetworking(settings) }
    override suspend fun updateNetworking(transform: (NetworkingSettings) -> NetworkingSettings) =
        store.edit { it.updateNetworking(transform) }
    override suspend fun setStreamingFallbacks(settings: StreamingFallbackSettings) =
        store.edit { it.setStreamingFallbacks(settings) }
    override suspend fun updateStreamingFallbacks(
        transform: (StreamingFallbackSettings) -> StreamingFallbackSettings,
    ) = store.edit { it.updateStreamingFallbacks(transform) }
    override suspend fun setCacheLimits(limits: CacheLimits) = store.edit { it.setCacheLimits(limits) }
    override suspend fun setRecycleBinRetentionDays(days: Int) =
        store.edit { it.setRecycleBinRetentionDays(days) }
    override suspend fun updateListeningHabits(transform: (ListeningHabitsSettings) -> ListeningHabitsSettings) =
        store.edit { it.updateListeningHabits(transform) }

    override suspend fun setPlaylistShowCovers(enabled: Boolean) =
        store.edit { it.setPlaylistShowCovers(enabled) }
    override suspend fun setCrossSyncEnabled(enabled: Boolean) = store.edit { it.setCrossSyncEnabled(enabled) }
    override suspend fun setCrossSyncTrigger(trigger: CrossSyncTrigger) = store.edit { it.setCrossSyncTrigger(trigger) }

    override suspend fun setImproveStreamedAlbumCovers(enabled: Boolean) = store.edit { it.setImproveStreamedAlbumCovers(enabled) }

    override suspend fun setAutoEnrichEnabled(enabled: Boolean) = store.edit { it.setAutoEnrich(enabled) }

    override suspend fun setAutoEnrichOnlineOnly(enabled: Boolean) =
        store.edit { it.setAutoEnrichOnlineOnly(enabled) }

    override suspend fun setAutoRescanOnPermissionGrant(enabled: Boolean) =
        store.edit { it.setAutoRescanOnPermissionGrant(enabled) }
    override suspend fun setMetadataEnricherOptions(options: Set<MetadataEnricherOption>) =
        store.edit { it.setMetadataEnricherOptions(options) }
    override suspend fun setMetadataSources(options: Set<MetadataEnricherOption>, enabled: Boolean) =
        store.edit { it.setMetadataSources(options, enabled) }
    override suspend fun setMinimalQuickFilterEnabled(enabled: Boolean) =
        store.edit { it.setMinimalQuickFilterEnabled(enabled) }
    override suspend fun setCustomMetadataProviders(providers: List<CustomMetadataProvider>) {
        val secured = customProviderSecretStore.replace(providers)
        val persisted = providers.withoutStoredHeaders().let { stripped ->
            if (secured) stripped else stripped.map { it.copy(enabled = false) }
        }
        store.edit { it.setCustomMetadataProviders(persisted) }
    }
    override suspend fun updateCustomMetadataProviders(
        transform: (List<CustomMetadataProvider>) -> List<CustomMetadataProvider>,
    ) = customProviderEdits.withLock {
        // The shared settings flow can lag behind the write before this one.
        val current = secureCustomProviderHeaders(store.settings.first()).customMetadataProviders
        setCustomMetadataProviders(transform(current))
    }
    override suspend fun setFloatingLyricsEnabled(enabled: Boolean) = store.edit { it.setFloatingLyrics(enabled) }
    override suspend fun updateFloatingLyrics(transform: (FloatingLyricsSettings) -> FloatingLyricsSettings) =
        store.edit { it.updateFloatingLyrics(transform) }
    override suspend fun setLyricsSource(source: LyricsSource) = store.edit { it.setLyricsSource(source) }

    override suspend fun setTranslationProvidersEnabled(providers: Set<TranslationProvider>) =
        store.edit { it.setTranslationProvidersEnabled(providers) }

    override suspend fun setTranslationProviderOrder(order: List<TranslationProvider>) =
        store.edit { it.setTranslationProviderOrder(order) }

    override suspend fun setTranslationEngines(used: List<TranslationProvider>) = store.edit { it.setTranslationEngines(used) }

    override suspend fun setTranslationTargetLanguage(code: String) =
        store.edit { it.setTranslationTargetLanguage(code) }

    override suspend fun setAutoTranslateLyrics(enabled: Boolean) =
        store.edit { it.setAutoTranslateLyrics(enabled) }

    override suspend fun setAutoTranslateComments(enabled: Boolean) =
        store.edit { it.setAutoTranslateComments(enabled) }

    override suspend fun setAutoSaveTranslations(enabled: Boolean) =
        store.edit { it.setAutoSaveTranslations(enabled) }

    override suspend fun setAutomaticUpdateCheck(enabled: Boolean) =
        store.edit { it.setAutomaticUpdateCheck(enabled) }

    override suspend fun setPlayerSwipeMode(mode: PlayerSwipeMode) =
        store.edit { it.setPlayerSwipeMode(mode) }

    override suspend fun setHideDuplicatesEnabled(enabled: Boolean) =
        store.edit { it.setHideDuplicatesEnabled(enabled) }

    override suspend fun setDuplicateRules(rules: com.tanos.inami.model.DuplicateRules) =
        store.edit { it.setDuplicateRules(rules) }

    override suspend fun updateEnricherBehavior(
        transform: (com.tanos.inami.model.EnricherBehavior) -> com.tanos.inami.model.EnricherBehavior,
    ) = store.edit { it.updateEnricherBehavior(transform) }

    override suspend fun setSponsorBlock(settings: com.tanos.inami.model.SponsorBlockSettings) =
        store.edit { it.setSponsorBlock(settings) }

    override suspend fun updateAmbience(
        transform: (com.tanos.inami.model.AmbienceSettings) -> com.tanos.inami.model.AmbienceSettings,
    ) = store.edit { it.updateAmbience(transform) }

    override suspend fun setTelemetryEnabled(enabled: Boolean) =
        store.edit { it.setTelemetryEnabled(enabled) }

    override suspend fun setShowTranslateIconOnLyrics(enabled: Boolean) =
        store.edit { it.setShowTranslateIconOnLyrics(enabled) }
    override suspend fun setTranslatedLyricsPlace(place: com.tanos.inami.model.TranslatedLyricsPlace) =
        store.edit { it.setTranslatedLyricsPlace(place) }
    override suspend fun setLyricsRomanization(mode: com.tanos.inami.model.LyricsRomanization) =
        store.edit { it.setLyricsRomanization(mode) }
    override suspend fun setLyricsLook(look: LyricsLook) = store.edit { it.setLyricsLook(look) }
    override suspend fun updateLyricsStyle(transform: (LyricsStyle) -> LyricsStyle) =
        store.edit { it.updateLyricsStyle(transform) }
    override suspend fun setLyricsLooseFileMatching(enabled: Boolean) =
        store.edit { it.setLyricsLooseFileMatching(enabled) }
    override suspend fun setLyricsTimingOffsetMs(offsetMs: Int) =
        store.edit { it.setLyricsTimingOffsetMs(offsetMs) }
    override suspend fun setPlayerLyricsFontScalePercent(percent: Int) =
        store.edit { it.setPlayerLyricsFontScalePercent(percent) }
    override suspend fun setPlayerOneLineLyricsFontScalePercent(percent: Int) =
        store.edit { it.setPlayerOneLineLyricsFontScalePercent(percent) }
    override suspend fun setPlayerCommentButtonEnabled(enabled: Boolean) = store.edit { it.setPlayerCommentButton(enabled) }
    override suspend fun setPlayerTopShowBack(enabled: Boolean) = store.edit { it.setPlayerTopBack(enabled) }
    override suspend fun setPlayerTopShowSongProperties(enabled: Boolean) =
        store.edit { it.setPlayerTopSongProperties(enabled) }
    override suspend fun setPlayerTopShowSleepTimer(enabled: Boolean) = store.edit { it.setPlayerTopSleep(enabled) }
    override suspend fun setPlayerTopShowLyrics(enabled: Boolean) = store.edit { it.setPlayerTopLyrics(enabled) }
    override suspend fun setPlayerTopShowQueue(enabled: Boolean) = store.edit { it.setPlayerTopQueue(enabled) }
    override suspend fun setPlayerShowShuffle(enabled: Boolean) = store.edit { it.setPlayerShowShuffle(enabled) }
    override suspend fun setPlayerShowRepeat(enabled: Boolean) = store.edit { it.setPlayerShowRepeat(enabled) }
    override suspend fun setPlayerShowLike(enabled: Boolean) = store.edit { it.setPlayerShowLike(enabled) }
    override suspend fun setPlayerShowShare(enabled: Boolean) = store.edit { it.setPlayerShowShare(enabled) }
    override suspend fun setPlayerShowDownload(enabled: Boolean) = store.edit { it.setPlayerShowDownload(enabled) }
    override suspend fun setPlayerShowLyrics(enabled: Boolean) = store.edit { it.setPlayerShowLyrics(enabled) }
    override suspend fun setPlayerBottomPrefAutoArtworkFallback(enabled: Boolean) =
        store.edit { it.setPlayerBottomPrefAutoArtworkFallback(enabled) }
    override suspend fun setPlayerTopBarStyle(style: PlayerTopBarStyle) =
        store.edit { it.setPlayerTopBarStyle(style) }
    override suspend fun setPlayerLikePosition(position: PlayerActionPosition) =
        store.edit { it.setPlayerLikePosition(position) }
    override suspend fun setPlayerSleepTimerPosition(position: PlayerActionPosition) =
        store.edit { it.setPlayerSleepTimerPosition(position) }
    override suspend fun setPlayerLyricsPosition(position: PlayerActionPosition) =
        store.edit { it.setPlayerLyricsPosition(position) }
    override suspend fun setPlayerQueuePosition(position: PlayerActionPosition) =
        store.edit { it.setPlayerQueuePosition(position) }
    override suspend fun setPlayerShufflePosition(position: PlayerActionPosition) =
        store.edit { it.setPlayerShufflePosition(position) }
    override suspend fun setPlayerRepeatPosition(position: PlayerActionPosition) =
        store.edit { it.setPlayerRepeatPosition(position) }
    override suspend fun setPlayerCommentsPosition(position: PlayerActionPosition) =
        store.edit { it.setPlayerCommentsPosition(position) }
    override suspend fun setPlayerArtworkTapShowsLyrics(enabled: Boolean) =
        store.edit { it.setPlayerArtworkTapShowsLyrics(enabled) }
    override suspend fun setPlayerAlwaysShowLyrics(enabled: Boolean) =
        store.edit { it.setPlayerAlwaysShowLyrics(enabled) }
    override suspend fun setPlayerCenterTrackInfo(enabled: Boolean) =
        store.edit { it.setPlayerCenterTrackInfo(enabled) }
    override suspend fun setPlayerPlayButtonCornerRadiusDp(radius: Int) =
        store.edit { it.setPlayerPlayButtonCornerRadiusDp(radius) }

    override suspend fun setPlayerPlayButtonWide(enabled: Boolean) =
        store.edit { it.setPlayerPlayButtonWide(enabled) }

    override suspend fun setPlayerPlayButtonAnimateRadius(enabled: Boolean) =
        store.edit { it.setPlayerPlayButtonAnimateRadius(enabled) }

    override suspend fun setPlayerPlayButtonPlayingRadiusDp(radius: Int) =
        store.edit { it.setPlayerPlayButtonPlayingRadiusDp(radius) }

    override suspend fun setPlayerShowOneLineLyric(enabled: Boolean) =
        store.edit { it.setPlayerShowOneLineLyric(enabled) }

    override suspend fun setPlayerFloatingCard(enabled: Boolean) =
        store.edit { it.setPlayerFloatingCard(enabled) }
    override suspend fun setPlayerShowSectionSeparator(enabled: Boolean) =
        store.edit { it.setPlayerShowSectionSeparator(enabled) }
    override suspend fun setPlayerShowDragHandle(enabled: Boolean) =
        store.edit { it.setPlayerShowDragHandle(enabled) }
    override suspend fun setPlayerActionOrder(order: List<PlayerCustomAction>) =
        store.edit { it.setPlayerActionOrder(order) }
    override suspend fun setNotificationPlayerActions(actions: List<NotificationPlayerAction>) =
        store.edit { it.setNotificationPlayerActions(actions) }
    override suspend fun setNotificationSmallIcon(icon: NotificationSmallIcon) =
        store.edit { it.setNotificationSmallIcon(icon) }
    override suspend fun setDiscodShrinkCoverOnPause(enabled: Boolean) =
        store.edit { it.setDiscodShrinkCoverOnPause(enabled) }

    override suspend fun setDownloadTreeUri(uri: String?) = store.edit { it.setDownloadTreeUri(uri) }
    override suspend fun setDefaultDownloadFormat(format: DownloadFormat) = store.edit { it.setDefaultDownloadFormat(format) }
    override suspend fun setMaxConcurrentDownloads(value: Int) = store.edit { it.setMaxConcurrentDownloads(value) }
    override suspend fun setDownloadOnWifiOnly(enabled: Boolean) = store.edit { it.setDownloadOnWifiOnly(enabled) }
    override suspend fun setStreamLikeDownloadSource(source: StreamLikeDownloadSource) =
        store.edit { it.setStreamLikeDownloadSource(source) }
    override suspend fun setSongRecognitionConsent(given: Boolean) = store.edit { it.setSongRecognitionConsent(given) }
    override suspend fun setLegalDisclaimerAccepted(accepted: Boolean) = store.edit { it.setLegalDisclaimerAccepted(accepted) }
    override suspend fun setSetupCompleted(completed: Boolean) = store.edit { it.setSetupCompleted(completed) }

    override suspend fun setSoulseekSearchEnabled(enabled: Boolean) = store.edit { it.setSoulseekSearchEnabled(enabled) }
    override suspend fun setSoulseekStreamingEnabled(enabled: Boolean) =
        store.edit { it.setSoulseekStreamingEnabled(enabled) }

    override suspend fun setSoundCloudSearchEnabled(enabled: Boolean) =
        store.edit { it.setSoundCloudSearchEnabled(enabled) }

    override suspend fun setResolveImportDownloadsEnabled(enabled: Boolean) =
        store.edit { it.setResolveImportDownloadsEnabled(enabled) }
    override suspend fun setLikeAction(action: LikeAction, enabled: Boolean) = store.edit { it.setLikeAction(action, enabled) }
    override suspend fun toggleSleepSign(sign: AutomaticSleepTimerInactivityCheck) = store.edit { it.toggleSleepSign(sign) }
    override suspend fun setActivityIndicatorMutedUntil(untilMs: Long) =
        store.edit { it.setActivityIndicatorMutedUntil(untilMs) }
    override suspend fun setStreamingEnabled(enabled: Boolean) = store.edit { it.setStreamingEnabled(enabled) }
    override suspend fun setQueueEnd(choice: QueueEnd) =
        store.edit { it.setQueueEnd(choice) }

    override suspend fun setFreshMixSuggestions(enabled: Boolean) =
        store.edit { it.setFreshMixSuggestions(enabled) }
    override suspend fun setLastFmRecommendationImprovementEnabled(enabled: Boolean) =
        store.edit { it.setLastFmRecommendationImprovementEnabled(enabled) }
    override suspend fun setStrictYouTubeSearchEnabled(enabled: Boolean) =
        store.edit { it.setStrictYouTubeSearchEnabled(enabled) }
    override suspend fun setEnsureYouTubeMusicResults(enabled: Boolean) =
        store.edit { it.setEnsureYouTubeMusicResults(enabled) }
    override suspend fun setYouTubeMusicAutoDownloadPlaylists(enabled: Boolean) =
        store.edit { it.setYouTubeMusicAutoDownloadPlaylists(enabled) }
    override suspend fun setYouTubeMusicAutoDownloadLiked(enabled: Boolean) =
        store.edit { it.setYouTubeMusicAutoDownloadLiked(enabled) }
    override suspend fun setYouTubeDns(service: DnsService) = store.edit { it.setYouTubeDns(service) }
    override suspend fun setYtDlpAutoUpdate(mode: YtDlpAutoUpdate) = store.edit { it.setYtDlpAutoUpdate(mode) }

    override suspend fun setAiMusic(settings: com.tanos.inami.model.AiMusicSettings) = store.edit { it.setAiMusic(settings) }

    override suspend fun setNewPipeResolveAmount(amount: Int) =
        store.edit { it.setNewPipeResolveAmount(amount) }
    override suspend fun setYtDlpCustomArguments(arguments: String) =
        store.edit { it.setYtDlpCustomArguments(arguments) }
    override suspend fun setShowExtraSearchInformation(enabled: Boolean) =
        store.edit { it.setShowExtraSearchInformation(enabled) }
    override suspend fun setDeezerArtistSearchEnabled(enabled: Boolean) =
        store.edit { it.setDeezerArtistSearchEnabled(enabled) }

    override suspend fun setFindMissingAlbumSongs(enabled: Boolean) =
        store.edit { it.setFindMissingAlbumSongs(enabled) }

    override suspend fun setProcessLyrics(enabled: Boolean) =
        store.edit { it.setProcessLyrics(enabled) }
    override suspend fun setWordSyncedLyrics(enabled: Boolean) =
        store.edit { it.setWordSyncedLyrics(enabled) }
    override suspend fun setPredictiveWordLyrics(enabled: Boolean) =
        store.edit { it.setPredictiveWordLyrics(enabled) }
    override suspend fun setSearchByLyricsEnabled(enabled: Boolean) =
        store.edit { it.setSearchByLyricsEnabled(enabled) }
    override suspend fun setLyricsPreIndexEnabled(enabled: Boolean) =
        store.edit { it.setLyricsPreIndexEnabled(enabled) }
    override suspend fun setLyricsIndexSnapshot(snapshot: LyricsIndexSnapshot) =
        store.edit { it.setLyricsIndexSnapshot(snapshot) }
    override suspend fun setSoulseekUsername(username: String) = store.edit { it.setSoulseekUsername(username) }
    override suspend fun updateSoulseekHiddenUploaders(
        transform: (com.tanos.inami.model.SoulseekHiddenUploaders) -> com.tanos.inami.model.SoulseekHiddenUploaders,
    ) = store.edit { it.updateSoulseekHiddenUploaders(transform) }
    override suspend fun setScrobblingEnabled(enabled: Boolean) = store.edit { it.setScrobblingEnabled(enabled) }
    override suspend fun setLastFmPreferences(preferences: com.tanos.inami.model.LastFmPreferences) =
        store.edit { it.setLastFmPreferences(preferences) }
    override suspend fun updateLastFmPreferences(
        transform: (com.tanos.inami.model.LastFmPreferences) -> com.tanos.inami.model.LastFmPreferences,
    ) = store.edit { it.updateLastFmPreferences(transform) }
    override suspend fun answerGoals(goals: Set<UserGoal>) = store.updateGoalDefaults { GoalDefaults.answer(it, goals) }

    override suspend fun setHomeLayout(layout: com.tanos.inami.model.HomeLayout) = store.edit { it.setHomeLayout(layout) }
    override suspend fun updateHomeLayout(
        transform: (com.tanos.inami.model.HomeLayout) -> com.tanos.inami.model.HomeLayout,
    ) = store.edit { it.updateHomeLayout(transform) }
    override suspend fun updateLibraryDisplay(
        transform: (com.tanos.inami.model.LibraryDisplaySettings) -> com.tanos.inami.model.LibraryDisplaySettings,
    ) = store.edit { it.updateLibraryDisplay(transform) }
    override suspend fun setReplaceSettingsWithProfile(enabled: Boolean) =
        store.edit { it.setReplaceSettingsWithProfile(enabled) }
}
