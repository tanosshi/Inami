package com.tanos.inami.playback.session

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayStatsRepository
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.external.ExternalPlayRequest
import com.tanos.inami.data.external.rankExternalSearch
import com.tanos.inami.model.Album
import com.tanos.inami.model.Artist
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.Song
import com.tanos.inami.model.SortOrder
import com.tanos.inami.playback.queue.MediaItemMapper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/** A place in the library a car or an assistant can open. A song's address also says which list it was tapped in. */
sealed interface CarNode {
    data object Root : CarNode
    data object Home : CarNode
    data object Playlists : CarNode
    data object Albums : CarNode
    data object Artists : CarNode
    data object AllSongs : CarNode
    data object Recent : CarNode
    data object Added : CarNode
    data object Top : CarNode
    /** Part of all songs: those whose title starts with [letter], or with no letter at all for `#`. */
    data class SongsFrom(val letter: Char) : CarNode
    data class AlbumsFrom(val letter: Char) : CarNode
    data class ArtistsFrom(val letter: Char) : CarNode
    /** The entries of a long list from place [start] on. */
    data class Part(val list: CarNode, val start: Int) : CarNode
    data class PlaylistSongs(val id: Long) : CarNode
    data class AlbumSongs(val id: Long) : CarNode
    data class ArtistSongs(val id: Long) : CarNode
    data class Search(val query: String) : CarNode

    val address: String
        get() = when (this) {
            Root -> "$PREFIX/root"
            Home -> "$PREFIX/home"
            Playlists -> "$PREFIX/playlists"
            Albums -> "$PREFIX/albums"
            Artists -> "$PREFIX/artists"
            AllSongs -> "$PREFIX/songs"
            Recent -> "$PREFIX/recent"
            Added -> "$PREFIX/added"
            Top -> "$PREFIX/top"
            is SongsFrom -> "$PREFIX/letter/${letter.code}"
            is AlbumsFrom -> "$PREFIX/albums-from/${letter.code}"
            is ArtistsFrom -> "$PREFIX/artists-from/${letter.code}"
            is Part -> "$PREFIX/part/$start/${list.address}"
            is PlaylistSongs -> "$PREFIX/playlist/$id"
            is AlbumSongs -> "$PREFIX/album/$id"
            is ArtistSongs -> "$PREFIX/artist/$id"
            is Search -> "$PREFIX/search/${Uri.encode(query)}"
        }

    fun songAddress(songId: Long): String = "$address$SONG_MARK$songId"

    companion object {
        private const val PREFIX = "car"
        private const val SONG_MARK = "#"
        // Lazy: loading any of these objects loads this companion first.
        private val fixed by lazy {
            listOf(Root, Home, Playlists, Albums, Artists, AllSongs, Recent, Added, Top).associateBy { it.address }
        }

        fun parse(address: String): CarNode? {
            fixed[address]?.let { return it }
            val parts = address.split('/', limit = 3)
            if (parts.size != 3 || parts[0] != PREFIX) return null
            return when (parts[1]) {
                "letter" -> parts[2].toIntOrNull()?.let { SongsFrom(it.toChar()) }
                "albums-from" -> parts[2].toIntOrNull()?.let { AlbumsFrom(it.toChar()) }
                "artists-from" -> parts[2].toIntOrNull()?.let { ArtistsFrom(it.toChar()) }
                "part" -> {
                    val list = parse(parts[2].substringAfter('/', "")).takeIf { it !is Part } ?: return null
                    parts[2].substringBefore('/').toIntOrNull()?.takeIf { it >= 0 }?.let { Part(list, it) }
                }
                "playlist" -> parts[2].toLongOrNull()?.let(::PlaylistSongs)
                "album" -> parts[2].toLongOrNull()?.let(::AlbumSongs)
                "artist" -> parts[2].toLongOrNull()?.let(::ArtistSongs)
                "search" -> Search(Uri.decode(parts[2]))
                else -> null
            }
        }

        /** The list a tapped song came from and the song itself; null for every address that is not a song here. */
        fun parseSong(address: String): Pair<CarNode, Long>? {
            val songId = address.substringAfterLast(SONG_MARK, "").toLongOrNull() ?: return null
            return parse(address.substringBeforeLast(SONG_MARK))?.let { it to songId }
        }
    }
}

