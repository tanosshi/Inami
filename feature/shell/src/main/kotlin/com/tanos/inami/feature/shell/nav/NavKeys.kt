package com.tanos.inami.feature.shell.nav

import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.settings.SettingsCategory
import com.tanos.inami.feature.shell.settings.songinfo.SongInfoDestination
import com.tanos.inami.model.LibraryTab
import com.tanos.inami.model.OnlineService
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import kotlinx.serialization.Serializable

@Serializable
data object Home : NavKey

@Serializable
data object Library : NavKey

@Serializable
data object Tracks : NavKey

@Serializable
data object Albums : NavKey

@Serializable
data object Artists : NavKey

@Serializable
data object Playlists : NavKey

@Serializable
data object Folders : NavKey

@Serializable
data object Genres : NavKey

@Serializable
data object Favourites : NavKey

@Serializable
data object Settings : NavKey

@Serializable
data class SettingsCategoryDetail(
    val category: SettingsCategory,
    val targetSettingId: String? = null,
) : NavKey

@Serializable
data class HeadGestures(val targetSettingId: String? = null) : NavKey

@Serializable
data object PlayerLook : NavKey

@Serializable
data object LyricsAppearance : NavKey

@Serializable
data object NotificationStyle : NavKey

@Serializable
data object ProgressBarStyles : NavKey

@Serializable
data object Downloads : NavKey

@Serializable
data object Search : NavKey

@Serializable
data class AlbumDetail(val albumId: String) : NavKey

@Serializable
data class ArtistDetail(
    val artistId: String,
    val artistName: String? = null,
    val imageUrl: String? = null,
) : NavKey

@Serializable
data class ArtistOnlineSongs(
    val artistName: String,
    val imageUrl: String? = null,
) : NavKey

@Serializable
data class ArtistLocalSongs(
    val artistId: Long,
    val artistName: String,
) : NavKey

@Serializable
data class PlaylistDetail(val id: Long) : NavKey

@Serializable
data class PlaylistCrossSync(val id: Long) : NavKey

/** The liked songs of all connected accounts. */
@Serializable
data object LikedSongs : NavKey

@Serializable
data object BulkPlaylistImport : NavKey

@Serializable
data class AccountLogin(val service: OnlineService) : NavKey

@Serializable
data class SpotifyPlaylistOpen(
    val playlistId: String,
    val title: String,
    val thumbnailUrl: String? = null,
) : NavKey

@Serializable
data class OnlinePlaylistDetail(
    val playlistId: String,
    val title: String,
    val thumbnailUrl: String? = null,
    val trackCount: Int? = null,
) : NavKey

@Serializable
data class GenreDetail(val genreId: Long, val genreName: String) : NavKey

@Serializable
data object MetadataInspector : NavKey

@Serializable
data class SongInfoPage(val page: SongInfoDestination) : NavKey

@Serializable
data object EqualizerSettings : NavKey

@Serializable
data object StorageSense : NavKey

@Serializable
data object DeviceCapabilities : NavKey

@Serializable
data object RecyclingBin : NavKey

@Serializable
data object CrossSyncing : NavKey

@Serializable
data class SmartPlaylistEditor(val id: Long? = null) : NavKey

@Serializable
data class SongProperties(val songId: Long) : NavKey

@Serializable
data class LyricsEditor(val songId: Long) : NavKey

@Serializable
data class OnlineSongProperties(
    val title: String,
    val artist: String? = null,
    val artworkUrl: String? = null,
    val sourceUrl: String,
    val durationMs: Long = 0L,
) : NavKey

internal fun RemoteTrack.onlineProperties() = OnlineSongProperties(title, artist, thumbnailUrl, sourceUrl, durationMs)

/** The page of a song that is only online; the caller knows it has a link. */
internal fun Song.onlineProperties() = OnlineSongProperties(
    title = title,
    artist = artist.takeIf(String::isNotBlank),
    artworkUrl = artworkUri,
    sourceUrl = streamSourceUrl.orEmpty(),
    durationMs = durationMs,
)

@Serializable
data object MostPlayed : NavKey

@Serializable
data object MusicInsight : NavKey

@Serializable
data object RecentlyPlayed : NavKey

@Serializable
data object RecentlyAdded : NavKey

@Serializable
data object OnThisDay : NavKey

@Serializable
data object FavouritesDetail : NavKey

@Serializable
data object FavouritesPicker : NavKey

@Serializable
data class PlaylistSongPicker(val playlistId: Long) : NavKey

@Serializable
data class OnlinePlaylistSongPicker(val remotePlaylistId: String, val title: String) : NavKey

@Serializable
data object GenresDetail : NavKey

@Serializable
data object FolderPicker : NavKey

@Serializable
data object TaildriveBrowser : NavKey

@Serializable
data object MusicServers : NavKey

@Serializable
data object Lyrics : NavKey

@Serializable
data object Streaming : NavKey

@Serializable
data class Comments(val trackId: Long? = null) : NavKey

@Serializable
data object ResolveProgress : NavKey

@Serializable
data object TranslationProgress : NavKey

@Serializable
data object CornerEditor : NavKey

fun LibraryTab.toNavKey(): NavKey = when (this) {
    LibraryTab.HOME -> Home
    LibraryTab.LIBRARY -> Library
    LibraryTab.TRACKS -> Tracks
    LibraryTab.ALBUMS -> Albums
    LibraryTab.ARTISTS -> Artists
    LibraryTab.PLAYLISTS -> Playlists
    LibraryTab.FOLDERS -> Folders
    LibraryTab.GENRES -> Genres
    LibraryTab.FAVOURITES -> Favourites
}

fun topNavRoutes(tabs: List<LibraryTab>): List<NavKey> =
    tabs.map(LibraryTab::toNavKey)

val TOP_NAV_ROUTES: List<NavKey> = listOf(Tracks, Albums, Artists, Playlists)
