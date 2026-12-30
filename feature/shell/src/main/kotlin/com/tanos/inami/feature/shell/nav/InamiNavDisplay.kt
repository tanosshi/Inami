package com.tanos.inami.feature.shell.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalReducedMotion
import com.tanos.inami.feature.library.browse.TrackSelectionController
import com.tanos.inami.feature.library.insight.MusicInsightScreen
import com.tanos.inami.feature.library.picker.FolderPickerScreen
import com.tanos.inami.feature.library.picker.SongPickerScreen
import com.tanos.inami.feature.library.picker.SongPickerTarget
import com.tanos.inami.feature.library.playlist.LikedSongsScreen
import com.tanos.inami.feature.library.servers.MusicServersScreen
import com.tanos.inami.feature.library.taildrive.TaildriveScreen
import com.tanos.inami.feature.lyrics.LyricsRoute
import com.tanos.inami.feature.profile.screen.CommentsScreen
import com.tanos.inami.feature.shell.SearchTrackOptionsSheet
import com.tanos.inami.feature.shell.adaptive.supportsTwoPane
import com.tanos.inami.feature.shell.device.DeviceCapabilitiesRoute
import com.tanos.inami.feature.shell.headgestures.HeadGesturesRoute
import com.tanos.inami.feature.shell.lyricseditor.LyricsEditorScreen
import com.tanos.inami.feature.shell.screens.AlbumDetailScreen
import com.tanos.inami.feature.shell.screens.AlbumsScreen
import com.tanos.inami.feature.shell.screens.ArtistDetailScreen
import com.tanos.inami.feature.shell.screens.ArtistOnlineSongsScreen
import com.tanos.inami.feature.shell.screens.ArtistsScreen
import com.tanos.inami.feature.shell.screens.DetailPlaceholder
import com.tanos.inami.feature.shell.screens.FavouritesScreen
import com.tanos.inami.feature.shell.screens.FoldersScreen
import com.tanos.inami.feature.shell.screens.GenreDetailScreen
import com.tanos.inami.feature.shell.screens.GenresScreen
import com.tanos.inami.feature.shell.screens.HomeScreen
import com.tanos.inami.feature.shell.screens.LibraryScreen
import com.tanos.inami.feature.shell.screens.MostPlayedScreen
import com.tanos.inami.feature.shell.screens.OnThisDayRoute
import com.tanos.inami.feature.shell.screens.PlaylistCrossSyncScreen
import com.tanos.inami.feature.shell.screens.PlaylistDetailScreen
import com.tanos.inami.feature.shell.screens.PlaylistsScreen
import com.tanos.inami.feature.shell.screens.PushedFavouritesScreen
import com.tanos.inami.feature.shell.screens.PushedGenresScreen
import com.tanos.inami.feature.shell.screens.PushedLibraryPage
import com.tanos.inami.feature.shell.screens.RecentlyAddedRoute
import com.tanos.inami.feature.shell.screens.RecentlyPlayedScreen
import com.tanos.inami.feature.shell.screens.SmartPlaylistEditorScreen
import com.tanos.inami.feature.shell.screens.SongPropertiesScreen
import com.tanos.inami.feature.shell.screens.TracksScreen
import com.tanos.inami.feature.shell.settings.CrossSyncingScreen
import com.tanos.inami.feature.shell.settings.LocalSettingsLinks
import com.tanos.inami.feature.shell.settings.LyricsAppearanceRoute
import com.tanos.inami.feature.shell.settings.MetadataInspectorScreen
import com.tanos.inami.feature.shell.settings.NotificationStyleRoute
import com.tanos.inami.feature.shell.settings.PlayerLookRoute
import com.tanos.inami.feature.shell.settings.ProgressBarStyleRoute
import com.tanos.inami.feature.shell.settings.RecyclingBinScreen
import com.tanos.inami.feature.shell.settings.ResolveProgressScreen
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.SettingsRoute
import com.tanos.inami.feature.shell.settings.TranslationProgressScreen
import com.tanos.inami.feature.shell.settings.equalizer.EqualizerRoute
import com.tanos.inami.feature.shell.settings.look.CornerEditorScreen
import com.tanos.inami.feature.shell.settings.settingsCategory
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoRoute
import com.tanos.inami.feature.shell.shells.HabitDataSettings
import com.tanos.inami.feature.shell.storage.StorageRoute
import com.tanos.inami.feature.streaming.StreamingScreen
import com.tanos.inami.feature.streaming.download.DownloadsScreen
import com.tanos.inami.feature.streaming.search.RemoteTrackOptions
import com.tanos.inami.model.AnimationSpeed
import com.tanos.inami.model.OnlineService
import com.tanos.inami.provider.ui.LocalProviders
import com.tanos.inami.provider.ui.ProviderNavigator
import com.tanos.inami.provider.ui.ProviderSettingsSection

