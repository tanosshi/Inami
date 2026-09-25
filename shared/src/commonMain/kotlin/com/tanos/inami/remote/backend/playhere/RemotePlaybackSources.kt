package com.tanos.inami.remote.backend.playhere

import com.tanos.inami.data.PlaybackSourceResolver
import com.tanos.inami.data.RemotePlaybackUnavailableException
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SongSource
import com.tanos.inami.remote.backend.RemoteBackendContext
import com.tanos.inami.remote.backend.RemoteUris
import com.tanos.inami.remote.protocol.RemoteAudioMode
import com.tanos.inami.remote.protocol.RemoteErrorCode
import com.tanos.inami.remote.transport.RemoteResult
import com.tanos.inami.remote.ui.RemoteErrorMessages
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Where a song's audio comes from when it plays here (D3). Device-neutral names (FOCUS §13). */
enum class PlaybackSource { THIS_DEVICE_COPY, SAVED_COPY, STREAM_FROM_DEVICE, SAVE_FROM_DEVICE, ONLINE }

/** One way to get a song's audio; returns null when this source has nothing, or throws with a reason. */
fun interface PlaybackSourceProvider {
    suspend fun open(spec: MediaItemSpec, hostSongId: String): MediaItemSpec?
}

/** A fallback the user should hear about: "Stream unavailable · Playing this PC's copy". */
data class PlaybackSourceNotice(val songId: String, val used: PlaybackSource, val instead: PlaybackSource?, val reason: String?)

/** Online matches too uncertain to play without asking; the UI offers them (D6). */
class LowConfidenceMatchException(val candidates: List<Pair<RemoteTrack, Double>>) :
    RemotePlaybackUnavailableException("No reliable online match was found for this song")

/** Opens one online candidate the user picked from the low-confidence dialog. */
interface OnlineCandidateSource {
    suspend fun openCandidate(spec: MediaItemSpec, track: RemoteTrack): MediaItemSpec
}

/** Online matches waiting for the user to pick one, or to stream from the device instead (D6). */
data class OnlineMatchChoice(val songId: String, val title: String, val artist: String, val candidates: List<RemoteTrack>)

/**
 * Resolves another device's songs through the sources in [priority] order (D3). With [fallback] off only the
 * first available source is tried and its error is shown; with it on, later sources are tried and the switch is
 * announced through [notices], never silently. A source picked for one song ("Play from…") is used alone
 * for it, and its own error is shown.
 */
