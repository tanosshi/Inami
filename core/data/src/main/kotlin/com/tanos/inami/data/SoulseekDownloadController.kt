package com.tanos.inami.data

import com.tanos.inami.common.LocalBackend
import android.content.Context
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.StreamSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext

data class SoulseekPickerState(
    val track: RemoteTrack,
    val format: DownloadFormat,
    val embedThumbnail: Boolean,
    val query: String,
    val items: List<SoulseekSearchItem>,
    val isSearching: Boolean,
)

enum class SoulseekTransferPhase { SEARCHING, DOWNLOADING, SAVED, FAILED }

data class SoulseekTransfer(
    val id: Long,
    val title: String,
    val phase: SoulseekTransferPhase,
    val message: String? = null,
)

@Singleton
class SoulseekDownloadController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val soulseek: Lazy<SoulseekRepository>,
    private val downloads: DownloadRepository,
    private val settings: SettingsRepository,
    private val metadataFetcher: MetadataFetcher,
    private val streamServer: SoulseekStreamServer,
    @param:LocalBackend private val player: Lazy<PlayerController>,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val streamCounter = AtomicLong(0L)
    @Volatile
    private var activeStreamId: String? = null

    @Volatile
    private var activeHandle: SoulseekStreamHandle? = null
    private var completionJob: Job? = null
    private val _picker = MutableStateFlow<SoulseekPickerState?>(null)
    val picker: StateFlow<SoulseekPickerState?> = _picker.asStateFlow()

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    private val transferIds = AtomicLong(0L)
    private val _transfers = MutableStateFlow<List<SoulseekTransfer>>(emptyList())

    /** Searches and downloads this controller runs, newest last; finished ones stay until dismissed. */
    val transfers: StateFlow<List<SoulseekTransfer>> = _transfers.asStateFlow()

    fun consumeStatus() {
        _status.value = null
    }

    fun dismissFinishedTransfers() {
        _transfers.update { list ->
            list.filter { it.phase == SoulseekTransferPhase.SEARCHING || it.phase == SoulseekTransferPhase.DOWNLOADING }
        }
    }

    private fun beginTransfer(title: String, phase: SoulseekTransferPhase): Long {
        val id = transferIds.incrementAndGet()
        _transfers.update { it + SoulseekTransfer(id, title, phase) }
        return id
    }

    private fun updateTransfer(id: Long, phase: SoulseekTransferPhase?, message: String? = null) {
        _transfers.update { list ->
            if (phase == null) {
                list.filterNot { it.id == id }
            } else {
                list.map { if (it.id == id) it.copy(phase = phase, message = message) else it }
            }
        }
    }

    fun dismiss() {
        _picker.value = null
    }
    /**
     * Streams [item] while it downloads. [pool] holds the other search results: when the chosen uploader never starts
     * sending, the same recording from another peer takes over behind the same player URL. Title, album and
     * [artworkUri] are the ones the result row showed and stay on the song after it is saved.
     */
    suspend fun streamItem(
        item: SoulseekSearchItem,
        title: String,
        artist: String?,
        pool: List<SoulseekSearchItem> = emptyList(),
        album: String? = null,
        artworkUri: String? = null,
    ) {
        if (item.username.isBlank() || item.fileName.isBlank()) {
            _status.value = "Cannot stream: missing Soulseek result details"
            return
        }
        stopStream()
        withContext(ioDispatcher) { soulseek.get().clearStreamCache() }
        val destTreeUri = settings.observeSettings().first().downloadTreeUri
        val id = "slstream-${streamCounter.incrementAndGet()}"
        val peers = listOf(item) + SoulseekMatching.streamAlternates(item, pool, MAX_STREAM_PEERS - 1)
        val handle = startAttempt(id, attempt = 0, peers.first(), destTreeUri) ?: return
        val url = withContext(ioDispatcher) { streamServer.register(id, handle) }
        activeStreamId = id
        activeHandle = handle
        val spec = MediaItemSpec(
            id = id,
            uri = url,
            title = title,
            artist = artist.orEmpty(),
            album = album.orEmpty(),
            artworkUri = artworkUri,
            source = SongSource.STREAM,
            sourceBackend = StreamSource.SOULSEEK.name,
        )
        _status.value = "Streaming \"$title\" from Soulseek..."
        player.get().setQueue(listOf(spec), startIndex = 0)
        player.get().play()
        completionJob = appScope.launch { followStream(id, spec, title, peers, handle, destTreeUri) }
    }

    private suspend fun followStream(
        id: String,
        spec: MediaItemSpec,
        title: String,
        peers: List<SoulseekSearchItem>,
        firstHandle: SoulseekStreamHandle,
        destTreeUri: String?,
    ) {
        var handle = firstHandle
        try {
            var attempt = 0
            while (!awaitFirstBytes(handle)) {
                val reason = handle.completion.value?.message
                handle.cancel()
                attempt++
                val next = peers.getOrNull(attempt)
                if (next == null) {
                    reportStreamFailure(id, reason ?: "no uploader started sending")
                    return
                }
                Log.i(TAG, "stream $id: ${peers[attempt - 1].username} sent nothing ($reason); trying ${next.username}")
                if (activeStreamId == id) _status.value = "Trying another Soulseek peer for \"$title\"..."
                handle = startAttempt(id, attempt, next, destTreeUri) ?: return
                activeHandle = handle
                streamServer.register(id, handle)
            }
            val result = handle.completion.first { it != null }!!
            when (result.status) {
                SoulseekStreamStatus.COMPLETED -> if (activeStreamId == id) {
                    val finalUri = result.libraryUri ?: handle.cacheFile.toUri()
                    player.get().replaceCurrentIfStream(
                        id,
                        spec.copy(uri = finalUri, source = SongSource.LOCAL, sourceBackend = null),
                    )
                    _status.value = "Saved \"$title\" from Soulseek"
                    PlaybackHaptics.playCastSearch(context)
                }
                SoulseekStreamStatus.FAILED -> reportStreamFailure(id, result.message ?: "error")
                SoulseekStreamStatus.DOWNLOADING -> Unit
            }
        } catch (cancelled: CancellationException) {
            handle.cancel()
            throw cancelled
        } finally {
            streamServer.unregister(id)
        }
    }

    private suspend fun awaitFirstBytes(handle: SoulseekStreamHandle): Boolean {
        withTimeoutOrNull(FIRST_BYTE_TIMEOUT_MS) {
            combine(handle.watermark, handle.completion) { received, done -> received > 0L || done != null }
                .first { it }
        }
        return handle.watermark.value > 0L
    }

    private suspend fun startAttempt(
        id: String,
        attempt: Int,
        item: SoulseekSearchItem,
        destTreeUri: String?,
    ): SoulseekStreamHandle? = runCatching {
        withContext(ioDispatcher) { soulseek.get().streamDownload("$id-$attempt", item, destTreeUri) }
    }
        .onFailure { error ->
            if (error is CancellationException) throw error
            _status.value = error.toUserMessage("Could not start Soulseek stream")
        }
        .getOrNull()

    private fun reportStreamFailure(id: String, message: String) {
        if (activeStreamId != id) return
        _status.value = "Soulseek stream failed: $message"
        PlaybackHaptics.playCastSearch(context)
    }

    fun stopStream() {
        completionJob?.cancel()
        completionJob = null
        activeHandle?.cancel()
        activeStreamId?.let { streamServer.unregister(it) }
        activeHandle = null
        activeStreamId = null
    }

    private fun java.io.File.toUri(): String = android.net.Uri.fromFile(this).toString()


    suspend fun startDownload(
        track: RemoteTrack,
        format: DownloadFormat,
        embedThumbnail: Boolean = true,
        fallbackToYtDlpIfNoMatch: Boolean = false,
        pickFirstMatch: Boolean = false,
    ): String? {
        val current = settings.observeSettings().first()
        if (track.backend == StreamSource.SOULSEEK) {
            val item = track.soulseekItem
            if (item == null) {
                _status.value = "Soulseek download failed: missing search result details"
                return null
            }
            downloadSoulseekItem(track.title, item, current.downloadTreeUri, beginTransfer(track.title, SoulseekTransferPhase.DOWNLOADING))
            return null
        }
        if (current.streamLikeDownloadSource != StreamLikeDownloadSource.SOULSEEK) {
            return enqueueYtDlp(track, format, embedThumbnail, current.downloadTreeUri)
        }
        _status.value = "Searching Soulseek for \"${track.title}\"..."
        val transferId = beginTransfer(track.title, SoulseekTransferPhase.SEARCHING)
        val (normalizedArtist, normalizedTitle) = SoulseekMatching.normalizeArtistTitle(
            track.artist.orEmpty(),
            track.title,
        )
        Log.i(TAG, "Normalized \"${track.artist.orEmpty()}\" / \"${track.title}\" -> \"$normalizedArtist\" / \"$normalizedTitle\"")
        val options = current.metadataEnricherOptions.ifEmpty { MetadataEnricherOption.entries.toSet() }
        val identity = runCatching {
            metadataFetcher.identifyTrack(normalizedArtist, normalizedTitle, track.durationMs, options)
        }.getOrNull()
        val searchArtist = identity?.artist ?: normalizedArtist
        val searchTitle = identity?.title ?: normalizedTitle
        if (identity != null) {
            Log.i(TAG, "${identity.source} identified -> \"$searchArtist\" / \"$searchTitle\"")
        }
        val ranked = runCatching {
            soulseek.get().rankMatches(searchArtist, searchTitle, preferLossless = format == DownloadFormat.FLAC)
        }.getOrElse { error ->
            Log.w(TAG, "Soulseek rankMatches threw", error)
            SoulseekRanked("", emptyList(), null)
        }
        val selected = ranked.best ?: ranked.items.firstOrNull().takeIf { pickFirstMatch }
        if (selected != null) {
            downloadSoulseekItem(track.title, selected, current.downloadTreeUri, transferId)
            return null
        }
        updateTransfer(transferId, phase = null)
        if (fallbackToYtDlpIfNoMatch) {
            return enqueueYtDlp(track, format, embedThumbnail, current.downloadTreeUri)
        }
        if (ranked.items.isEmpty()) {
            _status.value = "No Soulseek results for \"$searchArtist $searchTitle\""
        }
        _picker.value = SoulseekPickerState(
            track = track,
            format = format,
            embedThumbnail = embedThumbnail,
            query = ranked.query.ifBlank { SoulseekMatching.buildQuery(searchArtist, searchTitle) },
            items = ranked.items,
            isSearching = false,
        )
        return null
    }

    suspend fun research(query: String) {
        val current = _picker.value ?: return
        _picker.value = current.copy(query = query, isSearching = true)
        val items = runCatching { soulseek.get().demoSearch(query, limit = SoulseekMatching.SEARCH_LIMIT) }
            .getOrNull()?.items ?: emptyList()
        _picker.value = _picker.value?.copy(items = items, isSearching = false)
    }

    suspend fun pick(item: SoulseekSearchItem) {
        val current = _picker.value ?: return
        _picker.value = null
        val destTreeUri = settings.observeSettings().first().downloadTreeUri
        downloadSoulseekItem(current.track.title, item, destTreeUri, beginTransfer(current.track.title, SoulseekTransferPhase.DOWNLOADING))
    }

    private suspend fun downloadSoulseekItem(
        title: String,
        item: SoulseekSearchItem,
        destTreeUri: String?,
        transferId: Long,
    ) {
        _status.value = "Downloading \"$title\" from Soulseek..."
        updateTransfer(transferId, SoulseekTransferPhase.DOWNLOADING)
        val result = try {
            soulseek.get().download(item, destTreeUri)
        } catch (cancelled: CancellationException) {
            updateTransfer(transferId, phase = null)
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Soulseek download threw", error)
            null
        }
        if (result?.ok == true) {
            _status.value = "Saved \"$title\" from Soulseek"
            updateTransfer(transferId, SoulseekTransferPhase.SAVED)
        } else {
            val reason = result?.message ?: "error"
            _status.value = "Soulseek download failed: $reason"
            updateTransfer(transferId, SoulseekTransferPhase.FAILED, reason)
        }
        PlaybackHaptics.playCastSearch(context)
    }

    suspend fun useYtDlp() {
        val current = _picker.value ?: return
        _picker.value = null
        val settingsNow = settings.observeSettings().first()
        enqueueYtDlp(current.track, current.format, current.embedThumbnail, settingsNow.downloadTreeUri)
    }

    private suspend fun enqueueYtDlp(
        track: RemoteTrack,
        format: DownloadFormat,
        embedThumbnail: Boolean,
        downloadTreeUri: String?,
    ): String? {
        val tree = downloadTreeUri?.takeIf { it.isNotBlank() }
        if (tree == null) {
            _status.value = "Choose a download folder in Settings to use yt-dlp"
            return null
        }
        return runCatching {
            downloads.enqueue(
                DownloadRequest(
                    track = track,
                    format = format,
                    destTreeUri = tree,
                    embedThumbnail = embedThumbnail,
                ),
            )
        }.onSuccess {
            _status.value = "yt-dlp download started for \"${track.title}\""
        }.onFailure {
            _status.value = "Download failed: ${it.message ?: it.javaClass.simpleName}"
        }.getOrNull()
    }

    private companion object {
        const val TAG = "Soulseek"
        const val MAX_STREAM_PEERS = 4
        const val FIRST_BYTE_TIMEOUT_MS = 12_000L
    }
}
