package com.tanos.inami.provider.soulseek.data

import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.common.LocalBackend
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.common.TrackMatching
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.common.causeChain
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekLoginException
import kotlinx.coroutines.flow.Flow
import com.tanos.inami.data.metadata.MetadataFetcher
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.MediaItemSpec
import com.tanos.inami.model.PlaybackErrorSummary
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SongSource
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.effectiveDownloadSource
import com.tanos.inami.model.StreamSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.data.SoulseekRepository
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekUploaderFilter
import com.tanos.inami.data.PlayerController
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.data.SoulseekPickerState
import com.tanos.inami.data.SoulseekTransfer
import com.tanos.inami.data.SoulseekTransferPhase
import com.tanos.inami.data.TrackDownloadStart

@Singleton
internal class SoulseekDownloadControllerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val soulseek: Lazy<SoulseekRepository>,
    private val downloads: DownloadRepository,
    private val downloadFolder: DownloadFolderAccess,
    private val settings: SettingsRepository,
    private val metadataFetcher: MetadataFetcher,
    private val streamServer: SoulseekStreamServer,
    private val peerStreams: Lazy<SoulseekStreamEngineImpl>,
    private val uploaderFilter: SoulseekUploaderFilter,
    @param:LocalBackend private val player: Lazy<PlayerController>,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val telemetry: TelemetryRepository,
) : SoulseekDownloadController {
    @Volatile
    private var activeStreamId: String? = null

    @Volatile
    private var activeStream: SoulseekLiveStream? = null
    private var completionJob: Job? = null

    @Volatile
    private var lastWarmUpAt = 0L
    private val _picker = MutableStateFlow<SoulseekPickerState?>(null)
    override val picker: StateFlow<SoulseekPickerState?> = _picker.asStateFlow()

    private val _status = MutableStateFlow<String?>(null)
    override val status: StateFlow<String?> = _status.asStateFlow()

    @Volatile
    private var activeUploader: String? = null
    private val _failedUploader = MutableStateFlow<String?>(null)

    /** Uploader of the song whose stream just failed, offered to the user to ignore or block. */
    override val failedUploader: StateFlow<String?> = _failedUploader.asStateFlow()

    /** The signed-in Soulseek account, or null while signed out. */
    override val soulseekAccount: Flow<String?> get() = soulseek.get().account

    /**
     * Signs in where the user is (search, settings) and remembers the account for searches and streams. Failures come
     * back as [UserFacingException]s that say what to fix rather than the server's raw code.
     */
    override suspend fun signIn(username: String, password: String): String {
        val trimmed = username.trim()
        val result = try {
            withContext(ioDispatcher) { soulseek.get().login(trimmed, password) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            telemetry.record("soulseek", "signIn:failed")
            throw UserFacingException(signInFailureMessage(error), error)
        }
        telemetry.record("soulseek", "signIn:ok")
        val account = result.username.ifBlank { trimmed }
        settings.setSoulseekUsername(account)
        return account
    }

    private fun signInFailureMessage(error: Throwable): String {
        val rejection = error.causeChain().firstOrNull { it is SoulseekLoginException }?.message?.uppercase()
        return when {
            rejection == null -> error.toUserMessage("Couldn't reach Soulseek. Check your connection and try again.")
            "INVALIDPASS" in rejection -> "Wrong password for this Soulseek account."
            "INVALIDUSERNAME" in rejection -> "Soulseek doesn't accept that username."
            "SVRFULL" in rejection || "SVRPRIVATE" in rejection -> "The Soulseek server is full right now. Try again soon."
            else -> "Soulseek turned the sign-in down. Check your username and password."
        }
    }

    /** Lowercased uploaders to leave out of results shown right now. */
    override val hiddenUploaders: StateFlow<Set<String>> get() = uploaderFilter.hidden

    private val transferIds = AtomicLong(0L)
    private val _transfers = MutableStateFlow<List<SoulseekTransfer>>(emptyList())

    /** Searches and downloads this controller runs, newest last; finished ones stay until dismissed. */
    override val transfers: StateFlow<List<SoulseekTransfer>> = _transfers.asStateFlow()

    override fun consumeStatus() {
        _status.value = null
    }

    override fun dismissFinishedTransfers() {
        _transfers.update { list ->
            list.filter { it.phase == SoulseekTransferPhase.SEARCHING || it.phase == SoulseekTransferPhase.DOWNLOADING }
        }
    }

    private fun beginTransfer(title: String, phase: SoulseekTransferPhase): Long {
        val id = transferIds.incrementAndGet()
        telemetry.record("soulseek", "transfer:${phase.name.lowercase()}")
        _transfers.update { it + SoulseekTransfer(id, title, phase) }
        return id
    }

    private fun updateTransfer(id: Long, phase: SoulseekTransferPhase?, message: String? = null) {
        if (phase != null && _transfers.value.firstOrNull { it.id == id }?.phase != phase) {
            telemetry.record("soulseek", "transfer:${phase.name.lowercase()}")
        }
        _transfers.update { list ->
            if (phase == null) {
                list.filterNot { it.id == id }
            } else {
                list.map { if (it.id == id) it.copy(phase = phase, message = message) else it }
            }
        }
    }

    override fun dismiss() {
        _picker.value = null
    }
    override fun warmUp() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastWarmUpAt < WARM_UP_INTERVAL_MS) return
        lastWarmUpAt = now
        appScope.launch(ioDispatcher) {
            val repository = soulseek.get()
            if (repository.savedUsername() == null) return@launch
            try {
                repository.warmUp()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.i(TAG, "Soulseek warm-up failed: ${error.message}")
            }
        }
    }

    override suspend fun streamItem(
        item: SoulseekSearchItem,
        title: String,
        artist: String?,
        pool: List<SoulseekSearchItem>,
        album: String?,
        artworkUri: String?,
    ) {
        if (item.username.isBlank() || item.fileName.isBlank()) {
            _status.value = "Cannot stream: missing Soulseek result details"
            return
        }
        telemetry.record("soulseek", "stream")
        stopStream()
        val destTreeUri = settings.observeSettings().first().downloadTreeUri
        val id = streamIdOf(item, title, artist)
        val candidates = listOf(item) + SoulseekMatching.streamAlternates(item, pool, MAX_STREAM_PEERS - 1)
        val prepared = withContext(ioDispatcher) {
            val repository = soulseek.get()
            if (repository.savedUsername() == null) return@withContext null
            peerStreams.get().stopAll()
            repository.clearStreamCache()
            val stream = SoulseekLiveStream(id, candidates, pool, destTreeUri, repository) { notice ->
                onStreamNotice(id, title, notice)
            }
            stream to streamServer.register(id, stream)
        }
        if (prepared == null) {
            _status.value = "Log in to Soulseek before streaming"
            return
        }
        val (stream, url) = prepared
        activeStreamId = id
        activeUploader = item.username
        _failedUploader.value = null
        activeStream = stream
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
        completionJob = appScope.launch { runStream(id, spec, title, stream) }
    }

    private suspend fun runStream(id: String, spec: MediaItemSpec, title: String, stream: SoulseekLiveStream) {
        // A finished song keeps playing from the stream server, which now serves the whole file; it moves to the
        // saved copy only when the switch can't be heard, and the server entry lives until the next stream starts.
        var keepServing = false
        try {
            stream.run()
            val result = stream.completion.value ?: return
            when (result.status) {
                SoulseekStreamStatus.COMPLETED -> if (activeStreamId == id) {
                    keepServing = true
                    val finalUri = result.libraryUri?.let(::playableUri) ?: stream.cacheFile.toUri()
                    player.get().replaceWhenSilent(
                        id,
                        spec.copy(uri = finalUri, source = SongSource.LOCAL, sourceBackend = null),
                    )
                    _status.value = "Saved \"$title\" from Soulseek"
                }
                SoulseekStreamStatus.FAILED -> reportStreamFailure(id, result.message ?: "error")
                SoulseekStreamStatus.DOWNLOADING -> Unit
            }
        } finally {
            if (!keepServing) streamServer.unregister(id)
        }
    }

    /**
     * Lyrics, comments and metadata are cached under a song's id, so a stream's id names the song itself: the same
     * song keeps its id across uploaders and app restarts, and two songs never share one. A per-launch counter
     * handed "slstream-1" to a different song after every restart, which then showed the old song's lyrics.
     */
    private fun streamIdOf(item: SoulseekSearchItem, title: String, artist: String?): String {
        val identity = TrackMatching.normalize(artist.orEmpty()) + "|" + TrackMatching.normalize(title)
        val source = identity.takeIf { title.isNotBlank() } ?: (item.username + "|" + item.fileName)
        var hash = FNV_OFFSET
        source.forEach { char ->
            hash = (hash xor char.code.toLong()) * FNV_PRIME
        }
        return "slsk-" + hash.toULong().toString(16)
    }

    /** Library copies outside a SAF tree come back as plain paths; saved queues only keep real URIs. */
    private fun playableUri(location: String): String =
        if (location.startsWith("/")) java.io.File(location).toUri() else location

    private fun onStreamNotice(id: String, title: String, notice: SoulseekStreamNotice) {
        if (activeStreamId != id) return
        _status.value = when (notice) {
            SoulseekStreamNotice.SWITCHING_PEER -> "Trying another Soulseek peer for \"$title\"..."
            SoulseekStreamNotice.RESUMING -> "Uploader dropped; resuming \"$title\" from another peer..."
        }
    }

    private fun reportStreamFailure(id: String, message: String) {
        if (activeStreamId != id) return
        _failedUploader.value = activeUploader
        player.get().failStream(id, PlaybackErrorSummary.SOULSEEK_PREFIX + message)
        _status.value = "Soulseek stream failed: $message"
        PlaybackHaptics.playCastSearch(context)
    }

    override fun stopStream() {
        completionJob?.cancel()
        completionJob = null
        activeStream?.cancel()
        activeStreamId?.let { streamServer.unregister(it) }
        activeStream = null
        activeStreamId = null
    }

    private fun java.io.File.toUri(): String = android.net.Uri.fromFile(this).toString()


    override suspend fun startDownload(
        track: RemoteTrack,
        format: DownloadFormat,
        embedThumbnail: Boolean,
        fallbackToYtDlpIfNoMatch: Boolean,
        pickFirstMatch: Boolean,
        quiet: Boolean,
    ): String? {
        val outcome = start(track, format, embedThumbnail, fallbackToYtDlpIfNoMatch, pickFirstMatch, quiet)
        return (outcome as? TrackDownloadStart.Queued)?.downloadId
    }

    override suspend fun startQuietDownload(track: RemoteTrack, format: DownloadFormat): TrackDownloadStart {
        // Soulseek saves into app storage without a folder; yt-dlp can't, so it only backs Soulseek up with one.
        val hasFolder = !settings.observeSettings().first().downloadTreeUri.isNullOrBlank()
        return start(
            track = track,
            format = format,
            embedThumbnail = true,
            fallbackToYtDlpIfNoMatch = hasFolder,
            pickFirstMatch = false,
            quiet = true,
        )
    }

    private suspend fun start(
        track: RemoteTrack,
        format: DownloadFormat,
        embedThumbnail: Boolean,
        fallbackToYtDlpIfNoMatch: Boolean,
        pickFirstMatch: Boolean,
        quiet: Boolean,
    ): TrackDownloadStart {
        // Batch callers (cross-sync) report one summary; per-track toasts and pickers would flood the screen.
        val status: (String) -> Unit = { if (!quiet) _status.value = it }
        val current = settings.observeSettings().first()
        if (!current.downloadTreeUri.isNullOrBlank()) {
            // Before the search and the transfer: neither is worth it for a song that can't be saved.
            downloadFolder.check()?.let { problem ->
                status(problem.message)
                return TrackDownloadStart.Failed(problem.message)
            }
        }
        if (track.backend == StreamSource.SOULSEEK) {
            val item = track.soulseekItem
            if (item == null) {
                status("Soulseek download failed: missing search result details")
                return TrackDownloadStart.Failed("The Soulseek result is no longer known.")
            }
            return downloadSoulseekItem(
                track.title,
                item,
                current.downloadTreeUri,
                beginTransfer(track.title, SoulseekTransferPhase.DOWNLOADING),
                status,
            )
        }
        if (current.effectiveDownloadSource != StreamLikeDownloadSource.SOULSEEK) {
            return enqueueYtDlp(track, format, embedThumbnail, current.downloadTreeUri, status)
        }
        status("Searching Soulseek for \"${track.title}\"...")
        val transferId = beginTransfer(track.title, SoulseekTransferPhase.SEARCHING)
        val (normalizedArtist, normalizedTitle) = SoulseekMatching.normalizeArtistTitle(
            track.artist.orEmpty(),
            track.title,
        )
        Log.i(TAG, "Normalized \"${track.artist.orEmpty()}\" / \"${track.title}\" -> \"$normalizedArtist\" / \"$normalizedTitle\"")
        val options = current.metadataEnricherOptions.ifEmpty { MetadataEnricherOption.entries.toSet() }
        val identity = runCatching {
            metadataFetcher.identifyTrack(normalizedArtist, normalizedTitle, track.durationMs, options)
        }.dropTransferOnCancel(transferId).getOrNull()
        val searchArtist = identity?.artist ?: normalizedArtist
        val searchTitle = identity?.title ?: normalizedTitle
        if (identity != null) {
            Log.i(TAG, "${identity.source} identified -> \"$searchArtist\" / \"$searchTitle\"")
        }
        val ranked = runCatching {
            soulseek.get().rankMatches(searchArtist, searchTitle, preferLossless = format == DownloadFormat.FLAC)
        }.dropTransferOnCancel(transferId).getOrElse { error ->
            Log.w(TAG, "Soulseek rankMatches threw", error)
            SoulseekRanked("", emptyList(), null)
        }
        val selected = ranked.best ?: ranked.items.firstOrNull().takeIf { pickFirstMatch }
        if (selected != null) {
            return downloadSoulseekItem(track.title, selected, current.downloadTreeUri, transferId, status)
        }
        updateTransfer(transferId, phase = null)
        if (fallbackToYtDlpIfNoMatch) {
            return enqueueYtDlp(track, format, embedThumbnail, current.downloadTreeUri, status)
        }
        if (quiet) return NoSoulseekMatch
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
        return NoSoulseekMatch
    }

    private fun <T> Result<T>.dropTransferOnCancel(transferId: Long): Result<T> = onFailure { error ->
        if (error is CancellationException) {
            updateTransfer(transferId, phase = null)
            throw error
        }
    }

    override suspend fun research(query: String) {
        val current = _picker.value ?: return
        _picker.value = current.copy(query = query, isSearching = true)
        val items = runCatching { soulseek.get().demoSearch(query, limit = SoulseekMatching.SEARCH_LIMIT) }
            .getOrNull()?.items ?: emptyList()
        _picker.value = _picker.value?.copy(items = items, isSearching = false)
    }

    override suspend fun pick(item: SoulseekSearchItem) {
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
        status: (String) -> Unit = { _status.value = it },
    ): TrackDownloadStart {
        status("Downloading \"$title\" from Soulseek...")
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
            status("Saved \"$title\" from Soulseek")
            updateTransfer(transferId, SoulseekTransferPhase.SAVED)
            return TrackDownloadStart.Saved(result.localFile)
        }
        val reason = result?.message ?: "error"
        status("Soulseek download failed: $reason")
        updateTransfer(transferId, SoulseekTransferPhase.FAILED, reason)
        return TrackDownloadStart.Failed("Soulseek: $reason")
    }

    override suspend fun useYtDlp() {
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
        status: (String) -> Unit = { _status.value = it },
    ): TrackDownloadStart {
        val tree = downloadTreeUri?.takeIf { it.isNotBlank() }
        if (tree == null) {
            status("Choose a download folder in Settings › Downloads to use yt-dlp")
            return TrackDownloadStart.Failed("Choose a download folder first.")
        }
        val downloadId = try {
            downloads.enqueue(
                DownloadRequest(
                    track = track,
                    format = format,
                    destTreeUri = tree,
                    embedThumbnail = embedThumbnail,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val reason = error.message ?: error.javaClass.simpleName
            status("Download failed: $reason")
            return TrackDownloadStart.Failed(reason)
        }
        status("yt-dlp download started for \"${track.title}\"")
        return TrackDownloadStart.Queued(downloadId)
    }

    private companion object {
        val NoSoulseekMatch = TrackDownloadStart.Failed("Not found on Soulseek.")
        const val TAG = "Soulseek"
        const val MAX_STREAM_PEERS = 6
        const val WARM_UP_INTERVAL_MS = 20_000L
        const val FNV_OFFSET = -0x340d631b7bdddcdbL
        const val FNV_PRIME = 0x100000001b3L
    }
}
