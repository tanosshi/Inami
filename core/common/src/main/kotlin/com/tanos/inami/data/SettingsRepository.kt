package com.tanos.inami.data

import com.tanos.inami.model.DnsService
import com.tanos.inami.model.YtDlpAutoUpdate
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.CacheLimits
import com.tanos.inami.model.ColorSource
import com.tanos.inami.model.CoverTint
import com.tanos.inami.model.LikeAction
import com.tanos.inami.model.QueueEnd
import com.tanos.inami.model.ReduceMotion
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.AutomaticSleepTimerInactivityCheck
import com.tanos.inami.model.AutomaticSleepTimerSchedule
import com.tanos.inami.model.EqualizerAppSettings
import com.tanos.inami.model.ExternalAudioSettings
import com.tanos.inami.model.HeadGestureSettings
import com.tanos.inami.model.CrossSyncTrigger
import com.tanos.inami.model.FloatingLyricsSettings
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.CornerSettings
import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.SongTransition
import com.tanos.inami.model.SoundShape
import com.tanos.inami.model.StreamingFallbackSettings
import com.tanos.inami.model.ListeningHabitsSettings
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.CustomMetadataProvider
import com.tanos.inami.model.DefaultPlayerLayout
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.LyricsLook
import com.tanos.inami.model.LyricsStyle
import com.tanos.inami.model.LyricsSource
import com.tanos.inami.model.LyricsIndexSnapshot
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.NavMode
import com.tanos.inami.model.NormalizationMode
import com.tanos.inami.model.PlayerSwipeMode
import com.tanos.inami.model.ProgressBarStyle
import com.tanos.inami.model.ProgressBarStateStyles
import com.tanos.inami.model.PlayerActionPosition
import com.tanos.inami.model.PlayerTopBarStyle
import com.tanos.inami.model.PlayerCustomAction
import com.tanos.inami.model.NotificationPlayerAction
import com.tanos.inami.model.NotificationSmallIcon
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.TabIndicatorStyle
import com.tanos.inami.model.ActivityIndicatorStyle
import com.tanos.inami.model.ThemeMode
import com.tanos.inami.model.ThemePresetId
import com.tanos.inami.model.UiPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface SettingsRepository {
    fun observeSettings(): Flow<AppSettings>
    
    fun observeRawPreferences(): Flow<Map<String, Any?>> = kotlinx.coroutines.flow.emptyFlow()

    suspend fun setNavMode(mode: NavMode)
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setThemePreset(id: ThemePresetId)
    suspend fun setUseDynamicColor(enabled: Boolean)
    suspend fun setAmoledDark(enabled: Boolean)
    suspend fun setCustomSeedColor(color: Long?)
    suspend fun setSyncThemeToAlbum(enabled: Boolean)

    /** A null [preset] keeps the current one; a null [seed] leaves the colours to the preset. */
    suspend fun setAccent(preset: ThemePresetId?, seed: Long?) = Unit

    /** Leaves an own accent colour in place to come back to. */
    suspend fun setColorSource(source: ColorSource) = Unit

    /** What the colours are while no cover is there to take them from. */
    suspend fun setRestingColorSource(source: ColorSource) = Unit

    suspend fun setCoverTint(tint: CoverTint) = Unit

    suspend fun setSongTransition(transition: SongTransition) = Unit

    suspend fun setLauncherIdentity(iconId: String, nameId: String)

    suspend fun repairLauncherEntry() = Unit
    suspend fun setUiPreset(preset: UiPreset)
    suspend fun setAppFont(font: AppFont)

    suspend fun applyCustomFont(font: com.tanos.inami.model.CustomFont?) = Unit

    suspend fun applyInstalledSources(
        installed: com.tanos.inami.model.InstalledSources,
        added: com.tanos.inami.model.InstalledSources,
    ) = Unit

    /** Switches on sources that are installed already. */
    suspend fun enableSources(sources: com.tanos.inami.model.InstalledSources) = Unit
    suspend fun setProgressBarStyle(style: ProgressBarStyle)
    suspend fun setProgressBarStateStyles(styles: ProgressBarStateStyles)
    suspend fun setDefaultPlayerLayout(layout: DefaultPlayerLayout)

    suspend fun updatePlayerLook(transform: (AppSettings) -> AppSettings)

    suspend fun updateSavedPlayerLooks(
        transform: (List<com.tanos.inami.model.SavedPlayerLook>) -> List<com.tanos.inami.model.SavedPlayerLook>,
    ) = Unit
    suspend fun setFluidProgressEnabled(enabled: Boolean)
    suspend fun setAnimationSpeed(speed: AnimationSpeed)
    suspend fun setVendorAnimationSpeed(speed: AnimationSpeed)
    suspend fun setReduceMotion(mode: ReduceMotion)
    suspend fun setCornerRadiusDp(dp: Int?)

    /** Changes every corner at once or single parts, always from what is stored right now. */
    suspend fun updateCorners(transform: (CornerSettings) -> CornerSettings) = Unit
    suspend fun setTabIndicatorStyle(style: TabIndicatorStyle)
    suspend fun setNavRailSide(side: com.tanos.inami.model.NavRailSide)
    suspend fun setSideNavStyle(style: com.tanos.inami.model.SideNavStyle)
    suspend fun setBottomBarStyle(style: com.tanos.inami.model.BottomBarStyle)
    suspend fun setBottomBarLabels(enabled: Boolean)
    suspend fun setBottomBarAlbumBackdrop(enabled: Boolean)
    suspend fun setMiniPlayerSkipButton(enabled: Boolean)
    suspend fun setMiniPlayerPlayButtonFilled(enabled: Boolean)
    suspend fun setActivityIndicatorStyle(style: ActivityIndicatorStyle)
    suspend fun setExpressiveVibrationsEnabled(enabled: Boolean)
    suspend fun setEnabledTabs(tabs: List<LibraryTab>)

    suspend fun setNormalizationMode(mode: NormalizationMode)
    suspend fun setPreAmpDb(db: Float)
    suspend fun setSkipSilence(enabled: Boolean)
    suspend fun setHideExplicitSongs(enabled: Boolean) = Unit
    suspend fun setSongRecognitionConsent(given: Boolean) = Unit
    suspend fun setFadeOnPause(enabled: Boolean) = Unit
    suspend fun setPlayOnHeadphones(enabled: Boolean) = Unit
    suspend fun setPlayAlongsideApps(enabled: Boolean) = Unit
    suspend fun setSongGapSeconds(seconds: Int) = Unit
    suspend fun setSoundShape(shape: SoundShape) = Unit
    suspend fun setPlaybackRate(rate: com.tanos.inami.model.PlaybackRate)
    suspend fun setAutomaticSleepTimerEnabled(enabled: Boolean)

    /** Null switches it off and keeps the schedule for the next time. */
    suspend fun setAutomaticSleepTimer(schedule: AutomaticSleepTimerSchedule?) = Unit
    suspend fun setAutomaticSleepTimerSchedule(schedule: AutomaticSleepTimerSchedule)
    suspend fun setAutomaticSleepTimerBedtimeMinutes(minutes: Int)
    suspend fun setAutomaticSleepTimerInactivityChecks(checks: Set<AutomaticSleepTimerInactivityCheck>)
    suspend fun toggleSleepSign(sign: AutomaticSleepTimerInactivityCheck) = Unit
    suspend fun setGaplessPlaybackEnabled(enabled: Boolean)
    suspend fun setSmartShuffleEnabled(enabled: Boolean)
    suspend fun setCrossfadeEnabled(enabled: Boolean)
    suspend fun setVolumeNormalizationEnabled(enabled: Boolean)
    suspend fun setEqualizer(settings: EqualizerAppSettings)
    suspend fun setExternalAudio(settings: ExternalAudioSettings)

    /** Read-modify-write inside one DataStore transaction, so rapid edits never undo each other. */
    suspend fun updateExternalAudio(transform: (ExternalAudioSettings) -> ExternalAudioSettings) =
        setExternalAudio(transform(observeSettings().first().externalAudio))
    suspend fun setHeadGestures(settings: HeadGestureSettings)

    suspend fun updateHeadGestures(transform: (HeadGestureSettings) -> HeadGestureSettings) =
        setHeadGestures(transform(observeSettings().first().headGestures))
    suspend fun setNetworking(settings: NetworkingSettings)

    /** Read-modify-write in one step, so rapid toggles never undo each other. */
    suspend fun updateNetworking(transform: (NetworkingSettings) -> NetworkingSettings) =
        setNetworking(transform(observeSettings().first().networking))
    suspend fun setStreamingFallbacks(settings: StreamingFallbackSettings)

    /** Read-modify-write inside one DataStore transaction, so rapid toggles never undo each other. */
    suspend fun updateStreamingFallbacks(transform: (StreamingFallbackSettings) -> StreamingFallbackSettings) =
        setStreamingFallbacks(transform(observeSettings().first().streamingFallbacks))
    suspend fun setRecycleBinRetentionDays(days: Int)
    suspend fun setCacheLimits(limits: CacheLimits)

    suspend fun updateListeningHabits(transform: (ListeningHabitsSettings) -> ListeningHabitsSettings)

    suspend fun setPlaylistShowCovers(enabled: Boolean)
    suspend fun setCrossSyncEnabled(enabled: Boolean)
    suspend fun setCrossSyncTrigger(trigger: CrossSyncTrigger)
    suspend fun setCrossfadeDurationMs(ms: Int)

    suspend fun setImproveStreamedAlbumCovers(enabled: Boolean) = Unit

    suspend fun setAutoEnrichEnabled(enabled: Boolean)

    suspend fun setAutoEnrichOnlineOnly(enabled: Boolean) = Unit

    suspend fun setAutoRescanOnPermissionGrant(enabled: Boolean)
    suspend fun setMetadataEnricherOptions(options: Set<MetadataEnricherOption>)

    /** Inside one DataStore transaction, so rapid taps never undo each other. */
    suspend fun setMetadataSources(options: Set<MetadataEnricherOption>, enabled: Boolean) = Unit
    suspend fun setMinimalQuickFilterEnabled(enabled: Boolean) = Unit
    suspend fun setCustomMetadataProviders(providers: List<CustomMetadataProvider>)
    suspend fun updateCustomMetadataProviders(transform: (List<CustomMetadataProvider>) -> List<CustomMetadataProvider>) = Unit
    suspend fun setFloatingLyricsEnabled(enabled: Boolean)
    suspend fun updateFloatingLyrics(transform: (FloatingLyricsSettings) -> FloatingLyricsSettings) = Unit
    suspend fun setLyricsSource(source: LyricsSource)

    suspend fun setTranslationProvidersEnabled(providers: Set<TranslationProvider>)

    suspend fun setTranslationProviderOrder(order: List<TranslationProvider>)

    /** The engines to ask, in this order. The others are off and keep their place behind them. */
    suspend fun setTranslationEngines(used: List<TranslationProvider>) = Unit

    suspend fun setTranslationTargetLanguage(code: String)

    suspend fun setAutoTranslateLyrics(enabled: Boolean)

    suspend fun setAutoTranslateComments(enabled: Boolean)

    suspend fun setAutoSaveTranslations(enabled: Boolean)

    suspend fun setAutomaticUpdateCheck(enabled: Boolean)

    suspend fun setPlayerSwipeMode(mode: PlayerSwipeMode)

    suspend fun setHideDuplicatesEnabled(enabled: Boolean)

    suspend fun setDuplicateRules(rules: com.tanos.inami.model.DuplicateRules) = Unit

    suspend fun updateEnricherBehavior(
        transform: (com.tanos.inami.model.EnricherBehavior) -> com.tanos.inami.model.EnricherBehavior,
    ) = Unit

    suspend fun setSponsorBlock(settings: com.tanos.inami.model.SponsorBlockSettings) = Unit

    suspend fun updateAmbience(transform: (com.tanos.inami.model.AmbienceSettings) -> com.tanos.inami.model.AmbienceSettings) = Unit

    suspend fun setTelemetryEnabled(enabled: Boolean)

    suspend fun setShowTranslateIconOnLyrics(enabled: Boolean)
    suspend fun setTranslatedLyricsPlace(place: com.tanos.inami.model.TranslatedLyricsPlace) = Unit
    suspend fun setLyricsRomanization(mode: com.tanos.inami.model.LyricsRomanization) = Unit
    suspend fun setLyricsLook(look: LyricsLook)
    suspend fun updateLyricsStyle(transform: (LyricsStyle) -> LyricsStyle) = Unit
    suspend fun setLyricsLooseFileMatching(enabled: Boolean) = Unit
    suspend fun setLyricsTimingOffsetMs(offsetMs: Int) = Unit
    suspend fun setPlayerLyricsFontScalePercent(percent: Int)
    suspend fun setPlayerOneLineLyricsFontScalePercent(percent: Int)
    suspend fun setPlayerCommentButtonEnabled(enabled: Boolean)
    suspend fun setPlayerTopShowBack(enabled: Boolean)
    suspend fun setPlayerTopShowSongProperties(enabled: Boolean)
    suspend fun setPlayerTopShowSleepTimer(enabled: Boolean)
    suspend fun setPlayerTopShowLyrics(enabled: Boolean)
    suspend fun setPlayerTopShowQueue(enabled: Boolean)
    suspend fun setPlayerShowShuffle(enabled: Boolean)
    suspend fun setPlayerShowRepeat(enabled: Boolean)
    suspend fun setPlayerShowLike(enabled: Boolean)
    suspend fun setPlayerShowShare(enabled: Boolean)
    suspend fun setPlayerShowDownload(enabled: Boolean)
    suspend fun setPlayerShowLyrics(enabled: Boolean)
    suspend fun setPlayerBottomPrefAutoArtworkFallback(enabled: Boolean)
    suspend fun setPlayerTopBarStyle(style: PlayerTopBarStyle)
    suspend fun setPlayerLikePosition(position: PlayerActionPosition)
    suspend fun setPlayerSleepTimerPosition(position: PlayerActionPosition)
    suspend fun setPlayerLyricsPosition(position: PlayerActionPosition)
    suspend fun setPlayerQueuePosition(position: PlayerActionPosition)
    suspend fun setPlayerShufflePosition(position: PlayerActionPosition)
    suspend fun setPlayerRepeatPosition(position: PlayerActionPosition)
    suspend fun setPlayerCommentsPosition(position: PlayerActionPosition)
    suspend fun setPlayerArtworkTapShowsLyrics(enabled: Boolean)
    suspend fun setPlayerAlwaysShowLyrics(enabled: Boolean)
    suspend fun setPlayerCenterTrackInfo(enabled: Boolean)
    suspend fun setPlayerPlayButtonCornerRadiusDp(radius: Int)

    suspend fun setPlayerPlayButtonWide(enabled: Boolean)

    suspend fun setPlayerPlayButtonAnimateRadius(enabled: Boolean)

    suspend fun setPlayerPlayButtonPlayingRadiusDp(radius: Int)

    suspend fun setPlayerShowOneLineLyric(enabled: Boolean)

    suspend fun setPlayerFloatingCard(enabled: Boolean)
    suspend fun setPlayerShowSectionSeparator(enabled: Boolean)
    suspend fun setPlayerShowDragHandle(enabled: Boolean) = Unit
    suspend fun setPlayerActionOrder(order: List<PlayerCustomAction>)
    suspend fun setNotificationPlayerActions(actions: List<NotificationPlayerAction>)
    suspend fun setNotificationSmallIcon(icon: NotificationSmallIcon)
    suspend fun setDiscodShrinkCoverOnPause(enabled: Boolean)

    suspend fun setDownloadTreeUri(uri: String?)
    suspend fun setDefaultDownloadFormat(format: DownloadFormat)
    suspend fun setMaxConcurrentDownloads(value: Int)
    suspend fun setDownloadOnWifiOnly(enabled: Boolean) = Unit
    suspend fun setStreamLikeDownloadSource(source: StreamLikeDownloadSource)
    suspend fun setLegalDisclaimerAccepted(accepted: Boolean)
    suspend fun setSetupCompleted(completed: Boolean) = Unit

    suspend fun setSoulseekSearchEnabled(enabled: Boolean)
    suspend fun setSoulseekStreamingEnabled(enabled: Boolean) = Unit
    suspend fun setSoundCloudSearchEnabled(enabled: Boolean) = Unit

    suspend fun setResolveImportDownloadsEnabled(enabled: Boolean)
    suspend fun setLikeAction(action: LikeAction, enabled: Boolean) = Unit
    suspend fun setActivityIndicatorMutedUntil(untilMs: Long) = Unit
    suspend fun setStreamingEnabled(enabled: Boolean)
    suspend fun setQueueEnd(choice: QueueEnd) = Unit
    suspend fun setFreshMixSuggestions(enabled: Boolean) = Unit
    suspend fun setLastFmRecommendationImprovementEnabled(enabled: Boolean) = Unit
    suspend fun setStrictYouTubeSearchEnabled(enabled: Boolean)
    suspend fun setEnsureYouTubeMusicResults(enabled: Boolean) = Unit
    suspend fun setYouTubeMusicAutoDownloadPlaylists(enabled: Boolean) = Unit
    suspend fun setYouTubeMusicAutoDownloadLiked(enabled: Boolean) = Unit
    suspend fun setNewPipeResolveAmount(amount: Int) = Unit

    suspend fun setYouTubeDns(service: DnsService) = Unit
    suspend fun setYtDlpAutoUpdate(mode: YtDlpAutoUpdate) = Unit
    suspend fun setAiMusic(settings: com.tanos.inami.model.AiMusicSettings) = Unit
    suspend fun setYtDlpCustomArguments(arguments: String) = Unit
    suspend fun setShowExtraSearchInformation(enabled: Boolean) = Unit
    suspend fun setDeezerArtistSearchEnabled(enabled: Boolean)

    suspend fun setFindMissingAlbumSongs(enabled: Boolean)

    suspend fun setProcessLyrics(enabled: Boolean)
    suspend fun setWordSyncedLyrics(enabled: Boolean) = Unit
    suspend fun setPredictiveWordLyrics(enabled: Boolean) = Unit
    suspend fun setSearchByLyricsEnabled(enabled: Boolean)
    suspend fun setLyricsPreIndexEnabled(enabled: Boolean)
    suspend fun setLyricsIndexSnapshot(snapshot: LyricsIndexSnapshot)
    suspend fun setSoulseekUsername(username: String)
    suspend fun updateSoulseekHiddenUploaders(
        transform: (com.tanos.inami.model.SoulseekHiddenUploaders) -> com.tanos.inami.model.SoulseekHiddenUploaders,
    ) = Unit
    suspend fun setScrobblingEnabled(enabled: Boolean)
    suspend fun setLastFmPreferences(preferences: com.tanos.inami.model.LastFmPreferences) = Unit
    suspend fun updateLastFmPreferences(transform: (com.tanos.inami.model.LastFmPreferences) -> com.tanos.inami.model.LastFmPreferences) =
        setLastFmPreferences(transform(observeSettings().first().lastFm))
    /** Saves the answer to "What do you want Inami for?" and moves the starting values that belong to it. */
    suspend fun answerGoals(goals: Set<com.tanos.inami.model.UserGoal>) = Unit

    suspend fun setHomeLayout(layout: com.tanos.inami.model.HomeLayout) = Unit

    /** Changes the layout that is saved right now, so quick changes in a row all count. */
    suspend fun updateHomeLayout(transform: (com.tanos.inami.model.HomeLayout) -> com.tanos.inami.model.HomeLayout) = Unit

    suspend fun updateLibraryDisplay(
        transform: (com.tanos.inami.model.LibraryDisplaySettings) -> com.tanos.inami.model.LibraryDisplaySettings,
    ) = Unit
    suspend fun setReplaceSettingsWithProfile(enabled: Boolean) = Unit
}
