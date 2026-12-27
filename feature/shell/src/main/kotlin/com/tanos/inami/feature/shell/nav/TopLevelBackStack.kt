package com.tanos.inami.feature.shell.nav

import com.tanos.inami.feature.shell.settings.songinfo.SongInfoDestination
import com.tanos.inami.model.OnlineService
import com.tanos.inami.provider.ui.HigherQualitySongs
import com.tanos.inami.provider.ui.PeerMessages
import com.tanos.inami.provider.ui.PeerRoom
import com.tanos.inami.provider.ui.PeerSharedSongs
import com.tanos.inami.provider.ui.PeerSharing
import com.tanos.inami.provider.ui.PeerThread
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.settings.SettingsCategory

class TopLevelBackStack(
    startRoute: NavKey,
    initialTopLevelOrder: List<NavKey> = listOf(startRoute),
    initialStacks: Map<NavKey, List<NavKey>> = mapOf(startRoute to listOf(startRoute)),
) {
    private val stacks: MutableMap<NavKey, SnapshotStateList<NavKey>> =
        linkedMapOf<NavKey, SnapshotStateList<NavKey>>().apply {
            initialStacks.forEach { (route, keys) -> put(route, mutableStateListOf(*keys.toTypedArray())) }
        }

    private val topLevelOrder: SnapshotStateList<NavKey> =
        mutableStateListOf(*initialTopLevelOrder.toTypedArray())

    var topLevelRoute: NavKey by mutableStateOf(startRoute)
        private set

    val entries: List<NavKey>
        get() = topLevelOrder.flatMap { route -> stacks[route].orEmpty() }

    val detailEntries: List<NavKey>
        get() = stacks[topLevelRoute]?.drop(1).orEmpty()

    val currentTabDepth: Int
        get() = stacks[topLevelRoute]?.size ?: 1

    val currentTop: NavKey?
        get() = stacks[topLevelRoute]?.lastOrNull()

    fun switchTo(route: NavKey) {
        if (stacks[route] == null) {
            stacks[route] = mutableStateListOf(route)
        }
        if (route !in topLevelOrder) {
            topLevelOrder.add(route)
        } else {
            topLevelOrder.remove(route)
            topLevelOrder.add(route)
        }
        topLevelRoute = route
    }

    fun add(key: NavKey) {
        val current = stacks.getOrPut(topLevelRoute) { mutableStateListOf(topLevelRoute) }
        if (current.lastOrNull() != key) current.add(key)
    }

    var backInterceptor: (() -> Boolean)? = null

    var interceptsBack: () -> Boolean = { false }

    fun navigateBack() {
        if (backInterceptor?.invoke() == true) return
        removeLast()
    }

    fun removeLast() {
        val current = stacks[topLevelRoute] ?: return
        if (current.size > 1) {
            current.removeAt(current.lastIndex)
            return
        }
        if (topLevelOrder.size > 1) {
            topLevelOrder.remove(topLevelRoute)
            stacks.remove(topLevelRoute)
            topLevelRoute = topLevelOrder.last()
        }
    }

    fun removeFromCurrentTab(key: NavKey) {
        val current = stacks[topLevelRoute] ?: return
        val index = current.lastIndexOf(key)
        if (index > 0) current.removeAt(index)
    }

    fun contains(key: NavKey): Boolean = stacks.values.any { key in it }

    fun remove(key: NavKey) {
        stacks.values.forEach { stack ->
            if (stack.size > 1) stack.remove(key)
        }
    }

    internal fun snapshotStacks(): Map<NavKey, List<NavKey>> =
        stacks.mapValues { (_, v) -> v.toList() }

    internal fun snapshotOrder(): List<NavKey> = topLevelOrder.toList()

    companion object {
        fun saver(startRoute: NavKey, keyResolver: (String) -> NavKey?): Saver<TopLevelBackStack, Any> =
            Saver(
                save = { holder ->
                    val order = holder.snapshotOrder().map { keyId(it) }
                    val stacks = holder.snapshotStacks().mapKeys { keyId(it.key) }
                        .mapValues { entry -> entry.value.map { keyId(it) } }
                    listOf(keyId(holder.topLevelRoute), order, stacks)
                },
                restore = { saved ->
                    val parts = saved as List<*>
                    val currentId = parts[0] as String
                    val order = (parts[1] as List<*>).mapNotNull { keyResolver(it as String) }
                    val stacks = (parts[2] as Map<*, *>)
                        .mapNotNull { (k, v) ->
                            val route = keyResolver(k as String) ?: return@mapNotNull null
                            route to (v as List<*>).mapNotNull { keyResolver(it as String) }
                        }
                        .toMap()
                    TopLevelBackStack(
                        startRoute = keyResolver(currentId) ?: startRoute,
                        initialTopLevelOrder = order.ifEmpty { listOf(startRoute) },
                        initialStacks = stacks.ifEmpty { mapOf(startRoute to listOf(startRoute)) },
                    )
                },
            )
    }
}