/** The library as Android Auto, a car's own system and voice assistants browse it. */
@UnstableApi
@Singleton
class CarLibrary @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val playStatsRepository: PlayStatsRepository,
) {
    val root: MediaItem = folder(CarNode.Root, "Inami")

    val rootExtras: Bundle = bundleOf(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE to LIST)

    suspend fun children(node: CarNode): List<MediaItem> = when (node) {
        is CarNode.Part -> entries(node.list).drop(node.start).take(PART_SIZE)
        else -> inParts(node, entries(node))
    }

    /** For lists whose order matters, and for letters that are long themselves. */
    private fun inParts(list: CarNode, entries: List<MediaItem>): List<MediaItem> {
        if (entries.size <= LONG_LIST) return entries
        val (type, style) = when (list) {
            CarNode.Playlists -> MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS to GRID
            is CarNode.AlbumsFrom -> MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS to GRID
            is CarNode.ArtistsFrom -> MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS to GRID
            else -> MediaMetadata.MEDIA_TYPE_PLAYLIST to LIST
        }
        return entries.chunked(PART_SIZE).mapIndexed { index, part ->
            val start = index * PART_SIZE
            folder(
                CarNode.Part(list, start),
                "${start + 1} – ${start + part.size}",
                type,
                style,
                subtitle = "${part.first().mediaMetadata.title} – ${part.last().mediaMetadata.title}",
            )
        }
    }

    private suspend fun entries(node: CarNode): List<MediaItem> = when (node) {
        // Cars show at most four tabs.
        CarNode.Root -> listOf(
            folder(CarNode.Home, "Home"),
            folder(CarNode.Playlists, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, GRID),
            folder(CarNode.Albums, "Albums", MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, GRID),
            folder(CarNode.Artists, "Artists", MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, GRID),
        )
        CarNode.Home -> listOf(
            folder(CarNode.Recent, "Recently played", MediaMetadata.MEDIA_TYPE_PLAYLIST),
            folder(CarNode.Top, "Most played", MediaMetadata.MEDIA_TYPE_PLAYLIST),
            folder(CarNode.Added, "Recently added", MediaMetadata.MEDIA_TYPE_PLAYLIST),
            folder(CarNode.AllSongs, "All songs", MediaMetadata.MEDIA_TYPE_PLAYLIST),
        )
        CarNode.Playlists -> {
            val places = playlistRepository.observePlaylistShelf().first().pins.withIndex().associate { (index, id) -> id to index }
            playlistRepository.observePlaylists().first().filter { it.playableCount > 0 }
                .sortedBy { places[it.id.toString()] ?: Int.MAX_VALUE }
                .map(::playlistItem)
        }
        CarNode.Albums -> albums().let { albums ->
            byLetter(albums, Album::name, MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, GRID, CarNode::AlbumsFrom) { countOf(it, "album") }
                ?: albums.map(::albumItem)
        }
        CarNode.Artists -> artists().let { artists ->
            byLetter(artists, Artist::name, MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, GRID, CarNode::ArtistsFrom) { countOf(it, "artist") }
                ?: artists.map(::artistItem)
        }
        is CarNode.AlbumsFrom -> albums().filter { it.name.firstLetter() == node.letter }.map(::albumItem)
        is CarNode.ArtistsFrom -> artists().filter { it.name.firstLetter() == node.letter }.map(::artistItem)
        CarNode.AllSongs -> songs(node).let { songs ->
            byLetter(songs, Song::title, MediaMetadata.MEDIA_TYPE_PLAYLIST, LIST, CarNode::SongsFrom, ::songCount)
                ?: songs.map { songItem(node, it) }
        }
        else -> songs(node).map { songItem(node, it) }
    }

    private suspend fun albums() = musicRepository.observeAlbums(SortOrder.TITLE_ASC).first()

    private suspend fun artists() = musicRepository.observeArtists(SortOrder.TITLE_ASC).first()

    /** A car takes one list in one message and drops what does not fit, so long lists open by letter. Null for short ones. */
    private fun <T> byLetter(
        entries: List<T>,
        name: (T) -> String,
        type: Int,
        childStyle: Int,
        node: (Char) -> CarNode,
        count: (Int) -> String,
    ): List<MediaItem>? {
        if (entries.size <= LONG_LIST) return null
        return entries.groupingBy { name(it).firstLetter() }.eachCount().toSortedMap().map { (letter, size) ->
            folder(node(letter), letter.toString(), type, childStyle, subtitle = count(size))
        }
    }

    suspend fun songs(node: CarNode): List<Song> = when (node) {
        CarNode.AllSongs -> musicRepository.observeSongs(SortOrder.TITLE_ASC).first()
        is CarNode.SongsFrom -> songs(CarNode.AllSongs).filter { it.title.firstLetter() == node.letter }
        CarNode.Recent -> songsInOrder(
            playStatsRepository.observeRecentPlays(startSec = null, endSec = null, limit = RECENT_PLAYS).first().map { it.songId },
        )
        CarNode.Top -> songsInOrder(playStatsRepository.observeTopSongs(LIST_SIZE).first().map { it.songId })
        CarNode.Added -> musicRepository.observeRecentlyAddedSongs(LIST_SIZE).first()
        is CarNode.PlaylistSongs -> playableTracks(node.id)
        is CarNode.AlbumSongs -> musicRepository.observeAlbumTracks(node.id).first()
        is CarNode.ArtistSongs -> musicRepository.observeArtistTracks(node.id).first()
        is CarNode.Search -> search(ExternalPlayRequest.Search(node.query))
        CarNode.Root, CarNode.Home, CarNode.Playlists, CarNode.Albums, CarNode.Artists,
        is CarNode.AlbumsFrom, is CarNode.ArtistsFrom, is CarNode.Part,
        -> emptyList()
    }

    /** What to play for a tapped [address]: the whole list it was in, starting at the song. */
    suspend fun queueFor(address: String): Pair<List<MediaItem>, Int>? {
        val tapped = CarNode.parseSong(address)
        val shown = tapped?.first ?: CarNode.parse(address) ?: return null
        val node = if (shown is CarNode.SongsFrom) CarNode.AllSongs else shown
        val songs = songs(node)
        val index = tapped?.let { (_, id) -> songs.indexOfFirst { it.id == id } } ?: 0
        if (songs.isEmpty() || index < 0) {
            // The list changed since the car showed it; the song itself may still be there.
            val song = tapped?.let { musicRepository.getSong(it.second) } ?: return null
            return listOf(MediaItemMapper.fromSong(song)) to 0
        }
        if (node is CarNode.PlaylistSongs) playlistRepository.recordPlaylistPlayed(node.id.toString())
        return songs.map(MediaItemMapper::fromSong) to index
    }

    suspend fun item(address: String): MediaItem? {
        CarNode.parseSong(address)?.let { (node, id) -> return musicRepository.getSong(id)?.let { songItem(node, it) } }
        return when (val node = CarNode.parse(address)) {
            null -> null
            CarNode.Root -> root
            is CarNode.PlaylistSongs -> playlistRepository.observePlaylist(node.id).first()?.let(::playlistItem)
            is CarNode.AlbumSongs -> musicRepository.observeAlbums().first().firstOrNull { it.matchesId(node.id) }?.let(::albumItem)
            is CarNode.ArtistSongs -> musicRepository.observeArtists(listOf(node.id)).first().firstOrNull()?.let(::artistItem)
            else -> (children(CarNode.Root) + children(CarNode.Home)).firstOrNull { it.mediaId == address }
        }
    }

    /** A playlist asked for by its name wins, because nothing else plays it; then the best matching songs. */
    suspend fun search(request: ExternalPlayRequest.Search, toPlay: Boolean = false): List<Song> {
        val query = request.title ?: request.album ?: request.artist ?: request.query
        if (query.isBlank()) return emptyList()
        if (request.title == null && request.album == null && request.artist == null) {
            playlistRepository.observePlaylists().first()
                .firstOrNull { it.playableCount > 0 && it.name.equals(query.trim(), ignoreCase = true) }
                ?.let { playlist ->
                    if (toPlay) playlistRepository.recordPlaylistPlayed(playlist.id.toString())
                    return playableTracks(playlist.id)
                }
        }
        return rankExternalSearch(musicRepository.search(query).first(), request).take(LIST_SIZE)
    }

    /** A playlist also keeps songs whose file is gone; with no screen to explain that, they are left out. */
    private suspend fun playableTracks(playlistId: Long): List<Song> {
        val tracks = playlistRepository.observePlaylistTracks(playlistId).first()
        val playable = musicRepository.getPlayableSongs(tracks.map(Song::id)).mapTo(HashSet(), Song::id)
        return tracks.filter { it.id in playable }
    }

    private suspend fun songsInOrder(ids: List<Long>): List<Song> {
        val wanted = ids.distinct().take(LIST_SIZE)
        val byId = musicRepository.getSongs(wanted).associateBy(Song::id)
        return wanted.mapNotNull(byId::get)
    }

    private fun songItem(node: CarNode, song: Song): MediaItem = MediaItem.Builder()
        .setMediaId(node.songAddress(song.id))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artist)
                .setAlbumTitle(song.album)
                .setArtworkUri(cover(song.artworkUri))
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build(),
        )
        .build()

    private fun playlistItem(playlist: Playlist) = folder(
        CarNode.PlaylistSongs(playlist.id),
        playlist.name,
        MediaMetadata.MEDIA_TYPE_PLAYLIST,
        subtitle = songCount(playlist.playableCount),
        artwork = playlist.customArtworkUri ?: playlist.artworkUris.firstOrNull(),
        playable = true,
    )

    private fun albumItem(album: Album) = folder(
        CarNode.AlbumSongs(album.id),
        album.name,
        MediaMetadata.MEDIA_TYPE_ALBUM,
        subtitle = album.artistName,
        artwork = album.artworkUri,
        playable = true,
    )

    private fun artistItem(artist: Artist) = folder(
        CarNode.ArtistSongs(artist.id),
        artist.name,
        MediaMetadata.MEDIA_TYPE_ARTIST,
        subtitle = songCount(artist.trackCount),
        artwork = artist.imageUri,
        playable = true,
    )

    private fun folder(
        node: CarNode,
        title: String,
        type: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        childStyle: Int = LIST,
        subtitle: String? = null,
        artwork: String? = null,
        playable: Boolean = false,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(node.address)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtist(subtitle)
                .setArtworkUri(cover(artwork))
                .setMediaType(type)
                .setIsBrowsable(true)
                .setIsPlayable(playable)
                .setExtras(bundleOf(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE to childStyle))
                .build(),
        )
        .build()

    private fun cover(source: String?): Uri? = source?.takeIf(String::isNotBlank)?.let { CarCovers.address(context, it) }

    /** Online entries need the app to look up their streams first, so a list only counts what is on the phone. */
    private val Playlist.playableCount: Int get() = trackCount - onlineTrackCount

    private fun String.firstLetter(): Char = firstOrNull()?.uppercaseChar()?.takeIf(Char::isLetter) ?: '#'

    private fun songCount(count: Int) = countOf(count, "song")

    private fun countOf(count: Int, what: String) = if (count == 1) "1 $what" else "$count ${what}s"

    private companion object {
        const val LIST = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
        const val GRID = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
        const val LIST_SIZE = 200
        const val LONG_LIST = 400
        const val PART_SIZE = 200
        const val RECENT_PLAYS = 600
    }
}
