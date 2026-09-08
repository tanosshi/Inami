package com.tanos.inami.data

import com.tanos.inami.model.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first

class DesktopSettingsRepository(
    private val store: AppearanceSettingsStore
) : SettingsRepository {
    override fun observeSettings(): Flow<AppSettings> = store.observeSettings()

    override fun observeRawPreferences(): Flow<Map<String, Any?>> = store.observeSettings().map { settings ->
        // Minimal mapping for telemetry tracking. 
        // Inami Android's TelemetryRepositoryImpl diffs raw DataStore snapshots; 
        // here we diff a projected map of the AppSettings model.
        mapOf(
            "telemetry_enabled" to settings.telemetryEnabled,
            "theme_mode" to settings.themeMode.name,
            "theme_preset" to settings.themePresetId.name,
            "amoled_dark" to settings.amoledDark,
            "app_font" to settings.appFont.name,
            "nav_mode" to settings.navMode.name,
            "streaming_enabled" to settings.streamingEnabled,
            "scrobbling_enabled" to settings.scrobblingEnabled,
        )
    }

    override suspend fun setNavMode(mode: NavMode) {}
    override suspend fun setThemeMode(mode: ThemeMode) = store.setThemeMode(mode)
    override suspend fun setThemePreset(id: ThemePresetId) = store.setThemePreset(id)
    override suspend fun setUseDynamicColor(enabled: Boolean) {}
    override suspend fun setAmoledDark(enabled: Boolean) = store.setAmoledDark(enabled)
    override suspend fun setCustomSeedColor(color: Long?) {}
    override suspend fun setSyncThemeToAlbum(enabled: Boolean) {}
    override suspend fun setLauncherIcon(iconId: String) {}
    override suspend fun setAppDisplayNameOverride(name: String?) {}
    override suspend fun setUiPreset(preset: UiPreset) {}
    override suspend fun setAppFont(font: AppFont) {}
    override suspend fun setProgressBarStyle(style: ProgressBarStyle) {}
    override suspend fun setProgressBarStateStyles(styles: ProgressBarStateStyles) {}
    override suspend fun setDefaultPlayerLayout(layout: DefaultPlayerLayout) {}
    override suspend fun setFluidProgressEnabled(enabled: Boolean) {}
    override suspend fun setAnimationSpeed(speed: AnimationSpeed) {}
    override suspend fun setVendorAnimationSpeed(speed: AnimationSpeed) {}
    override suspend fun setCornerRadiusDp(dp: Int?) {}
    override suspend fun setTabIndicatorStyle(style: TabIndicatorStyle) {}
    override suspend fun setExpressiveVibrationsEnabled(enabled: Boolean) {}
    override suspend fun setEnabledTabs(tabs: List<LibraryTab>) {}
    override suspend fun setNormalizationMode(mode: NormalizationMode) {}
    override suspend fun setPreAmpDb(db: Float) {}
    override suspend fun setSkipSilence(enabled: Boolean) {}
    override suspend fun setAutomaticSleepTimerEnabled(enabled: Boolean) {}
    override suspend fun setAutomaticSleepTimerSchedule(schedule: AutomaticSleepTimerSchedule) {}
    override suspend fun setAutomaticSleepTimerBedtimeMinutes(minutes: Int) {}
    override suspend fun setAutomaticSleepTimerInactivityChecks(checks: Set<AutomaticSleepTimerInactivityCheck>) {}
    override suspend fun setGaplessPlaybackEnabled(enabled: Boolean) {}
    override suspend fun setSmartShuffleEnabled(enabled: Boolean) {}
    override suspend fun setCrossfadeEnabled(enabled: Boolean) {}
    override suspend fun setVolumeNormalizationEnabled(enabled: Boolean) {}
    override suspend fun setVolumeNormalizationStrength(strength: VolumeNormalizationStrength) {}
    override suspend fun setEqualizer(settings: EqualizerAppSettings) {}
    override suspend fun setExternalAudio(settings: ExternalAudioSettings) {}
    override suspend fun setNetworking(settings: NetworkingSettings) {}
    override suspend fun setRecycleBinRetentionDays(days: Int) {}
    override suspend fun setPlaylistShowCovers(enabled: Boolean) {}
    override suspend fun setCrossSyncEnabled(enabled: Boolean) {}
    override suspend fun setCrossSyncProviders(providers: Set<SyncProvider>) {}
    override suspend fun setCrossSyncStrategy(strategy: CrossSyncStrategy) {}
    override suspend fun setCrossSyncMainSource(provider: SyncProvider) {}
    override suspend fun setCrossSyncTrigger(trigger: CrossSyncTrigger) {}
    override suspend fun setCrossSyncMethod(method: CrossSyncMethod) {}
    override suspend fun setCrossfadeDurationMs(ms: Int) {}
    override suspend fun setCrossfadeCurve(curve: CrossfadeCurve) {}
    override suspend fun setAutoEnrichEnabled(enabled: Boolean) {}
    override suspend fun setImproveStreamedAlbumCovers(enabled: Boolean) {
        val settings = store.observeSettings().first()
        store.setSettings(settings.copy(improveStreamedAlbumCovers = enabled))
    }
    override suspend fun setAutoRescanOnPermissionGrant(enabled: Boolean) {}
    override suspend fun setMetadataEnricherOptions(options: Set<MetadataEnricherOption>) {}
    override suspend fun setCustomMetadataProviders(providers: List<CustomMetadataProvider>) {}
    override suspend fun setFloatingLyricsEnabled(enabled: Boolean) {}
    override suspend fun setFloatingLyricsBgColor(color: Long?) {}
    override suspend fun setFloatingLyricsTextColor(color: Long?) {}
    override suspend fun setFloatingLyricsFont(font: AppFont) {}
    override suspend fun setFloatingLyricsFontSizeSp(sp: Int) {}
    override suspend fun setFloatingLyricsCornerRadiusDp(dp: Int) {}
    override suspend fun setFloatingLyricsPaddingDp(dp: Int) {}
    override suspend fun setFloatingLyricsLocked(locked: Boolean) {}
    override suspend fun setFloatingLyricsLineCount(count: Int) {}
    override suspend fun setFloatingLyricsAnimation(value: FloatingLyricAnimation) {}
    override suspend fun setFloatingLyricsOpacity(value: Int) {}
    override suspend fun setFloatingLyricsNoBackground(value: Boolean) {}
    override suspend fun setFloatingLyricsAutoContrast(value: Boolean) {}
    override suspend fun setLyricsSource(source: LyricsSource) {}
    override suspend fun setTranslationProvidersEnabled(providers: Set<TranslationProvider>) {}
    override suspend fun setTranslationProviderOrder(order: List<TranslationProvider>) {}
    override suspend fun setTranslationTargetLanguage(code: String) {}
    override suspend fun setAutoTranslateLyrics(enabled: Boolean) {}
    override suspend fun setAutoTranslateComments(enabled: Boolean) {}
    override suspend fun setAutoSaveTranslations(enabled: Boolean) {}
    override suspend fun setPlayerSwipeMode(mode: PlayerSwipeMode) {}
    override suspend fun setHideDuplicatesEnabled(enabled: Boolean) {}
    override suspend fun setTelemetryEnabled(enabled: Boolean) {}
    override suspend fun setShowTranslateIconOnLyrics(enabled: Boolean) {}
    override suspend fun setLyricsLook(look: LyricsLook) {}
    override suspend fun setPlayerLyricsFontScalePercent(percent: Int) {}
    override suspend fun setPlayerCommentButtonEnabled(enabled: Boolean) {}
    override suspend fun setPlayerTopShowBack(enabled: Boolean) {}
    override suspend fun setPlayerTopShowSongProperties(enabled: Boolean) {}
    override suspend fun setPlayerTopShowSleepTimer(enabled: Boolean) {}
    override suspend fun setPlayerTopShowLyrics(enabled: Boolean) {}
    override suspend fun setPlayerTopShowQueue(enabled: Boolean) {}
    override suspend fun setPlayerShowShuffle(enabled: Boolean) {}
    override suspend fun setPlayerShowRepeat(enabled: Boolean) {}
    override suspend fun setPlayerShowLike(enabled: Boolean) {}
    override suspend fun setPlayerShowShare(enabled: Boolean) {}
    override suspend fun setPlayerShowDownload(enabled: Boolean) {}
    override suspend fun setPlayerShowLyrics(enabled: Boolean) {}
    override suspend fun setPlayerBottomPrefAutoArtworkFallback(enabled: Boolean) {}
    override suspend fun setPlayerTopBarStyle(style: PlayerTopBarStyle) {}
    override suspend fun setPlayerLikePosition(position: PlayerActionPosition) {}
    override suspend fun setPlayerSleepTimerPosition(position: PlayerActionPosition) {}
    override suspend fun setPlayerLyricsPosition(position: PlayerActionPosition) {}
    override suspend fun setPlayerQueuePosition(position: PlayerActionPosition) {}
    override suspend fun setPlayerShufflePosition(position: PlayerActionPosition) {}
    override suspend fun setPlayerRepeatPosition(position: PlayerActionPosition) {}
    override suspend fun setPlayerCommentsPosition(position: PlayerActionPosition) {}
    override suspend fun setPlayerArtworkTapShowsLyrics(enabled: Boolean) {}
    override suspend fun setPlayerAlwaysShowLyrics(enabled: Boolean) {}
    override suspend fun setPlayerCenterTrackInfo(enabled: Boolean) {}
    override suspend fun setPlayerPlayButtonCornerRadiusDp(radius: Int) {}
    override suspend fun setPlayerPlayButtonWide(enabled: Boolean) {}
    override suspend fun setPlayerPlayButtonAnimateRadius(enabled: Boolean) {}
    override suspend fun setPlayerPlayButtonPlayingRadiusDp(radius: Int) {}
    override suspend fun setPlayerShowOneLineLyric(enabled: Boolean) {}
    override suspend fun setPlayerFloatingCard(enabled: Boolean) {}
    override suspend fun setPlayerShowSectionSeparator(enabled: Boolean) {}
    override suspend fun setPlayerActionOrder(order: List<PlayerCustomAction>) {}
    override suspend fun setNotificationPlayerActions(actions: List<NotificationPlayerAction>) {}
    override suspend fun setSamsungShrinkCoverOnPause(enabled: Boolean) {}
    override suspend fun setDownloadTreeUri(uri: String?) {}
    override suspend fun setDefaultDownloadFormat(format: DownloadFormat) {}
    override suspend fun setMaxConcurrentDownloads(value: Int) {}
    override suspend fun setStreamLikeDownloadSource(source: StreamLikeDownloadSource) {}
    override suspend fun setLegalDisclaimerAccepted(accepted: Boolean) {}
    override suspend fun setSoulseekSearchEnabled(enabled: Boolean) {}
    override suspend fun setResolveImportDownloadsEnabled(enabled: Boolean) {}
    override suspend fun setStreamingEnabled(enabled: Boolean) {}
    override suspend fun setStrictYouTubeSearchEnabled(enabled: Boolean) {}
    override suspend fun setDeezerArtistSearchEnabled(enabled: Boolean) {}
    override suspend fun setFindMissingAlbumSongs(enabled: Boolean) {}
    override suspend fun setProcessLyrics(enabled: Boolean) {}
    override suspend fun setSearchByLyricsEnabled(enabled: Boolean) {}
    override suspend fun setLyricsPreIndexEnabled(enabled: Boolean) {}
    override suspend fun setLyricsIndexSnapshot(snapshot: LyricsIndexSnapshot) {}
    override suspend fun setYtDlpEngineInfo(version: String?, updatedAtMs: Long?) {}
    override suspend fun setSoulseekUsername(username: String) {}
    override suspend fun setScrobblingEnabled(enabled: Boolean) {}
}
