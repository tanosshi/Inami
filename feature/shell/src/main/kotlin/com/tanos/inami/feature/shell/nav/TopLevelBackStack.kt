package com.tanos.inami.feature.shell.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey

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

    val currentTabDepth: Int
        get() = stacks[topLevelRoute]?.size ?: 1

    /** The screen currently visible on the active tab's stack. */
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
        stacks.getOrPut(topLevelRoute) { mutableStateListOf(topLevelRoute) }.add(key)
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
                    @Suppress("UNCHECKED_CAST")
                    val parts = saved as List<Any>
                    val currentId = parts[0] as String
                    val order = (parts[1] as List<String>).mapNotNull(keyResolver)
                    val stacks = (parts[2] as Map<String, List<String>>)
                        .mapNotNull { (k, v) ->
                            val route = keyResolver(k) ?: return@mapNotNull null
                            route to v.mapNotNull(keyResolver)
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
    Tracks -> "tracks"
    Albums -> "albums"
    Artists -> "artists"
    Playlists -> "playlists"
    BulkPlaylistImport -> "bulkPlaylistImport"
    Folders -> "folders"
    Genres -> "genres"
    Favourites -> "favourites"
    Profile -> "profile"
    ProfileFull -> "profileFull"
    Settings -> "settings"
    Search -> "search"
    Help -> "help"
    is AlbumDetail -> "album:${key.albumId}"
    is ArtistDetail -> "artist:${key.artistId}"
    is ArtistOnlineSongs -> "artistOnline:${android.net.Uri.encode(key.artistName)}"
    is PlaylistDetail -> "playlist:${key.id}"
    is OnlinePlaylistDetail -> "ytmPlaylist:${android.net.Uri.encode(key.playlistId)}|" +
        "${android.net.Uri.encode(key.title)}|${android.net.Uri.encode(key.thumbnailUrl ?: "")}|${key.trackCount ?: ""}"
    is SongProperties -> "songProps:${key.songId}"
    is GenreDetail -> "genre:${key.genreId}:${android.net.Uri.encode(key.genreName)}"
    PlayerPresets -> "playerPresets"
    PlayerLook -> "playerLook"
    NotificationStyle -> "notificationStyle"
    ProgressBarStyles -> "progressStyles"
    Downloads -> "downloads"
    is TagEditor -> "tagEditor:${key.songId}"
    is SmartPlaylistEditor -> "smartEditor:${key.id ?: ""}"
    MostPlayed -> "mostPlayed"
    FolderPicker -> "folderPicker"
    MetadataInspector -> "metaInspector"
    MetadataEnricherSettings -> "metadataEnricherSettings"
    else -> key.toString()
}

fun resolveKey(id: String): NavKey? = when {
    id == "home" -> Home
    id == "tracks" -> Tracks
    id == "albums" -> Albums
    id == "artists" -> Artists
    id == "playlists" -> Playlists
    id == "bulkPlaylistImport" -> BulkPlaylistImport
    id == "folders" -> Folders
    id == "genres" -> Genres
    id == "favourites" -> Favourites
    id == "profile" -> Profile
    id == "profileFull" -> ProfileFull
    id == "settings" -> Settings
    id == "search" -> Search
    id == "help" -> Help
    id.startsWith("album:") -> AlbumDetail(id.removePrefix("album:"))
    id.startsWith("artist:") -> ArtistDetail(id.removePrefix("artist:"))
    id.startsWith("artistOnline:") -> ArtistOnlineSongs(android.net.Uri.decode(id.removePrefix("artistOnline:")))
    id.startsWith("playlist:") -> id.removePrefix("playlist:").toLongOrNull()?.let(::PlaylistDetail)
    id.startsWith("ytmPlaylist:") -> {
        val parts = id.removePrefix("ytmPlaylist:").split("|")
        if (parts.size >= 2) {
            OnlinePlaylistDetail(
                playlistId = android.net.Uri.decode(parts[0]),
                title = android.net.Uri.decode(parts[1]),
                thumbnailUrl = parts.getOrNull(2)?.takeIf { it.isNotEmpty() }?.let(android.net.Uri::decode),
                trackCount = parts.getOrNull(3)?.toIntOrNull(),
            )
        } else {
            null
        }
    }
    id.startsWith("songProps:") -> id.removePrefix("songProps:").toLongOrNull()?.let(::SongProperties)
    id.startsWith("genre:") -> {
        val rest = id.removePrefix("genre:")
        val sep = rest.indexOf(':')
        if (sep > 0) {
            rest.substring(0, sep).toLongOrNull()?.let { gid ->
                GenreDetail(gid, android.net.Uri.decode(rest.substring(sep + 1)))
            }
        } else {
            null
        }
    }
    id == "playerPresets" -> PlayerPresets
    id == "playerLook" -> PlayerLook
    id == "notificationStyle" -> NotificationStyle
    id == "progressStyles" -> ProgressBarStyles
    id == "downloads" -> Downloads
    id.startsWith("tagEditor:") -> id.removePrefix("tagEditor:").toLongOrNull()?.let(::TagEditor)
    id.startsWith("smartEditor:") ->
        SmartPlaylistEditor(id.removePrefix("smartEditor:").toLongOrNull())
    id == "mostPlayed" -> MostPlayed
    id == "folderPicker" -> FolderPicker
    id == "metaInspector" -> MetadataInspector
    id == "metadataEnricherSettings" -> MetadataEnricherSettings
    else -> null
}

@Composable
fun rememberTopLevelBackStack(startRoute: NavKey): TopLevelBackStack =
    rememberSaveable(saver = TopLevelBackStack.saver(startRoute, ::resolveKey)) {
        TopLevelBackStack(startRoute)
    }
