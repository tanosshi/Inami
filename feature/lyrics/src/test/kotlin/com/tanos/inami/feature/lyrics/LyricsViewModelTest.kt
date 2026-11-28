package com.tanos.inami.feature.lyrics

import app.cash.turbine.test
import com.tanos.inami.common.InamiResult
import com.tanos.inami.data.LyricsRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.Lyrics
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackState
import com.tanos.inami.model.RepeatMode
import com.tanos.inami.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private val song = Song(
        id = 42L,
        title = "Title",
        artist = "Artist",
        album = "Album",
        durationMs = 200_000L,
        sourceUri = "content://media/42",
    )

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `emits None then Synced for the current track`() = runTest(dispatcher) {
        val lyrics = MutableStateFlow<Lyrics>(Lyrics.None)
        val repo = FakeLyricsRepository(lyrics)
        val controller = FakePlayerController(PlaybackState(currentSong = song))
        val vm = LyricsViewModel(repo, controller, FakeSettingsRepository())

        vm.uiState.test {
            assertEquals(Lyrics.None, awaitItem().lyrics)
            lyrics.value = Lyrics.Synced(emptyList())
            assertTrue(awaitItem().lyrics is Lyrics.Synced)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `automatic load surfaces a safe repository error`() = runTest(dispatcher) {
        val repo = FakeLyricsRepository(
            MutableStateFlow(Lyrics.None),
            loadResult = InamiResult.Error(IllegalStateException("offline")),
        )
        val controller = FakePlayerController(PlaybackState(currentSong = song))
        val vm = LyricsViewModel(repo, controller, FakeSettingsRepository())

        vm.uiState.test {
            assertEquals(Lyrics.None, awaitItem().lyrics)
            vm.onLoad()
            var errored = awaitItem()
            while (errored.errorMessage == null) errored = awaitItem()
            assertFalse(errored.isLoading)
            assertEquals("Couldn't load lyrics", errored.errorMessage)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `onSeek delegates to player controller`() {
        val controller = FakePlayerController(PlaybackState(currentSong = song))
        val vm = LyricsViewModel(FakeLyricsRepository(MutableStateFlow(Lyrics.None)), controller, FakeSettingsRepository())
        vm.onSeek(12_345L)
        assertEquals(12_345L, controller.lastSeekMs)
    }

    @Test
    fun `plain lyrics trigger one background synced upgrade attempt`() = runTest(dispatcher) {
        val repo = FakeLyricsRepository(MutableStateFlow(Lyrics.Plain("Static lyrics")))
        val controller = FakePlayerController(PlaybackState(currentSong = song))
        val vm = LyricsViewModel(repo, controller, FakeSettingsRepository())

        vm.uiState.test {
            assertTrue(awaitItem().lyrics is Lyrics.Plain)
            advanceUntilIdle()
            assertEquals(1, repo.loadCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `no current song yields empty state`() = runTest(dispatcher) {
        val controller = FakePlayerController(PlaybackState(currentSong = null))
        val vm = LyricsViewModel(FakeLyricsRepository(MutableStateFlow(Lyrics.None)), controller, FakeSettingsRepository())
        vm.uiState.test {
            val state = awaitItem()
            assertNull(state.songId)
            assertEquals(Lyrics.None, state.lyrics)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private class FakeLyricsRepository(
        private val flow: Flow<Lyrics>,
        private val loadResult: InamiResult<Lyrics> = InamiResult.Success(Lyrics.None),
    ) : LyricsRepository {
        var loadCount: Int = 0
        override val lastSourceReport =
            kotlinx.coroutines.flow.MutableStateFlow<com.tanos.inami.model.LyricsSourceReport?>(null)
        override fun observeLyrics(songId: Long): Flow<Lyrics> = flow
        override suspend fun load(songId: Long, title: String, artist: String, album: String): InamiResult<Lyrics> {
            loadCount++
            return loadResult
        }
        override fun observeTranslation(songId: Long): Flow<com.tanos.inami.model.TranslatedLyrics?> = flowOf(null)
        override fun observeTargetLanguage(): Flow<String> = flowOf("en")
        override suspend fun translate(
            songId: Long,
            title: String,
            artist: String,
        ): InamiResult<com.tanos.inami.model.TranslatedLyrics> =
            InamiResult.Error(IllegalStateException("not supported in this fake"))
    }

    private class FakePlayerController(initial: PlaybackState) : PlayerController {
        override fun playNext(spec: com.tanos.inami.model.MediaItemSpec) = Unit
        private val _state = MutableStateFlow(initial)
        override val state: StateFlow<PlaybackState> = _state
        var lastSeekMs: Long = -1L
        override fun setQueue(items: List<MediaItemSpec>, startIndex: Int) = Unit
        override fun setPendingStreamQueue(
            items: List<MediaItemSpec>,
            startIndex: Int,
            suggestionPlaylist: com.tanos.inami.model.SuggestionPlaylist?,
        ) = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) { lastSeekMs = positionMs }
        override fun seekToIndex(index: Int) = Unit
        override fun moveQueueItem(from: Int, to: Int) = Unit
        override fun removeQueueItem(index: Int) = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun setRepeatMode(mode: RepeatMode) = Unit
        override fun setShuffleEnabled(enabled: Boolean) = Unit
        override fun setFavorite(mediaId: Long, favorite: Boolean) = Unit
        override fun enqueueResolved(spec: MediaItemSpec) = Unit
        override fun reResolveCurrentStream() = Unit
        override fun replaceCurrentIfStream(mediaId: String, spec: MediaItemSpec) = Unit
        override fun release() = Unit
    }

    private class FakeSettingsRepository : SettingsRepository {
        override fun observeSettings(): Flow<AppSettings> = flowOf(AppSettings())
        override suspend fun setNavMode(mode: com.tanos.inami.model.NavMode) = Unit
        override suspend fun setThemeMode(mode: com.tanos.inami.model.ThemeMode) = Unit
        override suspend fun setThemePreset(id: com.tanos.inami.model.ThemePresetId) = Unit
        override suspend fun setUseDynamicColor(enabled: Boolean) = Unit
        override suspend fun setAmoledDark(enabled: Boolean) = Unit
        override suspend fun setCustomSeedColor(color: Long?) = Unit
        override suspend fun setSyncThemeToAlbum(enabled: Boolean) = Unit
        override suspend fun setCrossfadeEnabled(enabled: Boolean) = Unit
        override suspend fun setSmartShuffleEnabled(enabled: Boolean) = Unit
        override suspend fun setVolumeNormalizationEnabled(enabled: Boolean) = Unit
        override suspend fun setVolumeNormalizationStrength(strength: com.tanos.inami.model.VolumeNormalizationStrength) = Unit
        override suspend fun setRecycleBinRetentionDays(days: Int) = Unit
        override suspend fun updateListeningHabits(
            transform: (com.tanos.inami.model.ListeningHabitsSettings) -> com.tanos.inami.model.ListeningHabitsSettings,
        ) = Unit
        override suspend fun setPlaylistShowCovers(enabled: Boolean) = Unit
        override suspend fun setFindMissingAlbumSongs(enabled: Boolean) = Unit
        override suspend fun setProcessLyrics(enabled: Boolean) = Unit
        override suspend fun setSearchByLyricsEnabled(enabled: Boolean) = Unit
        override suspend fun setLyricsPreIndexEnabled(enabled: Boolean) = Unit
        override suspend fun setLyricsIndexSnapshot(
            snapshot: com.tanos.inami.model.LyricsIndexSnapshot,
        ) = Unit
        override suspend fun setPlayerActionOrder(order: List<com.tanos.inami.model.PlayerCustomAction>) = Unit
        override suspend fun setNotificationPlayerActions(actions: List<com.tanos.inami.model.NotificationPlayerAction>) = Unit
        override suspend fun setNotificationSmallIcon(icon: com.tanos.inami.model.NotificationSmallIcon) = Unit
        override suspend fun setPlayerAlwaysShowLyrics(enabled: Boolean) = Unit
        override suspend fun setPlayerArtworkTapShowsLyrics(enabled: Boolean) = Unit
        override suspend fun setPlayerCenterTrackInfo(enabled: Boolean) = Unit
        override suspend fun setPlayerCommentsPosition(position: com.tanos.inami.model.PlayerActionPosition) = Unit
        override suspend fun setPlayerLikePosition(position: com.tanos.inami.model.PlayerActionPosition) = Unit
        override suspend fun setPlayerLyricsPosition(position: com.tanos.inami.model.PlayerActionPosition) = Unit
        override suspend fun setPlayerPlayButtonCornerRadiusDp(radius: Int) = Unit
        override suspend fun setPlayerPlayButtonWide(enabled: Boolean) = Unit
        override suspend fun setPlayerPlayButtonAnimateRadius(enabled: Boolean) = Unit
        override suspend fun setPlayerPlayButtonPlayingRadiusDp(radius: Int) = Unit
        override suspend fun setPlayerShowOneLineLyric(enabled: Boolean) = Unit
        override suspend fun setPlayerFloatingCard(enabled: Boolean) = Unit
        override suspend fun setPlayerQueuePosition(position: com.tanos.inami.model.PlayerActionPosition) = Unit
        override suspend fun setPlayerRepeatPosition(position: com.tanos.inami.model.PlayerActionPosition) = Unit
        override suspend fun setPlayerShowSectionSeparator(enabled: Boolean) = Unit
        override suspend fun setPlayerShufflePosition(position: com.tanos.inami.model.PlayerActionPosition) = Unit
        override suspend fun setPlayerSleepTimerPosition(position: com.tanos.inami.model.PlayerActionPosition) = Unit
        override suspend fun setPlayerTopBarStyle(style: com.tanos.inami.model.PlayerTopBarStyle) = Unit
        override suspend fun setCrossSyncEnabled(enabled: Boolean) = Unit
        override suspend fun setCrossSyncProviders(providers: Set<com.tanos.inami.model.SyncProvider>) = Unit
        override suspend fun setCrossSyncStrategy(strategy: com.tanos.inami.model.CrossSyncStrategy) = Unit
        override suspend fun setCrossSyncTrigger(trigger: com.tanos.inami.model.CrossSyncTrigger) = Unit
        override suspend fun setCrossSyncMethod(method: com.tanos.inami.model.CrossSyncMethod) = Unit
        override suspend fun setCrossfadeDurationMs(ms: Int) = Unit
        override suspend fun setCrossfadeCurve(curve: com.tanos.inami.model.CrossfadeCurve) = Unit
        override suspend fun setLauncherIdentity(iconId: String, nameId: String) = Unit
        override suspend fun setUiPreset(preset: com.tanos.inami.model.UiPreset) = Unit
        override suspend fun setAppFont(font: com.tanos.inami.model.AppFont) = Unit
        override suspend fun setProgressBarStyle(style: com.tanos.inami.model.ProgressBarStyle) = Unit
        override suspend fun setFluidProgressEnabled(enabled: Boolean) = Unit
        override suspend fun setAnimationSpeed(speed: com.tanos.inami.model.AnimationSpeed) = Unit
        override suspend fun setVendorAnimationSpeed(speed: com.tanos.inami.model.AnimationSpeed) = Unit
        override suspend fun setReduceMotion(mode: com.tanos.inami.model.ReduceMotion) = Unit
        override suspend fun setCornerRadiusDp(dp: Int?) = Unit
        override suspend fun setBottomBarStyle(style: com.tanos.inami.model.BottomBarStyle) = Unit
        override suspend fun setBottomBarLabels(enabled: Boolean) = Unit
        override suspend fun setBottomBarAlbumBackdrop(enabled: Boolean) = Unit
        override suspend fun setMiniPlayerSkipButton(enabled: Boolean) = Unit
        override suspend fun setMiniPlayerPlayButtonFilled(enabled: Boolean) = Unit
        override suspend fun setTabIndicatorStyle(
            style: com.tanos.inami.model.TabIndicatorStyle,
        ) = Unit
        override suspend fun setActivityIndicatorStyle(
            style: com.tanos.inami.model.ActivityIndicatorStyle,
        ) = Unit
        override suspend fun setEnabledTabs(tabs: List<com.tanos.inami.model.LibraryTab>) = Unit
        override suspend fun setNormalizationMode(mode: com.tanos.inami.model.NormalizationMode) = Unit
        override suspend fun setPreAmpDb(db: Float) = Unit
        override suspend fun setSkipSilence(enabled: Boolean) = Unit
        override suspend fun setGaplessPlaybackEnabled(enabled: Boolean) = Unit
        override suspend fun setAutomaticSleepTimerEnabled(enabled: Boolean) = Unit
        override suspend fun setAutomaticSleepTimerSchedule(
            schedule: com.tanos.inami.model.AutomaticSleepTimerSchedule,
        ) = Unit
        override suspend fun setAutomaticSleepTimerBedtimeMinutes(minutes: Int) = Unit
        override suspend fun setAutomaticSleepTimerInactivityChecks(
            checks: Set<com.tanos.inami.model.AutomaticSleepTimerInactivityCheck>,
        ) = Unit
        override suspend fun setAutoEnrichEnabled(enabled: Boolean) = Unit
        override suspend fun setAutoRescanOnPermissionGrant(enabled: Boolean) = Unit
        override suspend fun setFloatingLyricsEnabled(enabled: Boolean) = Unit
        override suspend fun setFloatingLyricsBgColor(color: Long?) = Unit
        override suspend fun setFloatingLyricsTextColor(color: Long?) = Unit
        override suspend fun setFloatingLyricsFont(font: com.tanos.inami.model.AppFont) = Unit
        override suspend fun setFloatingLyricsFontSizeSp(sp: Int) = Unit
        override suspend fun setFloatingLyricsCornerRadiusDp(dp: Int) = Unit
        override suspend fun setFloatingLyricsPaddingDp(dp: Int) = Unit
        override suspend fun setFloatingLyricsLocked(locked: Boolean) = Unit
        override suspend fun setFloatingLyricsLineCount(count: Int) = Unit
        override suspend fun setFloatingLyricsAnimation(value: com.tanos.inami.model.FloatingLyricAnimation) = Unit
        override suspend fun setFloatingLyricsOpacity(value: Int) = Unit
        override suspend fun setFloatingLyricsNoBackground(value: Boolean) = Unit
        override suspend fun setFloatingLyricsAutoContrast(value: Boolean) = Unit
        override suspend fun setLyricsSource(source: com.tanos.inami.model.LyricsSource) = Unit
        override suspend fun setLyricsLook(look: com.tanos.inami.model.LyricsLook) = Unit
        override suspend fun setPlayerLyricsFontScalePercent(percent: Int) = Unit
        override suspend fun setPlayerOneLineLyricsFontScalePercent(percent: Int) = Unit
        override suspend fun setPlayerCommentButtonEnabled(enabled: Boolean) = Unit
        override suspend fun setPlayerTopShowBack(enabled: Boolean) = Unit
        override suspend fun setPlayerTopShowSongProperties(enabled: Boolean) = Unit
        override suspend fun setPlayerTopShowSleepTimer(enabled: Boolean) = Unit
        override suspend fun setPlayerTopShowLyrics(enabled: Boolean) = Unit
        override suspend fun setPlayerTopShowQueue(enabled: Boolean) = Unit
        override suspend fun setDownloadTreeUri(uri: String?) = Unit
        override suspend fun setDefaultDownloadFormat(format: com.tanos.inami.model.DownloadFormat) = Unit
        override suspend fun setMaxConcurrentDownloads(value: Int) = Unit
        override suspend fun setStreamLikeDownloadSource(
            source: com.tanos.inami.model.StreamLikeDownloadSource,
        ) = Unit
        override suspend fun setLegalDisclaimerAccepted(accepted: Boolean) = Unit
        override suspend fun setSoulseekSearchEnabled(enabled: Boolean) = Unit
        override suspend fun setStreamingEnabled(enabled: Boolean) = Unit
        override suspend fun setStrictYouTubeSearchEnabled(enabled: Boolean) = Unit
        override suspend fun setDeezerArtistSearchEnabled(enabled: Boolean) = Unit
        override suspend fun setSoulseekUsername(username: String) = Unit
        override suspend fun setScrobblingEnabled(enabled: Boolean) = Unit
        override suspend fun updatePlayerLook(transform: (AppSettings) -> AppSettings) = Unit
        override suspend fun setDefaultPlayerLayout(
            layout: com.tanos.inami.model.DefaultPlayerLayout,
        ) = Unit
        override suspend fun setMetadataEnricherOptions(
            options: Set<com.tanos.inami.model.MetadataEnricherOption>,
        ) = Unit
        override suspend fun setCustomMetadataProviders(
            providers: List<com.tanos.inami.model.CustomMetadataProvider>,
        ) = Unit
        override suspend fun setPlayerShowShuffle(enabled: Boolean) = Unit
        override suspend fun setPlayerShowRepeat(enabled: Boolean) = Unit
        override suspend fun setPlayerShowLike(enabled: Boolean) = Unit
        override suspend fun setPlayerShowShare(enabled: Boolean) = Unit
        override suspend fun setPlayerShowDownload(enabled: Boolean) = Unit
        override suspend fun setPlayerShowLyrics(enabled: Boolean) = Unit
        override suspend fun setPlayerBottomPrefAutoArtworkFallback(enabled: Boolean) = Unit
        override suspend fun setDiscodShrinkCoverOnPause(enabled: Boolean) = Unit
        override suspend fun setResolveImportDownloadsEnabled(enabled: Boolean) = Unit
        override suspend fun setTranslationProvidersEnabled(
            providers: Set<com.tanos.inami.model.TranslationProvider>,
        ) = Unit
        override suspend fun setTranslationProviderOrder(
            order: List<com.tanos.inami.model.TranslationProvider>,
        ) = Unit
        override suspend fun setTranslationTargetLanguage(code: String) = Unit
        override suspend fun setAutoTranslateLyrics(enabled: Boolean) = Unit
        override suspend fun setAutoTranslateComments(enabled: Boolean) = Unit
        override suspend fun setAutoSaveTranslations(enabled: Boolean) = Unit
        override suspend fun setExpressiveVibrationsEnabled(enabled: Boolean) = Unit
        override suspend fun setPlayerSwipeMode(mode: com.tanos.inami.model.PlayerSwipeMode) = Unit
        override suspend fun setHideDuplicatesEnabled(enabled: Boolean) = Unit
        override suspend fun setTelemetryEnabled(enabled: Boolean) = Unit
        override suspend fun setShowTranslateIconOnLyrics(enabled: Boolean) = Unit
        override suspend fun setProgressBarStateStyles(
            styles: com.tanos.inami.model.ProgressBarStateStyles,
        ) = Unit
        override suspend fun setCustomCrossfadeCurveStrength(strength: Float) = Unit
        override suspend fun setAutoEnrichOnlineOnly(enabled: Boolean) = Unit
        override suspend fun setMinimalQuickFilterEnabled(enabled: Boolean) = Unit
        override suspend fun setSoundCloudSearchEnabled(enabled: Boolean) = Unit
        override suspend fun setAutoplaySimilarSongs(enabled: Boolean) = Unit
        override suspend fun setLastFmRecommendationImprovementEnabled(enabled: Boolean) = Unit
        override suspend fun setEnsureYouTubeMusicResults(enabled: Boolean) = Unit
        override suspend fun setYouTubeMusicLightMetadata(enabled: Boolean) = Unit
        override suspend fun setYouTubeMusicAutoDownloadPlaylists(enabled: Boolean) = Unit
        override suspend fun setYouTubeMusicAutoDownloadLiked(enabled: Boolean) = Unit
        override suspend fun setNewPipeResolveAmount(amount: Int) = Unit
        override suspend fun setYtDlpCustomArguments(arguments: String) = Unit
        override suspend fun setShowExtraSearchInformation(enabled: Boolean) = Unit
        override suspend fun setReplaceSettingsWithProfile(enabled: Boolean) = Unit
        override suspend fun setEqualizer(settings: com.tanos.inami.model.EqualizerAppSettings) = Unit
        override suspend fun setExternalAudio(settings: com.tanos.inami.model.ExternalAudioSettings) = Unit
        override suspend fun setHeadGestures(settings: com.tanos.inami.model.HeadGestureSettings) = Unit
        override suspend fun setNetworking(settings: com.tanos.inami.model.NetworkingSettings) = Unit
        override suspend fun setStreamingFallbacks(settings: com.tanos.inami.model.StreamingFallbackSettings) = Unit
    }
}
