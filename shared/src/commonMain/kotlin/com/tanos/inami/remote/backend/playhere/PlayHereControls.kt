package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.RemotePlaybackUnavailableException
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.Song
import com.tanos.inami.model.SongSource
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.protocol.RemoteEntityType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/** What the player shows about the current song's audio while playing another device's library here. */
data class PlayHereSourceState(val source: PlaybackSource, val label: String)

/**
 * The Play-here actions the player offers (D3, D5, D6): where the current song's audio comes from,
 * "Play from…", "Save to this device", fallback notices and the low-confidence choice.
 */
class PlayHereControls(
    private val context: RemoteBackendContext,
    private val player: PlayerController,
    private val resolver: RemotePlaybackSourceResolver,
    private val savedCopies: RemoteSavedCopies?,
    private val deviceName: () -> String,
    private val scope: CoroutineScope,
) {
    private val messageFlow = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Short messages for a snackbar: fallbacks, saves and their failures. */
    val messages: SharedFlow<String> = messageFlow.asSharedFlow()

    val onlineChoice: StateFlow<OnlineMatchChoice?> = resolver.onlineChoice

    private val currentRemote: Flow<Song?> = player.state
        .map { state -> state.currentSong?.takeIf { it.source == SongSource.REMOTE } }
        .distinctUntilChanged()

    /** The current song's source for the player's badge, or null for a song of this device. */
    val current: Flow<PlayHereSourceState?> = combine(currentRemote, resolver.used) { song, used ->
        song ?: return@combine null
        val source = used[song.id.toString()] ?: return@combine null
        PlayHereSourceState(source, label(source, song.mimeType))
    }

    init {
        resolver.notices
            .onEach { notice ->
                // "Stream from Galaxy unavailable · This device's copy"
                val instead = notice.instead?.let { "${sourceName(it)} unavailable · " }.orEmpty()
                messageFlow.tryEmit(instead + label(notice.used, mimeType = null))
            }
            .launchIn(scope)
    }

    /** The sources "Play from…" offers, in the user's order. */
    val sources: List<PlaybackSource> get() = resolver.sources.filter { it != PlaybackSource.SAVE_FROM_DEVICE || canSave }

    val canSave: Boolean get() = savedCopies != null && context.capabilities.value.saveAudio

    /** Plays the current song from [source], carrying on from the same position. */
    fun playFrom(source: PlaybackSource) {
        val song = player.state.value.currentSong?.takeIf { it.source == SongSource.REMOTE } ?: return
        resolver.playFrom(song.id.toString(), source)
        player.reloadCurrentRemote()
    }

    /** Saves the current song to this device, for playing without the other device. */
    fun saveCurrent() {
        val copies = savedCopies ?: return
        val song = player.state.value.currentSong?.takeIf { it.source == SongSource.REMOTE } ?: return
        scope.launch {
            val message = try {
                val hostSongId = context.remoteId(RemoteEntityType.SONG, song.id) ?: error("Unknown song")
                copies.save(context, hostSongId, deviceName())
                "Saved ${song.title} to this device"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failure.message?.takeIf { failure is RemotePlaybackUnavailableException }
                    ?: "Couldn't save ${song.title}. Try again"
            }
            messageFlow.emit(message)
        }
    }

    /** Plays the online match the user picked in the low-confidence dialog. */
    fun chooseOnline(track: RemoteTrack) {
        val choice = onlineChoice.value ?: return
        resolver.playCandidate(choice.songId, track)
        if (player.state.value.currentSong?.id?.toString() == choice.songId) player.reloadCurrentRemote()
    }

    /** "Stream from <device> instead" in the low-confidence dialog. */
    fun streamInstead() {
        val choice = onlineChoice.value ?: return
        resolver.playFrom(choice.songId, PlaybackSource.STREAM_FROM_DEVICE)
        if (player.state.value.currentSong?.id?.toString() == choice.songId) player.reloadCurrentRemote()
    }

    fun dismissOnlineChoice() = resolver.dismissOnlineChoice()

    val canStream: Boolean get() = PlaybackSource.STREAM_FROM_DEVICE in resolver.sources && context.capabilities.value.streamAudio

    /** "Play from…" names, e.g. "Stream from Galaxy". */
    fun sourceName(source: PlaybackSource): String = when (source) {
        PlaybackSource.THIS_DEVICE_COPY -> "This device's copy"
        PlaybackSource.SAVED_COPY -> "Saved copy"
        PlaybackSource.STREAM_FROM_DEVICE -> "Stream from ${deviceName()}"
        PlaybackSource.SAVE_FROM_DEVICE -> "Save from ${deviceName()}, then play"
        PlaybackSource.ONLINE -> "Online"
    }

    private fun label(source: PlaybackSource, mimeType: String?): String {
        val format = formatName(mimeType)
        val base = when (source) {
            PlaybackSource.STREAM_FROM_DEVICE -> "Streaming from ${deviceName()}"
            PlaybackSource.SAVE_FROM_DEVICE, PlaybackSource.SAVED_COPY -> "Saved copy"
            PlaybackSource.THIS_DEVICE_COPY -> "This device's copy"
            PlaybackSource.ONLINE -> "Online"
        }
        return if (format != null && source != PlaybackSource.ONLINE) "$base · $format" else base
    }

    companion object {
        /** "audio/flac" → "FLAC"; null when the type says nothing useful. */
        fun formatName(mimeType: String?): String? {
            val subtype = mimeType?.substringAfter('/', "")?.lowercase()?.removePrefix("x-")?.takeIf { it.isNotBlank() } ?: return null
            return when (subtype) {
                "mpeg", "mp3" -> "MP3"
                "mp4", "m4a", "aac" -> "AAC"
                "wave", "wav" -> "WAV"
                "octet-stream" -> null
                else -> subtype.uppercase()
            }
        }
    }
}
