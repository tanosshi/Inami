package com.tanos.inami.feature.shell.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.entry
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.NavEntry
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation3.ui.NavDisplay
import com.tanos.inami.feature.library.picker.FolderPickerScreen
import com.tanos.inami.feature.lyrics.LyricsRoute
import com.tanos.inami.feature.profile.screen.CommentsScreen
import com.tanos.inami.feature.shell.adaptive.supportsTwoPane
import com.tanos.inami.feature.streaming.StreamingScreen
import com.tanos.inami.feature.shell.screens.AlbumDetailScreen
import com.tanos.inami.feature.shell.screens.AlbumsScreen
import com.tanos.inami.feature.shell.screens.ArtistDetailScreen
import com.tanos.inami.feature.shell.screens.ArtistOnlineSongsScreen
import com.tanos.inami.feature.shell.screens.ArtistsScreen
import com.tanos.inami.feature.shell.screens.DetailPlaceholder
import com.tanos.inami.feature.shell.screens.FavouritesScreen
import com.tanos.inami.feature.shell.screens.FoldersScreen
import com.tanos.inami.feature.shell.screens.GenreDetailScreen
import com.tanos.inami.feature.shell.screens.SongPropertiesScreen
import com.tanos.inami.feature.shell.screens.GenresScreen
import com.tanos.inami.feature.shell.screens.HomeScreen
import com.tanos.inami.feature.shell.screens.MostPlayedScreen
import com.tanos.inami.feature.shell.screens.RecentlyPlayedScreen
import com.tanos.inami.feature.shell.screens.PlaylistCrossSyncScreen
import com.tanos.inami.feature.shell.screens.PlaylistDetailScreen
import com.tanos.inami.feature.shell.screens.PlaylistsScreen
import com.tanos.inami.feature.shell.screens.SmartPlaylistEditorScreen
import com.tanos.inami.feature.shell.screens.TagEditorScreen
import com.tanos.inami.feature.shell.screens.TracksScreen
import com.tanos.inami.feature.shell.settings.EnrichmentProgressScreen
import com.tanos.inami.feature.shell.settings.HigherQualitySongsScreen
import com.tanos.inami.feature.shell.settings.ResolveProgressScreen
import com.tanos.inami.feature.shell.settings.TranslationProgressScreen
import com.tanos.inami.feature.shell.settings.MetadataInspectorScreen
import com.tanos.inami.feature.shell.settings.MetadataEnricherSettingsRoute
import com.tanos.inami.feature.shell.settings.equalizer.EqualizerRoute
import com.tanos.inami.feature.shell.settings.CrossSyncingScreen
import com.tanos.inami.feature.shell.settings.RecyclingBinScreen
import com.tanos.inami.feature.shell.settings.SettingsRoute
import com.tanos.inami.feature.shell.settings.TrueSongsScreen
import com.tanos.inami.feature.shell.settings.PlayerPresetRoute
import com.tanos.inami.feature.shell.settings.PlayerLookRoute
import com.tanos.inami.feature.shell.settings.NotificationStyleRoute
import com.tanos.inami.feature.shell.settings.ProgressBarStyleRoute
import com.tanos.inami.feature.streaming.download.DownloadsScreen
import com.tanos.inami.feature.shell.shells.animationDurationMillis
import com.tanos.inami.model.AnimationSpeed