fun keyId(key: NavKey): String = when (key) {
    Home -> "home"
    Library -> "library"
    Tracks -> "tracks"
    Albums -> "albums"
    Artists -> "artists"
    Playlists -> "playlists"
    Folders -> "folders"
    Genres -> "genres"
    Favourites -> "favourites"
    Settings -> "settings"
    PlayerLook -> "playerLook"
    LyricsAppearance -> "lyricsAppearance"
    NotificationStyle -> "notificationStyle"
    ProgressBarStyles -> "progressStyles"
    is HeadGestures -> "headGestures:${encodeRoutePart(key.targetSettingId.orEmpty())}"
    is SettingsCategoryDetail -> "settingsCategory:${key.category.name}|${encodeRoutePart(key.targetSettingId.orEmpty())}"
    Downloads -> "downloads"
    Search -> "search"
    Help -> "help"
    is AlbumDetail -> "album:${encodeRoutePart(key.albumId)}"
    is ArtistDetail -> listOf(key.artistId, key.artistName.orEmpty(), key.imageUrl.orEmpty())
        .joinToString("|") { encodeRoutePart(it) }
        .let { "artist:$it" }
    is ArtistOnlineSongs -> listOf(key.artistName, key.imageUrl.orEmpty())
        .joinToString("|") { encodeRoutePart(it) }
        .let { "artistOnline:$it" }
    is ArtistLocalSongs -> "artistLocal:${key.artistId}|${encodeRoutePart(key.artistName)}"
    is PlaylistDetail -> "playlist:${key.id}"
    is PlaylistSongPicker -> "playlistPicker:${key.playlistId}"
    is OnlinePlaylistSongPicker -> listOf(key.remotePlaylistId, key.title)
        .joinToString("|") { encodeRoutePart(it) }
        .let { "ytmPlaylistPicker:$it" }
    is PlaylistCrossSync -> "playlistCrossSync:${key.id}"
    BulkPlaylistImport -> "bulkPlaylistImport"
    LikedSongs -> "likedSongs"
    is AccountLogin -> "accountLogin:${key.service.name}"
    is OnlinePlaylistDetail -> listOf(
        key.playlistId,
        key.title,
        key.thumbnailUrl.orEmpty(),
        key.trackCount?.toString().orEmpty(),
    ).joinToString("|") { encodeRoutePart(it) }.let { "ytmPlaylist:$it" }
    is SpotifyPlaylistOpen -> listOf(key.playlistId, key.title, key.thumbnailUrl.orEmpty())
        .joinToString("|") { encodeRoutePart(it) }
        .let { "spotifyPlaylist:$it" }
    is GenreDetail -> "genre:${key.genreId}:${encodeRoutePart(key.genreName)}"
    is TagEditor -> "tagEditor:${key.songId}"
    MetadataInspector -> "metaInspector"
    is SongInfoPage -> "songInfo:${key.page.name}"
    EqualizerSettings -> "equalizerSettings"
    StorageSense -> "storageSense"
    DeviceCapabilities -> "deviceCapabilities"
    RecyclingBin -> "recyclingBin"
    CrossSyncing -> "crossSyncing"
    is SmartPlaylistEditor -> "smartEditor:${key.id ?: ""}"
    is SongProperties -> "songProps:${key.songId}"
    is LyricsEditor -> "lyricsEditor:${key.songId}"
    is OnlineSongProperties -> listOf(
        key.title,
        key.artist.orEmpty(),
        key.artworkUrl.orEmpty(),
        key.sourceUrl,
        key.durationMs.toString(),
    ).joinToString("|") { encodeRoutePart(it) }.let { "onlineSongProps:$it" }
    MostPlayed -> "mostPlayed"
    MusicInsight -> "musicInsight"
    RecentlyPlayed -> "recentlyPlayed"
    RecentlyAdded -> "recentlyAdded"
    OnThisDay -> "onThisDay"
    FavouritesDetail -> "favouritesDetail"
    FavouritesPicker -> "favouritesPicker"
    GenresDetail -> "genresDetail"
    FolderPicker -> "folderPicker"
    TaildriveBrowser -> "taildrive"
    MusicServers -> "musicServers"
    Lyrics -> "lyrics"
    Streaming -> "streaming"
    is Comments -> "comments:${key.trackId ?: ""}"
    HigherQualitySongs -> "higherQualitySongs"
    PeerMessages -> "peerMessages"
    PeerSharing -> "peerSharing"
    PeerSharedSongs -> "peerSharedSongs"
    is PeerThread -> "peerThread:${encodeRoutePart(key.peer)}"
    is PeerRoom -> "peerRoom:${encodeRoutePart(key.room)}"
    ResolveProgress -> "resolveProgress"
    TranslationProgress -> "translationProgress"
    CornerEditor -> "cornerEditor"
    else -> error("Unsupported navigation key: ${key::class.qualifiedName}")
}