@Composable
fun InamiNavDisplay(
    backStack: TopLevelBackStack,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animationSpeed: AnimationSpeed = AnimationSpeed.FAST,
    covered: Boolean = false,
    onNavigateBack: () -> Unit = backStack::navigateBack,
    onOpenAlbum: (AlbumDetail) -> Unit = backStack::add,
    onOpenArtist: (ArtistDetail) -> Unit = backStack::add,
    onOpenSettings: () -> Unit = {},
    onOpenDownloads: () -> Unit = { backStack.add(Downloads) },
) {
    val motion = InamiMotion(MaterialTheme.motionScheme, animationSpeed, LocalReducedMotion.current)
    val providers = LocalProviders.current
    val navigateBack by rememberUpdatedState(onNavigateBack)
    val searchTrackOptionsSheet: @Composable (RemoteTrackOptions) -> Unit = { options ->
        SearchTrackOptionsSheet(options, backStack::add) { name -> onOpenArtist(ArtistDetail(artistId = "lastfm:$name", artistName = name)) }
    }
    val providerNavigator = remember(backStack) {
        object : ProviderNavigator {
            override fun open(key: NavKey) {
                backStack.add(key)
            }

            override fun openSettings(section: ProviderSettingsSection) {
                backStack.add(
                    SettingsCategoryDetail(
                        when (section) {
                            ProviderSettingsSection.SOULSEEK -> SettingsCategory.SOULSEEK
                            ProviderSettingsSection.DOWNLOADS -> SettingsCategory.DOWNLOADS
                        },
                    ),
                )
            }

            override fun back() {
                navigateBack()
            }
        }
    }
    val twoPane = supportsTwoPane()
    val tracker = rememberNavMotionTracker(backStack)
    val shiftPx = with(LocalDensity.current) { SharedAxisShift.roundToPx() }
    val bottomClearance = contentPadding.calculateBottomPadding()
    val libraryPage: @Composable (NavKey, @Composable (Modifier, PaddingValues, TrackSelectionController) -> Unit) -> Unit = { route, page ->
        PushedLibraryPage(
            route = route,
            onNavigateUp = { onNavigateBack() },
            onFixHabitData = { backStack.add(HabitDataSettings) },
            contentPadding = contentPadding,
            content = page,
        )
    }
    val detailEntries = backStack.detailEntries
    if (detailEntries.isEmpty()) return
    NavDisplay(
        // Tab roots stay in the shell pager; keeping them here made predictive back preview Home
        // inside the detail overlay on top of the real Home page.
        backStack = detailEntries,
        onBack = { onNavigateBack() },
        // Both pages of a transition are see-through halfway, and the tab lies right below.
        modifier = modifier.background(MaterialTheme.colorScheme.surface),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberEntryViewModelStoreDecorator(),
            rememberExitTouchPassthroughDecorator(),
        ),
        transitionSpec = {
            when {
                covered -> EnterTransition.None togetherWith ExitTransition.None
                tracker.tabSwitch -> fadeThrough(motion)
                else -> sharedAxisX(motion, shiftPx, forward = true)
            }
        },
        popTransitionSpec = {
            when {
                covered -> EnterTransition.None togetherWith ExitTransition.None
                tracker.tabSwitch -> fadeThrough(motion)
                else -> sharedAxisX(motion, shiftPx, forward = false)
            }
        },
        predictivePopTransitionSpec = { predictiveBack(motion, shiftPx) },
        entryProvider = entryProvider<NavKey> {
            providers.uis.forEach { ui -> with(ui) { screens(providerNavigator) } }
            entry<Home> {
                HomeScreen(
                    onOpenAlbum = onOpenAlbum,
                    onOpenArtist = onOpenArtist,
                    onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
                    onOpenSmartPlaylist = { id -> backStack.add(SmartPlaylistEditor(id)) },
                    onOpenRecentlyPlayed = { backStack.openHomeDestination(RecentlyPlayed) },
                    onOpenMostPlayed = { backStack.openHomeDestination(MostPlayed) },
                    onOpenRecentlyAdded = { backStack.openHomeDestination(RecentlyAdded) },
                    onOpenOnThisDay = { backStack.openHomeDestination(OnThisDay) },
                    onOpenFavourites = { backStack.openHomeDestination(FavouritesDetail) },
                    onGenreClick = { id, name -> backStack.add(GenreDetail(id, name)) },
                    onOpenGenres = { backStack.openHomeDestination(GenresDetail) },
                    onOpenPage = backStack::add,
                    contentPadding = contentPadding,
                    onOpenSongProperties = { id -> backStack.add(SongProperties(id)) },
                )
            }
            entry<Library> { LibraryScreen(onOpenPage = backStack::add, contentPadding = contentPadding) }
            entry<Tracks> { key ->
                libraryPage(key) { pageModifier, pagePadding, selection ->
                    TracksScreen(
                        modifier = pageModifier,
                        contentPadding = pagePadding,
                        onOpenFolderPicker = { backStack.add(FolderPicker) },
                        onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
                        onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
                        onOpenProperties = { id -> backStack.add(SongProperties(id)) },
                        selectionController = selection,
                    )
                }
            }
            entry<Playlists> { key ->
                libraryPage(key) { pageModifier, pagePadding, _ ->
                    PlaylistsScreen(
                        onOpenPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
                        onOpenSmartPlaylist = { id -> backStack.add(SmartPlaylistEditor(id)) },
                        onOpenCrossSync = { id -> backStack.add(PlaylistCrossSync(id)) },
                        onOpenBulkImport = { backStack.add(BulkPlaylistImport) },
                        onOpenLikedSongs = { backStack.add(LikedSongs) },
                        onOpenOnlinePlaylist = { pl ->
                            backStack.add(OnlinePlaylistDetail(pl.id, pl.title, pl.thumbnailUrl, pl.trackCount))
                        },
                        modifier = pageModifier,
                        contentPadding = pagePadding,
                    )
                }
            }
            entry<BulkPlaylistImport> {
                com.tanos.inami.feature.library.playlist.BulkPlaylistImportScreen(
                    onNavigateUp = { onNavigateBack() },
                    onOpenSettings = { backStack.add(Settings) },
                    onOpenYouTubeLogin = { backStack.add(AccountLogin(OnlineService.YOUTUBE_MUSIC)) },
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
                    onViewLocalPlaylist = { id -> backStack.add(PlaylistDetail(id)) },
                )
            }
            entry<AccountLogin> { key ->
                SettingsRoute(
                    onConnectAccount = { backStack.add(AccountLogin(it)) },
                    contentPadding = contentPadding,
                    openLoginInitially = key.service,
                    selectedCategory = key.service.settingsCategory,
                    onOpenCategory = { category, targetSettingId ->
                        backStack.add(SettingsCategoryDetail(category, targetSettingId))
                    },
                    onNavigateUp = { onNavigateBack() },
                )
            }

            entry<SpotifyPlaylistOpen> { key ->
                com.tanos.inami.feature.library.playlist.SpotifyPlaylistOpenScreen(
                    playlistId = key.playlistId,
                    title = key.title,
                    onNavigateUp = { onNavigateBack() },
                    contentPadding = contentPadding,
                    onOpened = { id ->
                        backStack.remove(key)
                        backStack.add(PlaylistDetail(id))
                    },
                )
            }

            entry<OnlinePlaylistDetail> { key ->
                OnlinePlaylistPage(
                    key = key,
                    backStack = backStack,
                    contentPadding = contentPadding,
                    onNavigateUp = { onNavigateBack() },
                    onOpenPlaylist = { id ->
                        backStack.remove(key)
                        backStack.add(PlaylistDetail(id))
                    },
                )
            }
            entry<LikedSongs> { key ->
                LikedSongsScreen(
                    localPage = { id, header ->
                        PlaylistPage(PlaylistDetail(id), backStack, contentPadding, onNavigateUp = { onNavigateBack() }, headerContent = header)
                    },
                    onlinePage = { playlist, header ->
                        OnlinePlaylistPage(
                            key = OnlinePlaylistDetail(playlist.id, playlist.title, playlist.thumbnailUrl, playlist.trackCount),
                            backStack = backStack,
                            contentPadding = contentPadding,
                            onNavigateUp = { onNavigateBack() },
                            onOpenPlaylist = { id ->
                                backStack.remove(key)
                                backStack.add(PlaylistDetail(id))
                            },
                            // The page itself moves on to the playlist on this phone.
                            onKeptInSync = {},
                            headerContent = header,
                        )
                    },
                )
            }
            entry<Folders> { key ->
                libraryPage(key) { pageModifier, pagePadding, _ ->
                    FoldersScreen(
                        modifier = pageModifier,
                        contentPadding = pagePadding,
                        onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
                        onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
                        onOpenProperties = { id -> backStack.add(SongProperties(id)) },
                        onOpenFolderPicker = { backStack.add(FolderPicker) },
                        onOpenTaildrive = { backStack.add(TaildriveBrowser) },
                        onOpenServers = { backStack.add(MusicServers) },
                    )
                }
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
                    onEditLyrics = { backStack.add(LyricsEditor(key.songId)) },
                    contentPadding = contentPadding,
                )
            }
            entry<LyricsEditor> { key ->
                LyricsEditorScreen(
                    songId = key.songId,
                    onNavigateUp = { onNavigateBack() },
                    contentPadding = contentPadding,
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
                    contentPadding = contentPadding,
                )
            }
            entry<Favourites> {
                FavouritesScreen(
                    contentPadding = contentPadding,
                    onOpenArtist = onOpenArtist,
                    onOpenAlbum = { backStack.add(AlbumDetail(it.toString())) },
                    onOpenPlaylist = { backStack.add(PlaylistDetail(it)) },
                )
            }

            entry<Albums> { key ->
                libraryPage(key) { pageModifier, pagePadding, _ ->
                    if (twoPane) {
                        AlbumsTwoPane(backStack, modifier = pageModifier, contentPadding = pagePadding)
                    } else {
                        AlbumsScreen(onOpen = onOpenAlbum, modifier = pageModifier, contentPadding = pagePadding)
                    }
                }
            }
            entry<AlbumDetail> { key ->
                AlbumDetailScreen(
                    key = key,
                    contentPadding = contentPadding,
                    onNavigateUp = { onNavigateBack() },
                    onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
                    onOpenAlbumArtist = { id, name -> backStack.add(ArtistDetail(id?.toString() ?: name, artistName = name)) },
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

            entry<Artists> { key ->
                libraryPage(key) { pageModifier, pagePadding, _ ->
                    if (twoPane) {
                        ArtistsTwoPane(backStack, modifier = pageModifier, contentPadding = pagePadding)
                    } else {
                        ArtistsScreen(onOpen = onOpenArtist, modifier = pageModifier, contentPadding = pagePadding)
                    }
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
                    onOpenArtistByName = { name -> backStack.add(ArtistDetail(artistId = "lastfm:$name", artistName = name)) },
                    onOpenOnlineSongs = { name, imageUrl -> backStack.add(ArtistOnlineSongs(name, imageUrl)) },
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
                    onOpenSongProperties = { track ->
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

            entry<PlaylistDetail> { key ->
                PlaylistPage(key, backStack, contentPadding, onNavigateUp = { onNavigateBack() })
            }
            entry<PlaylistCrossSync> { key ->
                PlaylistCrossSyncScreen(
                    key = key,
                    contentPadding = contentPadding,
                    onNavigateUp = { onNavigateBack() },
                    onConnectAccount = { backStack.add(AccountLogin(it)) },
                )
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
            entry<OnThisDay> {
                OnThisDayRoute(
                    onNavigateUp = { onNavigateBack() },
                    contentPadding = contentPadding,
                )
            }
            entry<RecentlyAdded> {
                RecentlyAddedRoute(
                    onNavigateUp = { onNavigateBack() },
                    contentPadding = contentPadding,
                )
            }
            entry<FavouritesDetail> {
                PushedFavouritesScreen(
                    onNavigateUp = { onNavigateBack() },
                    contentPadding = contentPadding,
                    onOpenAlbum = { backStack.add(AlbumDetail(it.toString())) },
                    onOpenPlaylist = { backStack.add(PlaylistDetail(it)) },
                    onOpenArtist = onOpenArtist,
                    onOpenPicker = { backStack.add(FavouritesPicker) },
                )
            }
            entry<FavouritesPicker> {
                SongPickerScreen(target = SongPickerTarget.Favourites, onNavigateUp = { onNavigateBack() })
            }
            entry<PlaylistSongPicker> { key ->
                SongPickerScreen(target = SongPickerTarget.Playlist(key.playlistId), onNavigateUp = { onNavigateBack() })
            }
            entry<OnlinePlaylistSongPicker> { key ->
                SongPickerScreen(
                    target = SongPickerTarget.OnlinePlaylist(key.remotePlaylistId, key.title),
                    onNavigateUp = { onNavigateBack() },
                )
            }
            entry<GenresDetail> {
                PushedGenresScreen(
                    onNavigateUp = { onNavigateBack() },
                    onGenreClick = { id, name -> backStack.add(GenreDetail(id, name)) },
                    contentPadding = contentPadding,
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
            entry<MusicInsight> {
                MusicInsightScreen(
                    onNavigateUp = { onNavigateBack() },
                    contentPadding = contentPadding,
                    onOpenArtist = { backStack.add(ArtistDetail(it.toString())) },
                    onOpenAlbum = { backStack.add(AlbumDetail(it.toString())) },
                    onOpenPlaylist = { backStack.add(PlaylistDetail(it)) },
                    onOpenHistory = { backStack.add(RecentlyPlayed) },
                )
            }
            entry<FolderPicker> {
                FolderPickerScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<MusicServers> {
                MusicServersScreen(onNavigateUp = { onNavigateBack() }, onOpenDownloads = onOpenDownloads)
            }
            entry<TaildriveBrowser> {
                TaildriveScreen(onNavigateUp = { onNavigateBack() }, onOpenDownloads = onOpenDownloads)
            }

            entry<Settings> {
                SettingsRoute(
                    contentPadding = contentPadding,
                    onConnectAccount = { backStack.add(AccountLogin(it)) },
                    onOpenCategory = { category, targetSettingId ->
                        backStack.add(SettingsCategoryDetail(category, targetSettingId))
                    },
                )
            }
            entry<SettingsCategoryDetail> { key ->
                SettingsRoute(
                    contentPadding = contentPadding,
                    selectedCategory = key.category,
                    selectedSettingId = key.targetSettingId,
                    onNavigateUp = { onNavigateBack() },
                    onConnectAccount = { backStack.add(AccountLogin(it)) },
                    onOpenCategory = { category, targetSettingId ->
                        backStack.add(SettingsCategoryDetail(category, targetSettingId))
                    },
                    onSelectCategory = { category, targetSettingId ->
                        if (backStack.currentTop is SettingsCategoryDetail) backStack.removeLast()
                        backStack.add(SettingsCategoryDetail(category, targetSettingId))
                    },
                )
            }
            entry<HeadGestures> { key ->
                HeadGesturesRoute(onNavigateUp = { onNavigateBack() }, targetSettingId = key.targetSettingId)
            }
            entry<RecyclingBin> {
                RecyclingBinScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<CrossSyncing> {
                CrossSyncingScreen(
                    onNavigateUp = { onNavigateBack() },
                    onOpenPlaylistSync = { backStack.add(PlaylistCrossSync(it)) },
                    onConnectAccount = { backStack.add(AccountLogin(it)) },
                )
            }
            entry<LyricsAppearance> {
                LyricsAppearanceRoute()
            }
            entry<PlayerLook> {
                var advanced by rememberSaveable { mutableStateOf(false) }
                BackHandler(enabled = advanced) { advanced = false }
                PlayerLookRoute(
                    advanced = advanced,
                    onAdvancedChange = { advanced = it },
                    onBack = { onNavigateBack() },
                    onClose = { onNavigateBack() },
                    onOpenProgressStyles = { backStack.add(ProgressBarStyles) },
                )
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
            entry<SongInfoPage> { key ->
                SongInfoRoute(
                    page = key.page,
                    onOpen = { backStack.add(SongInfoPage(it)) },
                    onOpenPlugins = { backStack.add(SettingsCategoryDetail(SettingsCategory.PLUGINS)) },
                    onOpenSong = { backStack.add(SongProperties(it)) },
                    onNavigateUp = { onNavigateBack() },
                )
            }
            entry<EqualizerSettings> {
                EqualizerRoute(onNavigateUp = { onNavigateBack() })
            }
            entry<StorageSense> {
                StorageRoute(
                    onNavigateUp = { onNavigateBack() },
                    onOpenRecyclingBin = { backStack.add(RecyclingBin) },
                )
            }
            entry<DeviceCapabilities> {
                DeviceCapabilitiesRoute(
                    onNavigateUp = { onNavigateBack() },
                    onOpenExternalAudio = { backStack.add(SettingsCategoryDetail(SettingsCategory.EXTERNAL_AUDIO, null)) },
                )
            }
            entry<ResolveProgress> {
                ResolveProgressScreen(onNavigateUp = { onNavigateBack() })
            }
            entry<CornerEditor> {
                CornerEditorScreen(onNavigateUp = { onNavigateBack() }, onOpenPlayerLook = LocalSettingsLinks.current.playerLook)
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
                    onOpenPlaylistLink = { link -> backStack.add(link.toNavKey()) },
                    trackOptionsSheet = searchTrackOptionsSheet,
                )
            }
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
                    onOpenPlaylistLink = { link -> backStack.add(link.toNavKey()) },
                    trackOptionsSheet = searchTrackOptionsSheet,
                )
            }
            entry<Comments> { key ->
                CommentsScreen(
                    modifier = Modifier.fillMaxSize(),
                    trackId = key.trackId,
                )
            }

        }.onlyWhatThisLibrarySupports(com.tanos.inami.app.LocalBackendUiPolicy.current) { onNavigateBack() }
            .clearOfBottomChrome(bottomClearance),
    )
}

private fun ((NavKey) -> NavEntry<NavKey>).onlyWhatThisLibrarySupports(
    policy: com.tanos.inami.app.BackendUiPolicy,
    onBack: () -> Unit,
): (NavKey) -> NavEntry<NavKey> =
    { key -> if (phoneSupports(key, policy)) this(key) else NavEntry(key) { NotAvailableForThisLibrary(key, policy, onBack) } }

internal fun phoneSupports(route: NavKey, policy: com.tanos.inami.app.BackendUiPolicy): Boolean =
    com.tanos.inami.app.backendSupports(route, policy)

private fun ((NavKey) -> NavEntry<NavKey>).clearOfBottomChrome(bottom: Dp): (NavKey) -> NavEntry<NavKey> =
    { key ->
        val entry = this(key)
        if (bottom.value <= 0f || key.padsItsOwnBottom()) {
            entry
        } else {
            NavEntry(key, entry.contentKey, entry.metadata) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(bottom = bottom)
                        .consumeWindowInsets(PaddingValues(bottom = bottom)),
                ) {
                    entry.Content()
                }
            }
        }
    }

@Composable
private fun PlaylistPage(
    key: PlaylistDetail,
    backStack: TopLevelBackStack,
    contentPadding: PaddingValues,
    onNavigateUp: () -> Unit,
    headerContent: (@Composable (enabled: Boolean) -> Unit)? = null,
) {
    PlaylistDetailScreen(
        key = key,
        contentPadding = contentPadding,
        onNavigateUp = onNavigateUp,
        headerContent = headerContent,
        onOpenArtist = { id -> backStack.add(ArtistDetail(id.toString())) },
        onOpenAlbum = { id -> backStack.add(AlbumDetail(id.toString())) },
        onOpenOnlineArtist = { name -> backStack.add(ArtistOnlineSongs(name)) },
        onOpenSongProperties = { id -> backStack.add(SongProperties(id)) },
        onOpenCrossSync = { id -> backStack.add(PlaylistCrossSync(id)) },
        onOpenSongPicker = { backStack.add(PlaylistSongPicker(key.id)) },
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

@Composable
private fun OnlinePlaylistPage(
    key: OnlinePlaylistDetail,
    backStack: TopLevelBackStack,
    contentPadding: PaddingValues,
    onNavigateUp: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onKeptInSync: (Long) -> Unit = onOpenPlaylist,
    headerContent: (@Composable (enabled: Boolean) -> Unit)? = null,
) {
    com.tanos.inami.feature.library.playlist.OnlinePlaylistScreen(
        playlistId = key.playlistId,
        title = key.title,
        thumbnailUrl = key.thumbnailUrl,
        onNavigateUp = onNavigateUp,
        onOpenPlaylist = onOpenPlaylist,
        onKeptInSync = onKeptInSync,
        headerContent = headerContent,
        contentPadding = contentPadding,
        onOpenCrossSync = { id -> backStack.add(PlaylistCrossSync(id)) },
        onOpenSongPicker = { backStack.add(OnlinePlaylistSongPicker(key.playlistId, key.title)) },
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

private fun NavKey.padsItsOwnBottom(): Boolean = when (this) {
    Home, Library, Tracks, Albums, Artists, Playlists, Folders, Genres, Favourites, Settings, NotificationStyle,
    is AccountLogin, MostPlayed, MusicInsight, RecentlyPlayed, RecentlyAdded, OnThisDay, FavouritesDetail, GenresDetail,
    is SettingsCategoryDetail, is AlbumDetail, is ArtistDetail, is ArtistOnlineSongs, is ArtistLocalSongs,
    is PlaylistDetail, is PlaylistCrossSync, is OnlinePlaylistDetail, LikedSongs, is SpotifyPlaylistOpen, is GenreDetail, is SongProperties,
    is OnlineSongProperties, is LyricsEditor,
    -> true
    else -> false
}

@Composable
private fun NotAvailableForThisLibrary(route: NavKey, policy: com.tanos.inami.app.BackendUiPolicy, onBack: () -> Unit) {
    val unshared = when (route) {
        MostPlayed, RecentlyPlayed -> !policy.capabilities.history || !policy.capabilities.libraryBrowsing
        Playlists, is PlaylistDetail -> !policy.capabilities.playlistBrowsing
        Lyrics -> !policy.capabilities.lyrics
        else -> !policy.capabilities.libraryBrowsing
    }
    com.tanos.inami.designsystem.component.InamiEmptyState(
        message = if (unshared) "Not shared by this device" else "Only for this phone's library",
        hint = if (unshared) {
            "Ask for more access on the other device in Remote › Share this device."
        } else {
            "Switch back to this phone in the device picker to use it."
        },
        icon = if (unshared) androidx.compose.material.icons.Icons.Outlined.Lock else androidx.compose.material.icons.Icons.Outlined.PhoneAndroid,
        actionLabel = "Go back",
        onAction = onBack,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun AlbumsTwoPane(backStack: TopLevelBackStack, modifier: Modifier, contentPadding: PaddingValues) {
    var selected by remember { mutableStateOf<AlbumDetail?>(null) }
    Row(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(0.4f).fillMaxSize()) {
            AlbumsScreen(onOpen = { selected = it }, contentPadding = contentPadding)
        }
        Box(modifier = Modifier.weight(0.6f).fillMaxSize()) {
            val current = selected
            if (current == null) DetailPlaceholder() else AlbumDetailScreen(
                current,
                contentPadding = contentPadding,
                onOpenProperties = { backStack.add(SongProperties(it)) },
                onOpenOnlineProperties = { backStack.add(it.onlineProperties()) },
            )
        }
    }
}

@Composable
private fun ArtistsTwoPane(backStack: TopLevelBackStack, modifier: Modifier, contentPadding: PaddingValues) {
    var selected by remember { mutableStateOf<ArtistDetail?>(null) }
    Row(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(0.4f).fillMaxSize()) {
            ArtistsScreen(onOpen = { selected = it }, contentPadding = contentPadding)
        }
        Box(modifier = Modifier.weight(0.6f).fillMaxSize()) {
            val current = selected
            if (current == null) DetailPlaceholder() else ArtistDetailScreen(
                current,
                contentPadding = contentPadding,
                onOpenProperties = { backStack.add(SongProperties(it)) },
                onOpenOnlineSongProperties = { backStack.add(it.onlineProperties()) },
            )
        }
    }
}
