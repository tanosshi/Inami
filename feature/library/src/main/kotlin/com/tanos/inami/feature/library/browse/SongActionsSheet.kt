package com.tanos.inami.feature.library.browse

import com.tanos.inami.data.SongTrimRepository
import android.content.Context
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.StreamSongDownloader
import com.tanos.inami.data.message
import android.widget.Toast
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.Song
import com.tanos.inami.model.isOutsideLibrary
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.model.StreamSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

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

    fun goToArtist(name: String, onFound: (Long) -> Unit, onMissing: () -> Unit) {
        viewModelScope.launch {
            val artist = musicRepository.observeArtists().first().namedLike(name)
            if (artist != null) onFound(artist.id) else onMissing()
        }
    }

    fun goToAlbum(song: Song, onFound: (Long) -> Unit) {
        viewModelScope.launch {
            musicRepository.observeAlbums().first()
                .firstOrNull {
                    it.name.equals(song.album, ignoreCase = true) &&
                        (it.artistName.equals(song.artist, ignoreCase = true) || song.artist.isBlank())
                }
                ?.let { onFound(it.id) }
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
    val haptic = LocalHapticController.current
    LaunchedEffect(Unit) {
        haptic.accordionUnfold()
    }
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
                val appContext = context.applicationContext
                viewModel.goToArtist(name, onFound = onOpenArtist) {
                    onOpenArtistByName?.invoke(name)
                        ?: Toast.makeText(appContext, "$name isn't in your library.", Toast.LENGTH_SHORT).show()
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
    SongActionsPresentation(
        song = song,
        playlists = playlists,
        // Picking between several artists takes this sheet's place instead of closing it.
        onDismiss = { if (!pickingArtist) onDismiss() },
        onPlay = {
            haptic.microDialPrecision()
            if (onPlay != null) onPlay() else viewModel.play(song)
        },
        onPlayNext = {
            haptic.screenTransition()
            viewModel.playNext(song)
        },
        onQueueSimilar = fromPlayer.takeIf { it }?.let {
            {
                haptic.screenTransition()
                viewModel.queueSimilarOnlineSongs(song)
            }
        },
        onOpenSpeed = onOpenSpeed?.let { open ->
            {
                haptic.screenTransition()
                open()
            }
        },
        speedSummary = speedSummary,
        onOpenTrim = onOpenTrim?.let { open ->
            {
                haptic.screenTransition()
                open()
            }
        },
        trimSummary = trim?.rangeText,
        // Outside the player there is nothing to listen to while trimming, so only undoing is offered.
        onForgetTrim = {
            haptic.successPulse()
            viewModel.forgetTrim(song)
        }.takeIf { onOpenTrim == null && savedTrim != null },
        onAddToPlaylist = { playlistId ->
            haptic.screenTransition()
            viewModel.addToPlaylist(song, playlistId)
        },
        onOpenArtist = onOpenArtist?.takeIf { acts.isNotEmpty() }?.let {
            {
                if (acts.size > 1) {
                    pickingArtist = true
                } else {
                    haptic.screenTransition()
                    openArtist(acts.first().name)
                }
            }
        },
        onOpenAlbum = onOpenAlbum?.let { open ->
            {
                haptic.screenTransition()
                viewModel.goToAlbum(song, open)
            }
        },
        onSelect = onSelect?.let { select ->
            {
                haptic.screenTransition()
                select()
            }
        },
        onDelete = { onResult ->
            haptic.screenTransition()
            viewModel.recycle(song, onResult)
        },
        onForceDelete = {
            haptic.screenTransition()
            viewModel.forceDelete(song)
        },
        onShare = {
            haptic.screenTransition()
            if (online) shareLink(context, song) else shareSong(context, song)
        },
        onOpenProperties = onOpenProperties?.takeUnless { online || song.isOutsideLibrary }?.let { open ->
            {
                haptic.screenTransition()
                open(song.id)
            }
        },
        useActionGrid = false,
        online = online,
        onDownload = when {
            onDownload != null -> {
                {
                    haptic.successPulse()
                    onDownload()
                }
            }
            viewModel.canDownload(song) -> {
                {
                    haptic.successPulse()
                    val appContext = context.applicationContext
                    viewModel.download(song) { message -> Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show() }
                }
            }
            else -> null
        },
        onRingtone = {
            haptic.screenTransition()
            val appContext = context.applicationContext
            viewModel.saveAsRingtone(appContext, song) { saved ->
                val message = if (saved) "Saved. Pick it under Phone ringtone." else "This song could not be saved as a ringtone."
                Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
                if (saved) openSoundSettings(context)
            }
        }.takeIf { canSaveRingtones && !online && song.source == SongSource.LOCAL },
        onAddToQueue = onAddToQueue?.let { add ->
            {
                haptic.screenTransition()
                add()
            }
        },
    )
}

private fun shareLink(context: Context, song: Song) {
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