fun resolveKey(id: String): NavKey? = when {
    id == "home" -> Home
    id == "library" -> Library
    id == "tracks" -> Tracks
    id == "albums" -> Albums
    id == "artists" -> Artists
    id == "playlists" -> Playlists
    id == "folders" -> Folders
    id == "genres" -> Genres
    id == "favourites" -> Favourites
    id == "settings" -> Settings
    id == "playerPresets" -> PlayerLook
    id == "playerLook" -> PlayerLook
    id == "lyricsAppearance" -> LyricsAppearance
    id == "notificationStyle" -> NotificationStyle
    id == "progressStyles" -> ProgressBarStyles
    id.startsWith("headGestures:") -> HeadGestures(decodeOptionalRoutePart(id.removePrefix("headGestures:")))
    id.startsWith("settingsCategory:") -> id.removePrefix("settingsCategory:").split('|').let { parts ->
        SettingsCategory.fromName(parts[0])?.let { category ->
            SettingsCategoryDetail(category, decodeOptionalRoutePart(parts.getOrNull(1)))
        }
    }
    id == "downloads" -> Downloads
    id == "search" -> Search
    id == "help" -> Help
    id.startsWith("album:") -> AlbumDetail(decodeRoutePart(id.removePrefix("album:")))
    id.startsWith("artist:") -> id.removePrefix("artist:").split('|').let { parts ->
        ArtistDetail(
            artistId = decodeRoutePart(parts[0]),
            artistName = decodeOptionalRoutePart(parts.getOrNull(1)),
            imageUrl = decodeOptionalRoutePart(parts.getOrNull(2)),
        )
    }
    id.startsWith("artistOnline:") -> id.removePrefix("artistOnline:").split('|').let { parts ->
        ArtistOnlineSongs(
            artistName = decodeRoutePart(parts[0]),
            imageUrl = decodeOptionalRoutePart(parts.getOrNull(1)),
        )
    }
    id.startsWith("artistLocal:") -> id.removePrefix("artistLocal:").split('|', limit = 2).let { parts ->
        parts.firstOrNull()?.toLongOrNull()?.let { artistId ->
            ArtistLocalSongs(artistId, decodeRoutePart(parts.getOrElse(1) { "" }))
        }
    }
    id.startsWith("playlist:") -> id.removePrefix("playlist:").toLongOrNull()?.let(::PlaylistDetail)
    id.startsWith("playlistPicker:") -> id.removePrefix("playlistPicker:").toLongOrNull()?.let(::PlaylistSongPicker)
    id.startsWith("ytmPlaylistPicker:") -> id.removePrefix("ytmPlaylistPicker:").split('|').let { parts ->
        if (parts.size >= 2) OnlinePlaylistSongPicker(decodeRoutePart(parts[0]), decodeRoutePart(parts[1])) else null
    }
    id.startsWith("playlistCrossSync:") ->
        id.removePrefix("playlistCrossSync:").toLongOrNull()?.let(::PlaylistCrossSync)
    id == "bulkPlaylistImport" -> BulkPlaylistImport
    id == "likedSongs" -> LikedSongs
    id == "youtubeLogin" -> AccountLogin(OnlineService.YOUTUBE_MUSIC)
    id.startsWith("accountLogin:") ->
        OnlineService.entries.firstOrNull { it.name == id.removePrefix("accountLogin:") }?.let(::AccountLogin)
    id.startsWith("ytmPlaylist:") -> id.removePrefix("ytmPlaylist:").split('|').let { parts ->
        if (parts.size >= 2) {
            OnlinePlaylistDetail(
                playlistId = decodeRoutePart(parts[0]),
                title = decodeRoutePart(parts[1]),
                thumbnailUrl = decodeOptionalRoutePart(parts.getOrNull(2)),
                trackCount = decodeOptionalRoutePart(parts.getOrNull(3))?.toIntOrNull(),
            )
        } else {
            null
        }
    }
    id.startsWith("spotifyPlaylist:") -> id.removePrefix("spotifyPlaylist:").split('|').let { parts ->
        if (parts.size >= 2) {
            SpotifyPlaylistOpen(
                playlistId = decodeRoutePart(parts[0]),
                title = decodeRoutePart(parts[1]),
                thumbnailUrl = decodeOptionalRoutePart(parts.getOrNull(2)),
            )
        } else {
            null
        }
    }
    id.startsWith("genre:") -> id.removePrefix("genre:").split(':', limit = 2).let { parts ->
        parts.firstOrNull()?.toLongOrNull()?.let { genreId ->
            GenreDetail(genreId, decodeRoutePart(parts.getOrElse(1) { "" }))
        }
    }
    id.startsWith("tagEditor:") -> id.removePrefix("tagEditor:").toLongOrNull()?.let(::TagEditor)
    id == "metaInspector" -> MetadataInspector
    id.startsWith("songInfo:") -> id.removePrefix("songInfo:").let { name ->
        SongInfoDestination.entries.firstOrNull { it.name == name }?.let(::SongInfoPage)
    }
    // Pages of earlier versions that are part of Song info now.
    id == "metadataEnricherSettings" || id == "enrichmentProgress" -> SettingsCategoryDetail(SettingsCategory.METADATA)
    id == "equalizerSettings" -> EqualizerSettings
    id == "storageSense" -> StorageSense
    id == "deviceCapabilities" -> DeviceCapabilities
    id == "recyclingBin" -> RecyclingBin
    id == "crossSyncing" -> CrossSyncing
    id.startsWith("smartEditor:") -> SmartPlaylistEditor(id.removePrefix("smartEditor:").toLongOrNull())
    id.startsWith("songProps:") -> id.removePrefix("songProps:").toLongOrNull()?.let(::SongProperties)
    id.startsWith("lyricsEditor:") -> id.removePrefix("lyricsEditor:").toLongOrNull()?.let(::LyricsEditor)
    id.startsWith("onlineSongProps:") -> id.removePrefix("onlineSongProps:").split('|').let { parts ->
        if (parts.size >= 5) {
            OnlineSongProperties(
                title = decodeRoutePart(parts[0]),
                artist = decodeOptionalRoutePart(parts[1]),
                artworkUrl = decodeOptionalRoutePart(parts[2]),
                sourceUrl = decodeRoutePart(parts[3]),
                durationMs = decodeRoutePart(parts[4]).toLongOrNull() ?: 0L,
            )
        } else {
            null
        }
    }
    id == "mostPlayed" -> MostPlayed
    id == "musicInsight" -> MusicInsight
    id == "recentlyPlayed" -> RecentlyPlayed
    id == "recentlyAdded" -> RecentlyAdded
    id == "onThisDay" -> OnThisDay
    id == "favouritesDetail" -> FavouritesDetail
    id == "favouritesPicker" -> FavouritesPicker
    id == "genresDetail" -> GenresDetail
    id == "folderPicker" -> FolderPicker
    id == "taildrive" -> TaildriveBrowser
    id == "musicServers" -> MusicServers
    id == "lyrics" -> Lyrics
    id == "streaming" -> Streaming
    id.startsWith("comments:") -> Comments(id.removePrefix("comments:").toLongOrNull())
    id == "higherQualitySongs" -> HigherQualitySongs
    id == "peerMessages" -> PeerMessages
    id == "peerSharing" -> PeerSharing
    id == "peerSharedSongs" -> PeerSharedSongs
    id.startsWith("peerThread:") -> PeerThread(decodeRoutePart(id.removePrefix("peerThread:")))
    id.startsWith("peerRoom:") -> PeerRoom(decodeRoutePart(id.removePrefix("peerRoom:")))
    id == "resolveProgress" -> ResolveProgress
    id == "translationProgress" -> TranslationProgress
    id == "cornerEditor" -> CornerEditor
    else -> null
}

private fun encodeRoutePart(value: String): String =
    java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

private fun decodeRoutePart(value: String): String =
    java.net.URLDecoder.decode(value, Charsets.UTF_8.name())

private fun decodeOptionalRoutePart(value: String?): String? =
    value?.takeIf { it.isNotEmpty() }?.let(::decodeRoutePart)

@Composable
fun rememberTopLevelBackStack(startRoute: NavKey): TopLevelBackStack =
    rememberSaveable(saver = TopLevelBackStack.saver(startRoute, ::resolveKey)) {
        TopLevelBackStack(startRoute)
    }
