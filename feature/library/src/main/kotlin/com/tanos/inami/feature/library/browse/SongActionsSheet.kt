package com.tanos.inami.feature.library.browse

import android.content.Context
import android.widget.Toast
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SongTrimRepository
import com.tanos.inami.data.StreamSongDownloader
import com.tanos.inami.data.message
import com.tanos.inami.designsystem.component.AppMessages
import com.tanos.inami.model.Album
import com.tanos.inami.model.ArtistCredit
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.onlineTrackKey
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val YOUTUBE_VIDEO_ID = Regex("""(?:[?&]v=|/shorts/|youtu\.be/)([A-Za-z0-9_-]{11})""")

@HiltViewModel
class SongActionsViewModel @Inject constructor(
    private val playerController: PlayerController,
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val streamSongDownloader: StreamSongDownloader,
    private val songTrims: SongTrimRepository,
) : ViewModel() {

    val trims get() = songTrims.trims
    val savedTrims get() = songTrims.saved

    fun forgetTrim(song: Song) = songTrims.set(song.id, null, remember = false)

    fun canDownload(song: Song): Boolean = streamSongDownloader.canDownload(song)

    fun download(song: Song, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            streamSongDownloader.download(song).message(song.title)?.let(onMessage)
        }
    }

    val playlists = playlistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val currentSongId = playerController.state
        .map { it.currentSong?.id }
        .distinctUntilChanged()
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            playerController.state.value.currentSong?.id,
        )

    fun play(song: Song) = playerController.setQueue(listOf(song.toSpec()), 0)

    fun play(songs: List<Song>) {
        if (songs.isNotEmpty()) playerController.setQueue(songs.map { it.toSpec() }, 0)
    }

    fun play(songIds: List<Long>, onComplete: () -> Unit = {}) {
        if (songIds.isEmpty()) return
        viewModelScope.launch {
            play(musicRepository.getSongs(songIds))
            onComplete()
        }
    }

    fun loadSongs(songIds: List<Long>, onLoaded: (List<Song>) -> Unit) {
        if (songIds.isEmpty()) return
        viewModelScope.launch { onLoaded(musicRepository.getSongs(songIds)) }
    }

    fun loadAlbumSongs(albumId: Long, onLoaded: (List<Song>) -> Unit) {
        viewModelScope.launch { onLoaded(musicRepository.observeAlbumTracks(albumId).first()) }
    }

    fun loadArtistSongs(artistId: Long, onLoaded: (List<Song>) -> Unit) {
        viewModelScope.launch { onLoaded(musicRepository.observeArtistTracks(artistId).first()) }
    }

    fun playNext(song: Song) = playerController.playNext(song.toSpec())

    fun queueSimilarOnlineSongs(song: Song) = playerController.queueSimilarSongs(song)

    fun recycle(song: Song, onResult: (Boolean) -> Unit) = recycle(setOf(song.id), onResult)

    /** Through the library being shown: another device's songs go to its recycle bin, never this phone's. */
    fun recycle(songIds: Set<Long>, onResult: (Boolean) -> Unit = {}) {
        if (songIds.isNotEmpty()) {
            viewModelScope.launch {
                onResult(runCatching { musicRepository.recycleSongs(songIds.toList()) }.getOrDefault(false))
            }
        } else onResult(false)
    }

    fun forceDelete(song: Song) {
        viewModelScope.launch { musicRepository.deleteSongsFromDevice(listOf(song.id)) }
    }

    fun saveAsRingtone(context: Context, song: Song, onDone: (Boolean) -> Unit) {
        if (!canSaveRingtones) return
        viewModelScope.launch {
            onDone(withContext(Dispatchers.IO) { saveAsRingtone(context, song) }.isSuccess)
        }
    }

    fun addToPlaylist(songId: Long, playlistId: Long) {
        addToPlaylist(listOf(songId), playlistId)
    }

    fun addToPlaylist(song: Song, playlistId: Long) {
        if (song.source != SongSource.STREAM) {
            addToPlaylist(listOf(song.id), playlistId)
            return
        }
        val link = song.streamSourceUrl ?: song.sourceUri
        val track = RemoteTrack(
            sourceId = streamTrackId(link),
            sourceUrl = link,
            title = song.title,
            artist = song.artist.takeIf(String::isNotBlank),
            album = song.album.takeIf(String::isNotBlank),
            durationMs = song.durationMs,
            thumbnailUrl = song.artworkUri,
            backend = song.streamSourceBackend ?: StreamSource.NEWPIPE,
        )
        viewModelScope.launch { playlistRepository.addResolvedOnlineTracks(playlistId, listOf(track)) }
    }

    private fun streamTrackId(link: String): String =
        YOUTUBE_VIDEO_ID.find(link)?.groupValues?.get(1) ?: link

    fun addToPlaylist(songIds: List<Long>, playlistId: Long) {
        if (songIds.isNotEmpty()) {
            viewModelScope.launch { playlistRepository.addToPlaylist(playlistId, songIds) }
        }
    }

    /** Online songs and songs of picked folders can be library entries too, and those open and edit like any other. */
    suspend fun isInLibrary(song: Song): Boolean =
        musicRepository.getSongs(listOf(song.id)).firstOrNull()?.isSameSongAs(song) == true

    fun goToArtist(name: String, onFound: (Long) -> Unit, onMissing: () -> Unit) {
        viewModelScope.launch {
            val artist = musicRepository.observeArtists().first().namedLike(name)
            if (artist != null) onFound(artist.id) else onMissing()
        }
    }

    fun goToAlbum(song: Song, onFound: (Long) -> Unit, onMissing: () -> Unit) {
        viewModelScope.launch {
            val album = musicRepository.albumOf(song)
            if (album != null) onFound(album.id) else onMissing()
        }
    }

    private fun Song.toSpec() = MediaItemSpec(
        id = id.toString(),
        uri = sourceUri,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        source = source,
        sourceUrl = streamSourceUrl,
        sourceBackend = streamSourceBackend?.name,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionsSheet(
    song: Song,
    onDismiss: () -> Unit,
    onOpenArtist: ((Long) -> Unit)?,
    onOpenAlbum: ((Long) -> Unit)?,
    onOpenProperties: ((Long) -> Unit)?,
    onSelect: (() -> Unit)? = null,
    onPlay: (() -> Unit)? = null,
    onOpenArtistByName: ((String) -> Unit)? = LocalOpenArtistByName.current,
    onOpenOnlineProperties: ((Song) -> Unit)? = LocalOpenOnlineProperties.current,
    fromPlayer: Boolean = false,
    onOpenSpeed: (() -> Unit)? = null,
    speedSummary: String? = null,
    onOpenTrim: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    /** Downloads the song the caller's way; null uses the sheet's own download. */
    onDownload: (() -> Unit)? = null,
    viewModel: SongActionsViewModel = hiltViewModel(),
) {
    val online = song.source == SongSource.STREAM
    val context = LocalContext.current
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val savedTrim = viewModel.savedTrims.collectAsStateWithLifecycle().value[song.id]
    val trim = viewModel.trims.collectAsStateWithLifecycle().value[song.id]
    val acts = remember(song.artist) { creditedActs(song.artist) }
    var pickingArtist by remember(song.id) { mutableStateOf(false) }
    val openArtist: (String) -> Unit = { name ->
        when {
            onOpenArtist == null -> Unit
            online && onOpenArtistByName != null -> onOpenArtistByName(name)
            else -> {
                viewModel.goToArtist(name, onFound = onOpenArtist) {
                    onOpenArtistByName?.invoke(name)
                        ?: AppMessages.show("$name isn't in your library.")
                }
            }
        }
    }
    if (pickingArtist) {
        ArtistPickerSheet(
            credit = song.artist,
            onPick = { name ->
                openArtist(name)
                onDismiss()
            },
            onDismiss = onDismiss,
        )
        return
    }
    val inLibrary by produceState(song.surelyInLibrary, song) {
        if (!song.surelyInLibrary) value = viewModel.isInLibrary(song)
    }
    SongActionsPresentation(
        song = song,
        playlists = playlists,
        // Picking between several artists takes this sheet's place instead of closing it.
        onDismiss = { if (!pickingArtist) onDismiss() },
        onPlay = onPlay ?: { viewModel.play(song) },
        onPlayNext = { viewModel.playNext(song) },
        fromPlayer = fromPlayer,
        onQueueSimilar = { viewModel.queueSimilarOnlineSongs(song) },
        onOpenSpeed = onOpenSpeed,
        speedSummary = speedSummary,
        onOpenTrim = onOpenTrim,
        trimSummary = trim?.rangeText,
        // Outside the player there is nothing to listen to while trimming, so only undoing is offered.
        onForgetTrim = { viewModel.forgetTrim(song) }.takeIf { onOpenTrim == null && savedTrim != null },
        onAddToPlaylist = { playlistId -> viewModel.addToPlaylist(song, playlistId) },
        onOpenArtist = onOpenArtist?.takeIf { acts.isNotEmpty() }?.let {
            { if (acts.size > 1) pickingArtist = true else openArtist(acts.first().name) }
        },
        onOpenAlbum = onOpenAlbum?.let { open ->
            {
                viewModel.goToAlbum(song, onFound = open) {
                    AppMessages.show(ALBUM_NOT_FOUND)
                }
            }
        },
        onSelect = onSelect,
        onDelete = { onResult -> viewModel.recycle(song, onResult) },
        onForceDelete = { viewModel.forceDelete(song) },
        onShare = { if (online) shareSongLink(context, song) else shareSong(context, song) },
        fullPage = when {
            inLibrary && onOpenProperties != null ->
                FullSongPage(editable = song.source != SongSource.REMOTE) { onOpenProperties(song.id) }
            onOpenOnlineProperties != null && song.hasOnlinePage -> FullSongPage(editable = false) { onOpenOnlineProperties(song) }
            else -> null
        },
        online = online,
        onDownload = when {
            onDownload != null -> onDownload
            viewModel.canDownload(song) -> {
                {
                    viewModel.download(song) { message -> AppMessages.show(message) }
                }
            }
            else -> null
        },
        onRingtone = {
            val appContext = context.applicationContext
            viewModel.saveAsRingtone(appContext, song) { saved ->
                if (saved) {
                    // Android's own settings cover Inami now, so only a toast is seen there.
                    Toast.makeText(appContext, "Saved. Pick it under Phone ringtone.", Toast.LENGTH_LONG).show()
                    openSoundSettings(context)
                } else {
                    AppMessages.show("Couldn't save this song as a ringtone.")
                }
            }
        }.takeIf { canSaveRingtones && !online && song.source == SongSource.LOCAL },
        onAddToQueue = onAddToQueue,
    )
}

/** A negative id says nothing: files of picked folders have one, and so do files opened from another app. */
internal val Song.surelyInLibrary: Boolean get() = source != SongSource.STREAM && id >= 0

/** Some online songs get their id from a hash, which can equal the id of an unrelated library song. */
internal fun Song.isSameSongAs(other: Song): Boolean = id == other.id &&
    ((streamSourceUrl != null && streamSourceUrl == other.streamSourceUrl) ||
        onlineTrackKey(title, artist) == onlineTrackKey(other.title, other.artist))

/** A song on the user's own server has no page to look up, and a name-only pick has no link. */
internal val Song.hasOnlinePage: Boolean
    get() = source == SongSource.STREAM && !streamSourceUrl.isNullOrBlank() && !MusicServerUris.isServer(streamSourceUrl)

internal const val ALBUM_NOT_FOUND = "This song's album isn't in your library."

/** The album [song] is on. A song from the player may not carry its album, so the library's own entry is asked too. */
internal suspend fun MusicRepository.albumOf(song: Song): Album? {
    val known = if (song.albumId == null) getSongs(listOf(song.id)).firstOrNull() ?: song else song
    return observeAlbums().first().holding(known)
}

internal fun List<Album>.holding(song: Song): Album? {
    song.albumId?.let { id -> firstOrNull { it.matchesId(id) } }?.let { return it }
    val sameName = if (song.album.isBlank()) emptyList() else filter { it.name.equals(song.album, ignoreCase = true) }
    if (song.artist.isBlank()) return sameName.firstOrNull()
    // Albums are filed under one act, while a song can credit several.
    val act = TrackMatching.normalize(ArtistCredit.primary(song.artist))
    return sameName.firstOrNull { it.artistName.equals(song.artist, ignoreCase = true) }
        ?: sameName.firstOrNull { TrackMatching.normalize(it.artistName) == act }
}

/** Shares an online song as its name and link. */
fun shareSongLink(context: Context, song: Song) {
    // A song on the user's own server has no link that works for anyone else.
    val link = song.streamSourceUrl?.takeUnless(MusicServerUris::isServer)
    runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, listOfNotNull("${song.title} - ${song.artist}", link).joinToString("\n"))
        }
        context.startActivity(android.content.Intent.createChooser(intent, song.title))
    }
}

private fun shareSong(context: Context, song: Song) {
    runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "audio/*"
            putExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri.parse(song.sourceUri))
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(android.content.Intent.createChooser(intent, song.title))
    }
}