class RemotePlaybackSourceResolver(
    private val context: RemoteBackendContext,
    private val providers: Map<PlaybackSource, PlaybackSourceProvider>,
    private val priority: () -> List<PlaybackSource> = { DEFAULT_PRIORITY },
    private val fallback: () -> Boolean = { true },
) : PlaybackSourceResolver {
    private sealed interface Choice {
        data class Source(val source: PlaybackSource) : Choice
        data class Candidate(val track: RemoteTrack) : Choice
    }

    private val noticeFlow = MutableSharedFlow<PlaybackSourceNotice>(extraBufferCapacity = 8)
    val notices: SharedFlow<PlaybackSourceNotice> = noticeFlow.asSharedFlow()

    private val usedFlow = MutableStateFlow<Map<String, PlaybackSource>>(emptyMap())
    /** The source used for each song ID, for the player's source badge. */
    val used: StateFlow<Map<String, PlaybackSource>> = usedFlow.asStateFlow()

    private val choices = MutableStateFlow<Map<String, Choice>>(emptyMap())
    private val onlineChoiceFlow = MutableStateFlow<OnlineMatchChoice?>(null)
    val onlineChoice: StateFlow<OnlineMatchChoice?> = onlineChoiceFlow.asStateFlow()

    /** The sources that can be picked here, in the user's order. */
    val sources: List<PlaybackSource> get() = (priority() + PlaybackSource.entries).distinct().filter { it in providers }

    /** Plays song [songId] from [source] from now on. The player reloads it to apply this. */
    fun playFrom(songId: String, source: PlaybackSource) {
        choices.update { it + (songId to Choice.Source(source)) }
        onlineChoiceFlow.update { it?.takeUnless { choice -> choice.songId == songId } }
    }

    /** Plays song [songId] from the online match the user picked. The player reloads it to apply this. */
    fun playCandidate(songId: String, track: RemoteTrack) {
        choices.update { it + (songId to Choice.Candidate(track)) }
        onlineChoiceFlow.update { it?.takeUnless { choice -> choice.songId == songId } }
    }

    fun dismissOnlineChoice() {
        onlineChoiceFlow.value = null
    }

    override suspend fun resolve(spec: MediaItemSpec): MediaItemSpec {
        val (deviceId, hostSongId) = RemoteUris.parseSong(spec.uri)
            ?: throw RemotePlaybackUnavailableException("This song can't be played here")
        if (deviceId != context.deviceId) throw RemotePlaybackUnavailableException("This song belongs to another device's session")
        when (val choice = choices.value[spec.id]) {
            is Choice.Source -> return resolveFrom(spec, hostSongId, choice.source)
            is Choice.Candidate -> {
                val online = providers[PlaybackSource.ONLINE] as? OnlineCandidateSource
                    ?: throw RemotePlaybackUnavailableException("Online playback is turned off")
                return played(spec, PlaybackSource.ONLINE, online.openCandidate(spec, choice.track))
            }
            null -> Unit
        }
        val order = priority().distinct().filter { it in providers }
        if (order.isEmpty()) throw RemotePlaybackUnavailableException("No way to play this song here is turned on")
        var firstFailure: String? = null
        var uncertain: LowConfidenceMatchException? = null
        val tried = if (fallback()) order else order.take(1)
        for (source in tried) {
            val result = try {
                providers.getValue(source).open(spec, hostSongId)
            } catch (failure: RemotePlaybackUnavailableException) {
                if (failure is LowConfidenceMatchException) uncertain = failure
                firstFailure = firstFailure ?: failure.message
                null
            }
            if (result != null) {
                if (source != tried.first()) noticeFlow.tryEmit(PlaybackSourceNotice(spec.id, source, tried.first(), firstFailure))
                return played(spec, source, result)
            }
        }
        uncertain?.let { offer(spec, it) }
        throw RemotePlaybackUnavailableException(firstFailure ?: "This song isn't available here right now")
    }

    private suspend fun resolveFrom(spec: MediaItemSpec, hostSongId: String, source: PlaybackSource): MediaItemSpec {
        val provider = providers[source] ?: throw RemotePlaybackUnavailableException("${label(source)} isn't available here")
        val result = (
            try {
                provider.open(spec, hostSongId)
            } catch (uncertain: LowConfidenceMatchException) {
                offer(spec, uncertain)
                throw uncertain
            }
        ) ?: throw RemotePlaybackUnavailableException(
            when (source) {
                PlaybackSource.THIS_DEVICE_COPY -> "This device doesn't have its own copy of this song"
                PlaybackSource.SAVED_COPY -> "This song isn't saved on this device"
                else -> "${label(source)} isn't available for this song"
            },
        )
        return played(spec, source, result)
    }

    private fun played(spec: MediaItemSpec, source: PlaybackSource, result: MediaItemSpec): MediaItemSpec {
        usedFlow.update { it + (spec.id to source) }
        return result.copy(id = spec.id, source = SongSource.REMOTE)
    }

    private fun offer(spec: MediaItemSpec, uncertain: LowConfidenceMatchException) {
        onlineChoiceFlow.value = OnlineMatchChoice(spec.id, spec.title, spec.artist, uncertain.candidates.map { it.first })
    }

    private fun label(source: PlaybackSource) = when (source) {
        PlaybackSource.THIS_DEVICE_COPY -> "This device's copy"
        PlaybackSource.SAVED_COPY -> "A saved copy"
        PlaybackSource.STREAM_FROM_DEVICE -> "Streaming from the device"
        PlaybackSource.SAVE_FROM_DEVICE -> "Saving from the device"
        PlaybackSource.ONLINE -> "Online playback"
    }

    companion object {
        val DEFAULT_PRIORITY = listOf(
            PlaybackSource.THIS_DEVICE_COPY, PlaybackSource.SAVED_COPY, PlaybackSource.STREAM_FROM_DEVICE, PlaybackSource.ONLINE,
        )
    }
}

/**
 * Streams the song from the device that has it, through a per-song audio session (D2). The URL carries only
 * the session ID, so VLC and Media3 never see the pairing token.
 */
class StreamFromDeviceProvider(
    private val context: RemoteBackendContext,
    private val deviceName: () -> String,
    private val clockMs: () -> Long,
) : PlaybackSourceProvider {
    override suspend fun open(spec: MediaItemSpec, hostSongId: String): MediaItemSpec? {
        if (!context.capabilities.value.streamAudio) throw RemotePlaybackUnavailableException(
            RemoteErrorMessages.forCode(RemoteErrorCode.AUDIO_STREAM_FORBIDDEN, deviceName()))
        val session = when (val result = context.transport.createAudioSession(hostSongId, RemoteAudioMode.STREAM)) {
            is RemoteResult.Success -> result.value
            is RemoteResult.Failure -> throw RemotePlaybackUnavailableException(RemoteErrorMessages.forCode(result.code, deviceName()))
        }
        val url = context.transport.audioUrl(session.sessionId)
            ?: throw RemotePlaybackUnavailableException(RemoteErrorMessages.forCode(RemoteErrorCode.HOST_OFFLINE, deviceName()))
        return spec.copy(
            uri = url,
            mimeType = session.mimeType,
            sourceUrl = null,
            sourceBackend = null,
            httpHeaders = emptyMap(),
            // Re-resolve well before the host's idle timeout, measured on this device's clock.
            streamExpiresAtMillis = clockMs() + STREAM_RENEW_AFTER_MS,
        )
    }

    companion object {
        const val STREAM_RENEW_AFTER_MS = 20 * 60_000L
    }
}