@Composable
fun InamiNavDisplay(
    backStack: TopLevelBackStack,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    onNavigateBack: () -> Unit = backStack::removeLast,
    onOpenAlbum: (AlbumDetail) -> Unit = backStack::add,
    onOpenArtist: (ArtistDetail) -> Unit = backStack::add,
    onOpenSettings: () -> Unit = {},
    onOpenDownloads: () -> Unit = { backStack.add(Downloads) },
) {
    val twoPane = supportsTwoPane()
    val enterFadeDuration = animationDurationMillis(animationSpeed, fastDurationMillis = 90)
    val enterScaleDuration = animationDurationMillis(animationSpeed, fastDurationMillis = 140)
    val exitDuration = animationDurationMillis(animationSpeed, fastDurationMillis = 70)
    val settingsNavigationDuration = animationDurationMillis(animationSpeed, fastDurationMillis = 240)
    NavDisplay(
        backStack = backStack.entries,
        onBack = { onNavigateBack() },
        modifier = modifier,
        transitionSpec = {
            (fadeIn(tween(enterFadeDuration)) + scaleIn(
                initialScale = 0.985f,
                animationSpec = tween(enterScaleDuration, easing = FastOutSlowInEasing),
            )) togetherWith
                (fadeOut(tween(exitDuration)) + scaleOut(
                    targetScale = 0.995f,
                    animationSpec = tween(exitDuration),
                ))
        },
        popTransitionSpec = {
            (fadeIn(tween(enterFadeDuration)) + scaleIn(
                initialScale = 0.985f,
                animationSpec = tween(enterScaleDuration, easing = FastOutSlowInEasing),
            )) togetherWith
                (fadeOut(tween(exitDuration)) + scaleOut(
                    targetScale = 0.995f,
                    animationSpec = tween(exitDuration),
                ))
        },
        predictivePopTransitionSpec = {
            (fadeIn(tween(enterFadeDuration)) + scaleIn(
                initialScale = 0.985f,
                animationSpec = tween(enterScaleDuration, easing = FastOutSlowInEasing),
            )) togetherWith
                (fadeOut(tween(exitDuration)) + scaleOut(
                    targetScale = 0.995f,
                    animationSpec = tween(exitDuration),
                ))
        },
        entryProvider = entryProvider<NavKey> {
            entry<Home> {
                HomeScreen(
                    onOpenAlbum = onOpenAlbum,
                    onOpenArtist = onOpenArtist,
                    onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
                    onOpenSmartPlaylist = { id -> backStack.add(SmartPlaylistEditor(id)) },
                    onOpenRecentlyPlayed = { backStack.openHomeDestination(RecentlyPlayed) },
                    onOpenMostPlayed = { backStack.openHomeDestination(MostPlayed) },
                    onOpenTracks = { backStack.openHomeDestination(Tracks) },
                    onOpenFavourites = { backStack.openHomeDestination(Favourites) },
                    onGenreClick = { id, name -> backStack.add(GenreDetail(id, name)) },
                    onOpenGenres = { backStack.openHomeDestination(Genres) },
                    onOpenFolderPicker = { backStack.add(FolderPicker) },
                    onOpenSettings = onOpenSettings,
                    contentPadding = contentPadding,
                )
            }
            entry<Tracks> {
                TracksScreen(
                    contentPadding = contentPadding,
                    onOpenFolderPicker = { backStack.add(FolderPicker) },
                    onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
                    onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
                    onOpenProperties = { id -> backStack.add(SongProperties(id)) },
                )
            }
            entry<Playlists> {
                PlaylistsScreen(
                    onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
                    onOpenSmartPlaylist = { id -> backStack.add(SmartPlaylistEditor(id)) },
                    onOpenCrossSync = { id -> backStack.add(PlaylistCrossSync(id)) },
                    onOpenBulkImport = { backStack.add(BulkPlaylistImport) },
                    onOpenOnlinePlaylist = { pl ->
                        backStack.add(OnlinePlaylistDetail(pl.id, pl.title, pl.thumbnailUrl, pl.trackCount))
                    },
                    contentPadding = contentPadding,
                )
            }
            entry<BulkPlaylistImport> {
                com.tanos.inami.feature.library.playlist.BulkPlaylistImportScreen(
                    onNavigateUp = { onNavigateBack() },
                    onOpenSettings = { backStack.add(Settings) },
                    onOpenYouTubeLogin = { backStack.add(YouTubeLogin) },
                    onViewPlaylist = { playlist ->
                        backStack.add(
                            OnlinePlaylistDetail(
                                playlist.id,
                                playlist.title,
                                playlist.thumbnailUrl,
                                playlist.trackCount,
                            ),
                        )
                    },
                )
            }
            entry<YouTubeLogin> {
                SettingsRoute(
                    openYouTubeMusicLoginInitially = true,
                )
            }

            entry<OnlinePlaylistDetail> { key ->
                com.tanos.inami.feature.library.playlist.OnlinePlaylistScreen(
                    playlistId = key.playlistId,
                    title = key.title,
                    thumbnailUrl = key.thumbnailUrl,
                    onNavigateUp = { onNavigateBack() },
                    onOpenCrossSync = { id -> backStack.add(PlaylistCrossSync(id)) },
                    onOpenOnlineArtist = { name -> backStack.add(ArtistOnlineSongs(name)) },
                    onOpenOnlineSongProperties = { track ->
                        backStack.add(
                            OnlineSongProperties(
                                title = track.title,
                                artist = track.artist,
                                artworkUrl = track.thumbnailUrl,
                                sourceUrl = track.sourceUrl,
                                durationMs = track.durationMs,
                            ),
                        )
                    },
                )
            }
            entry<Folders> {
                FoldersScreen(
                    contentPadding = contentPadding,
                    onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
                    onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
                    onOpenProperties = { id -> backStack.add(SongProperties(id)) },
                    onOpenFolderPicker = { backStack.add(FolderPicker) },
                )
            }
            entry<Genres> {
                GenresScreen(
                    onGenreClick = { id, name -> backStack.add(GenreDetail(id, name)) },
                    contentPadding = contentPadding,
                )
            }
            entry<GenreDetail> { key ->
                GenreDetailScreen(
                    key = key,
                    onNavigateUp = { onNavigateBack() },
                    contentPadding = contentPadding,
                )
            }
            entry<SongProperties> { key ->
                SongPropertiesScreen(
                    songId = key.songId,
                    onNavigateUp = { onNavigateBack() },
                    onOpenReplacement = { replacementId ->
                        backStack.removeLast()
                        backStack.add(SongProperties(replacementId))
                    },
                )
            }
            entry<OnlineSongProperties> { key ->
                SongPropertiesScreen(
                    songId = null,
                    onlineTitle = key.title,
                    onlineArtist = key.artist,
                    onlineArtworkUrl = key.artworkUrl,
                    onlineSourceUrl = key.sourceUrl,
                    onlineDurationMs = key.durationMs,
                    onNavigateUp = { onNavigateBack() },
                )
            }
            entry<Favourites> {
                FavouritesScreen(
                    contentPadding = contentPadding,
                    onOpenAlbum = { backStack.add(AlbumDetail(it.toString())) },
                    onOpenPlaylist = { backStack.add(PlaylistDetail(it)) },
                )
            }

            entry<Albums> {
                if (twoPane) {
                    AlbumsTwoPane(contentPadding = contentPadding)
                } else {
                    AlbumsScreen(onOpen = onOpenAlbum, contentPadding = contentPadding)
                }
            }
            entry<AlbumDetail> { key ->
                AlbumDetailScreen(
                    key = key,
                    contentPadding = contentPadding,
                    onNavigateUp = { onNavigateBack() },
                    onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
                    onOpenProperties = { id -> backStack.add(SongProperties(id)) },
                    onOpenOnlineProperties = { track ->
                        backStack.add(
                            OnlineSongProperties(
                                title = track.title,
                                artist = track.artist,
                                artworkUrl = track.thumbnailUrl,
                                sourceUrl = track.sourceUrl,
                                durationMs = track.durationMs,
                            ),
                        )
                    },
                )
            }

            entry<Artists> {
                if (twoPane) {
                    ArtistsTwoPane(contentPadding = contentPadding)
                } else {
                    ArtistsScreen(onOpen = onOpenArtist, contentPadding = contentPadding)
                }
            }
            entry<ArtistDetail> { key ->
                ArtistDetailScreen(
                    key = key,
                    contentPadding = contentPadding,
                    onNavigateUp = { onNavigateBack() },
                    onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
                    onOpenProperties = { id -> backStack.add(SongProperties(id)) },
                    onOpenLocalSongs = { id, name -> backStack.add(ArtistLocalSongs(id, name)) },
                )
            }
            entry<ArtistLocalSongs> { key ->
                com.tanos.inami.feature.shell.screens.ArtistLibraryScreen(
                    artistId = key.artistId,
                    artistName = key.artistName,
                    contentPadding = contentPadding,
                    onNavigateUp = { onNavigateBack() },
                    onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
                    onOpenProperties = { id -> backStack.add(SongProperties(id)) },
                )
            }
            entry<ArtistOnlineSongs> { key ->
                ArtistOnlineSongsScreen(
                    key = key,
                    contentPadding = contentPadding,
                    onNavigateUp = { onNavigateBack() },
                )
            }

            entry<PlaylistDetail> { key ->
                PlaylistDetailScreen(
                    key = key,
                    contentPadding = contentPadding,
                    onNavigateUp = { onNavigateBack() },
                    onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
                    onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
                    onOpenOnlineArtist = { name -> backStack.add(ArtistOnlineSongs(name)) },
                    onOpenSongProperties = { id -> backStack.add(SongProperties(id)) },
                    onOpenCrossSync = { id -> backStack.add(PlaylistCrossSync(id)) },
                    onOpenOnlineSongProperties = { track ->
                        backStack.add(
                            OnlineSongProperties(
                                title = track.title,
                                artist = track.artist,
                                artworkUrl = track.thumbnailUrl,
                                sourceUrl = track.sourceUrl,
                                durationMs = track.durationMs,
                            ),
                        )
                    },
                )
            }
            entry<PlaylistCrossSync> { key ->
                PlaylistCrossSyncScreen(
                    key = key,
                    contentPadding = contentPadding,
                    onNavigateUp = { onNavigateBack() },
                )
            }
            entry<TagEditor> { key ->
                TagEditorScreen(key, onNavigateUp = { onNavigateBack() })
            }
            entry<SmartPlaylistEditor> { key ->
                SmartPlaylistEditorScreen(key, onNavigateUp = { onNavigateBack() })
            }
            entry<RecentlyPlayed> {
                RecentlyPlayedScreen(
                    onNavigateUp = { onNavigateBack() },
                    contentPadding = contentPadding,
                    onOpenArtist = { backStack.add(ArtistDetail(it.toString())) },
                    onOpenAlbum = { backStack.add(AlbumDetail(it.toString())) },
                    onOpenProperties = { backStack.add(SongProperties(it)) },
                )
            }
            entry<MostPlayed> {
                MostPlayedScreen(
                    onNavigateUp = { onNavigateBack() },
                    contentPadding = contentPadding,
                    onOpenArtist = { backStack.add(ArtistDetail(it.toString())) },
                    onOpenAlbum = { backStack.add(AlbumDetail(it.toString())) },
                    onOpenProperties = { backStack.add(SongProperties(it)) },
                )
            }
            entry<FolderPicker> {
                FolderPickerScreen(onNavigateUp = { onNavigateBack() })
            }

            entry<Settings> {
                SettingsRoute(
                    contentPadding = contentPadding,
                    onOpenMetadataInspector = { backStack.add(MetadataInspector) },
                    onOpenEnricherSettings = { backStack.add(MetadataEnricherSettings) },
                    onOpenEqualizer = { backStack.add(EqualizerSettings) },
                    onOpenHigherQualitySongs = { backStack.add(HigherQualitySongs) },
                    onOpenEnrichmentProgress = { backStack.add(EnrichmentProgress) },
                    onOpenTranslationProgress = { backStack.add(TranslationProgress) },
                    onOpenPlayerPresets = { backStack.add(PlayerPresets) },
                    onOpenNotificationStyle = { backStack.add(NotificationStyle) },
                    onOpenDownloads = onOpenDownloads,
                    onOpenRecyclingBin = { backStack.add(RecyclingBin) },
                    onOpenTrueSongs = { backStack.add(TrueSongs) },
                    onOpenPlayerLook = { backStack.add(PlayerLook) },
                    onOpenProgressStyles = { backStack.add(ProgressBarStyles) },
                    onOpenCategory = { category, targetSettingId ->
                        backStack.add(SettingsCategoryDetail(category, targetSettingId))
                    },
                )
            }
            entry<SettingsCategoryDetail>(
                metadata = NavDisplay.transitionSpec {
                    (
                        slideInHorizontally(tween(settingsNavigationDuration)) { it / 4 } +
                            fadeIn(tween(settingsNavigationDuration))
                        ) togetherWith (
                        slideOutHorizontally(tween(settingsNavigationDuration)) { -it / 6 } +
                            fadeOut(tween(settingsNavigationDuration / 2))
                        )
                } + NavDisplay.popTransitionSpec {
                    (
                        slideInHorizontally(tween(settingsNavigationDuration)) { -it / 6 } +
                            fadeIn(tween(settingsNavigationDuration))
                        ) togetherWith (
                        slideOutHorizontally(tween(settingsNavigationDuration)) { it / 4 } +
                            fadeOut(tween(settingsNavigationDuration / 2))
                        )
                } + NavDisplay.predictivePopTransitionSpec {
                    (
                        slideInHorizontally(tween(settingsNavigationDuration)) { -it / 6 } +
                            fadeIn(tween(settingsNavigationDuration))
                        ) togetherWith (
                        slideOutHorizontally(tween(settingsNavigationDuration)) { it / 4 } +
                            fadeOut(tween(settingsNavigationDuration / 2))
                        )
                },
            ) { key ->
                SettingsRoute(
                    contentPadding = contentPadding,
                    selectedCategory = key.category,
                    selectedSettingId = key.targetSettingId,
                    onNavigateUp = { onNavigateBack() },
                    onOpenCategory = { category, targetSettingId ->
                        if (backStack.currentTop is SettingsCategoryDetail) backStack.removeLast()
                        backStack.add(SettingsCategoryDetail(category, targetSettingId))
                    },
                    onOpenMetadataInspector = { backStack.add(MetadataInspector) },
                    onOpenEnricherSettings = { backStack.add(MetadataEnricherSettings) },
                    onOpenEqualizer = { backStack.add(EqualizerSettings) },
                    onOpenHigherQualitySongs = { backStack.add(HigherQualitySongs) },
                    onOpenEnrichmentProgress = { backStack.add(EnrichmentProgress) },
                    onOpenTranslationProgress = { backStack.add(TranslationProgress) },
                    onOpenPlayerPresets = { backStack.add(PlayerPresets) },
                    onOpenNotificationStyle = { backStack.add(NotificationStyle) },
                    onOpenDownloads = onOpenDownloads,
                    onOpenRecyclingBin = { backStack.add(RecyclingBin) },
                    onOpenTrueSongs = { backStack.add(TrueSongs) },
                    onOpenPlayerLook = { backStack.add(PlayerLook) },
                    onOpenProgressStyles = { backStack.add(ProgressBarStyles) },
                )
            }
            entry<RecyclingBin> {
                RecyclingBinScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<TrueSongs> {
                TrueSongsScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<CrossSyncing> {
                CrossSyncingScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<PlayerPresets> {
                PlayerPresetRoute(onApplied = { onNavigateBack() })
            }
            entry<PlayerLook> {
                PlayerLookRoute(onOpenProgressStyles = { backStack.add(ProgressBarStyles) })
            }
            entry<NotificationStyle> {
                NotificationStyleRoute(contentPadding = contentPadding)
            }
            entry<ProgressBarStyles> {
                ProgressBarStyleRoute()
            }
            entry<Downloads> {
                DownloadsScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<MetadataInspector> {
                MetadataInspectorScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<MetadataEnricherSettings> {
                MetadataEnricherSettingsRoute(onNavigateUp = { onNavigateBack() })
            }
            entry<EqualizerSettings> {
                EqualizerRoute(onNavigateUp = { onNavigateBack() })
            }
            entry<EnrichmentProgress> {
                EnrichmentProgressScreen(
                    onNavigateUp = { onNavigateBack() },
                    onCustomizeEnricher = { backStack.add(MetadataEnricherSettings) },
                    viewModel = hiltViewModel(),
                )
            }
            entry<HigherQualitySongs> {
                HigherQualitySongsScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<ResolveProgress> {
                ResolveProgressScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<TranslationProgress> {
                TranslationProgressScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<Search> {
                StreamingScreen(
                    modifier = Modifier.fillMaxSize(),
                    onOpenArtist = { artist ->
                        backStack.add(ArtistDetail(artist.sourceId, artist.name, artist.imageUrl))
                    },
                    onOpenPlaylist = { playlist ->
                        backStack.add(
                            OnlinePlaylistDetail(
                                playlist.id,
                                playlist.title,
                                playlist.thumbnailUrl,
                                playlist.trackCount,
                            ),
                        )
                    },
                )
            }
            entry<Help> { HelpScreen(contentPadding = contentPadding) }

            entry<Lyrics> {
                LyricsRoute(
                    modifier = Modifier.fillMaxSize(),
                    onNavigateUp = { onNavigateBack() },
                )
            }
            entry<Streaming> {
                StreamingScreen(
                    modifier = Modifier.fillMaxSize(),
                    onOpenArtist = { artist ->
                        backStack.add(ArtistDetail(artist.sourceId, artist.name, artist.imageUrl))
                    },
                    onOpenPlaylist = { playlist ->
                        backStack.add(
                            OnlinePlaylistDetail(
                                playlist.id,
                                playlist.title,
                                playlist.thumbnailUrl,
                                playlist.trackCount,
                            ),
                        )
                    },
                )
            }
            entry<Comments> { key ->
                CommentsScreen(
                    modifier = Modifier.fillMaxSize(),
                    trackId = key.trackId,
                )
            }

        }.onlyWhatThisLibrarySupports(com.tanos.inami.app.LocalBackendUiPolicy.current),
    )
}

/**
 * Another device's library shows only screens that read it (D12). Every other screen works on this phone's
 * own data, so under Remote it would show or change the wrong library: it isn't created at all.
 */
private fun ((NavKey) -> NavEntry<NavKey>).onlyWhatThisLibrarySupports(policy: com.tanos.inami.app.BackendUiPolicy): (NavKey) -> NavEntry<NavKey> =
    { key -> if (phoneSupports(key, policy)) this(key) else NavEntry(key) { NotAvailableForThisLibrary() } }

/** Desktop's rule, minus the phone screens that read or write this phone's own statistics or tags. */
internal fun phoneSupports(route: NavKey, policy: com.tanos.inami.app.BackendUiPolicy): Boolean =
    !policy.remote || route !is SongProperties && route != MostPlayed && route != RecentlyPlayed &&
        com.tanos.inami.app.backendSupports(route, policy)

@Composable
private fun NotAvailableForThisLibrary() {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
        androidx.compose.material3.Text(
            "Not available for another device's library",
            style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AlbumsTwoPane(contentPadding: PaddingValues) {
    var selected by remember { mutableStateOf<AlbumDetail?>(null) }
    Row(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(0.4f).fillMaxSize()) {
            AlbumsScreen(onOpen = { selected = it }, contentPadding = contentPadding)
        }
        Box(modifier = Modifier.weight(0.6f).fillMaxSize()) {
            val current = selected
            if (current == null) DetailPlaceholder() else AlbumDetailScreen(current, contentPadding = contentPadding)
        }
    }
}

@Composable
private fun ArtistsTwoPane(contentPadding: PaddingValues) {
    var selected by remember { mutableStateOf<ArtistDetail?>(null) }
    Row(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(0.4f).fillMaxSize()) {
            ArtistsScreen(onOpen = { selected = it }, contentPadding = contentPadding)
        }
        Box(modifier = Modifier.weight(0.6f).fillMaxSize()) {
            val current = selected
            if (current == null) DetailPlaceholder() else ArtistDetailScreen(current, contentPadding = contentPadding)
        }
    }
}

@Composable
private fun HelpScreen(contentPadding: PaddingValues) {
    HomeScreen(contentPadding = contentPadding)
}
