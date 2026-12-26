package com.tanos.inami.feature.library.servers

import androidx.compose.runtime.Immutable
import com.tanos.inami.data.MusicServerFailure
import com.tanos.inami.model.MusicServer
import com.tanos.inami.model.ServerAlbum
import com.tanos.inami.model.ServerAlbumOrder
import com.tanos.inami.model.ServerArtist
import com.tanos.inami.model.ServerPlaylist
import com.tanos.inami.model.ServerSearchResult
import com.tanos.inami.model.ServerSong

enum class ServerTab(val label: String) { ALBUMS("Albums"), ARTISTS("Artists"), PLAYLISTS("Playlists"), SONGS("Songs") }

/** Where the page is: all servers, one server, or something on it. */
@Immutable
sealed interface ServerPlace {
    data object AllServers : ServerPlace

    data class Home(val serverId: String) : ServerPlace

    data class Detail(
        val serverId: String,
        val kind: Kind,
        val id: String,
        val title: String,
        val subtitle: String,
        val coverUri: String?,
    ) : ServerPlace {
        val listKey: ServerListKey get() = ServerListKey.Inside(serverId, kind, id, title)

        enum class Kind { ALBUM, ARTIST, PLAYLIST }
    }

    fun encode(): String = when (this) {
        AllServers -> ""
        is Home -> serverId
        is Detail -> listOf(serverId, kind.name, id, title, subtitle, coverUri.orEmpty()).joinToString(SEPARATOR)
    }

    companion object {
        private const val SEPARATOR = "\u001F"

        fun decode(value: String): ServerPlace {
            if (value.isEmpty()) return AllServers
            val parts = value.split(SEPARATOR)
            if (parts.size != 6) return Home(parts.first())
            return Detail(parts[0], Detail.Kind.valueOf(parts[1]), parts[2], parts[3], parts[4], parts[5].ifEmpty { null })
        }
    }
}

val ServerPlace.server: String?
    get() = when (this) {
        ServerPlace.AllServers -> null
        is ServerPlace.Home -> serverId
        is ServerPlace.Detail -> serverId
    }

/** One list a server can be asked for. */
sealed interface ServerListKey {
    val serverId: String

    data class Albums(override val serverId: String, val order: ServerAlbumOrder) : ServerListKey
    data class Artists(override val serverId: String) : ServerListKey
    data class Playlists(override val serverId: String) : ServerListKey
    data class Songs(override val serverId: String) : ServerListKey
    data class Inside(override val serverId: String, val kind: ServerPlace.Detail.Kind, val id: String, val title: String) : ServerListKey
}

@Immutable
sealed interface ServerEntry {
    val key: String

    data class Album(val album: ServerAlbum) : ServerEntry {
        override val key get() = "album:${album.id}"
    }

    data class Artist(val artist: ServerArtist) : ServerEntry {
        override val key get() = "artist:${artist.id}"
    }

    data class Playlist(val playlist: ServerPlaylist) : ServerEntry {
        override val key get() = "playlist:${playlist.id}"
    }

    /** [position] tells apart a song that is in a playlist twice. */
    data class Song(val song: ServerSong, val position: Int = 0) : ServerEntry {
        override val key get() = "song:$position:${song.id}"
    }
}

@Immutable
data class ServerProblem(val message: String, val failure: MusicServerFailure?)

@Immutable
data class ServerListState(
    val entries: List<ServerEntry> = emptyList(),
    val nextOffset: Int? = null,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val problem: ServerProblem? = null,
) {
    val songs: List<ServerSong> get() = entries.mapNotNull { (it as? ServerEntry.Song)?.song }
}

@Immutable
sealed interface ServerSearch {
    data object Off : ServerSearch

    data object Loading : ServerSearch

    data class Results(val result: ServerSearchResult) : ServerSearch

    data class Failed(val problem: ServerProblem) : ServerSearch
}

/** The sign-in sheet; [server] is set when a server that is already here gets a new address or password. */
@Immutable
data class ServerSignIn(
    val server: MusicServer? = null,
    val busy: Boolean = false,
    val problem: ServerProblem? = null,
) {
    /** The password has not been sent yet: the server has no encryption, and the user decides. */
    val needsConsent: Boolean get() = problem?.failure == MusicServerFailure.NOT_ENCRYPTED
}

@Immutable
data class MusicServersUiState(
    /** Null until the saved servers have been read. */
    val servers: List<MusicServer>? = null,
    val place: ServerPlace = ServerPlace.AllServers,
    val canGoBack: Boolean = false,
    val tab: ServerTab = ServerTab.ALBUMS,
    val albumOrder: ServerAlbumOrder = ServerAlbumOrder.NEWEST,
    val listKey: ServerListKey? = null,
    val lists: Map<ServerListKey, ServerListState> = emptyMap(),
    val query: String = "",
    val search: ServerSearch = ServerSearch.Off,
    val startingShuffle: Boolean = false,
    val playingId: Long? = null,
    val isPlaying: Boolean = false,
) {
    val server: MusicServer? get() = place.server?.let { id -> servers?.firstOrNull { it.id == id } }
    val list: ServerListState get() = listKey?.let(lists::get) ?: ServerListState()
}

sealed interface MusicServersEvent {
    data class Message(val text: String, val opensDownloads: Boolean = false) : MusicServersEvent

    data object ChooseDownloadFolder : MusicServersEvent
}
