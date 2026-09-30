package com.tanos.inami.data

import com.tanos.inami.common.LocalBackend
import android.content.Context
import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.PlaybackHaptics
import com.tanos.inami.common.toUserMessage
import com.tanos.inami.data.internal.ItunesLookup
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

@Singleton
class SoulseekDownloadController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val soulseek: Lazy<SoulseekRepository>,
    private val downloads: DownloadRepository,
    private val settings: SettingsRepository,
    private val itunesLookup: ItunesLookup,
    private val streamServer: SoulseekStreamServer,
    @param:LocalBackend private val player: Lazy<PlayerController>,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    private val streamCounter = AtomicLong(0L)
    private var activeStreamId: String? = null
    private var activeHandle: SoulseekStreamHandle? = null
    private var completionJob: Job? = null
    private val _picker = MutableStateFlow<SoulseekPickerState?>(null)
    val picker: StateFlow<SoulseekPickerState?> = _picker.asStateFlow()

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    fun consumeStatus() {
        _status.value = null
    }

    fun dismiss() {
        _picker.value = null
    }
    suspend fun streamItem(item: SoulseekSearchItem, title: String, artist: String?) {
        if (item.username.isBlank() || item.fileName.isBlank()) {
            _status.value = "Cannot stream: missing Soulseek result details"
            return
        }
        stopStream()
        val destTreeUri = settings.observeSettings().first().downloadTreeUri
        val id = "slstream-${streamCounter.incrementAndGet()}"
        val handle = runCatching { soulseek.get().streamDownload(id, item, destTreeUri) }
            .getOrElse { error ->
                if (error is CancellationException) throw error
                _status.value = error.toUserMessage("Could not start Soulseek stream")
                return
            }
        val url = streamServer.register(handle)
        activeStreamId = id
        activeHandle = handle
        val spec = MediaItemSpec(
            id = id,
            uri = url,
            title = title,
            artist = artist.orEmpty(),
            artworkUri = null,
            source = SongSource.STREAM,
            sourceBackend = StreamSource.SOULSEEK.name,
        )
        _status.value = "Streaming \"$title\" from Soulseek..."
        player.get().setQueue(listOf(spec), startIndex = 0)
        player.get().play()
        completionJob = appScope.launch {
            val result = handle.completion
                .first { it != null }!!
            when (result.status) {
                SoulseekStreamStatus.COMPLETED -> {
                    if (activeStreamId == id) {
                        val finalUri = result.libraryUri ?: handle.cacheFile.toUri()
                        val finalSpec = spec.copy(
                            uri = finalUri,
                            source = SongSource.LOCAL,
                            sourceBackend = null,
                        )
                        player.get().replaceCurrentIfStream(id, finalSpec)
                        _status.value = "Saved \"$title\" from Soulseek"
                        PlaybackHaptics.playCastSearch(context)
                    }
                }
                SoulseekStreamStatus.FAILED -> {
                    if (activeStreamId == id) {
                        _status.value = "Soulseek stream failed: ${result.message ?: "error"}"
                        PlaybackHaptics.playCastSearch(context)
                    }
                }
                SoulseekStreamStatus.DOWNLOADING -> Unit
            }
            streamServer.unregister(id)
        }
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
            downloadSoulseekItem(track.title, item, current.downloadTreeUri)
            return null
        }
        if (current.streamLikeDownloadSource != StreamLikeDownloadSource.SOULSEEK) {
            return enqueueYtDlp(track, format, embedThumbnail, current.downloadTreeUri)
        }
        _status.value = "Searching Soulseek for \"${track.title}\"..."
        val (normalizedArtist, normalizedTitle) = SoulseekMatching.normalizeArtistTitle(
            track.artist.orEmpty(),
            track.title,
        )
        Log.i(TAG, "Normalized \"${track.artist.orEmpty()}\" / \"${track.title}\" -> \"$normalizedArtist\" / \"$normalizedTitle\"")
        val verified = runCatching { itunesLookup.verify(normalizedArtist, normalizedTitle) }.getOrNull()
        val searchArtist = verified?.artist ?: normalizedArtist
        val searchTitle = verified?.title ?: normalizedTitle
        if (verified != null) {
            Log.i(TAG, "iTunes verified -> \"$searchArtist\" / \"$searchTitle\"")
        }
        val ranked = runCatching {
            soulseek.get().rankMatches(searchArtist, searchTitle, preferLossless = format == DownloadFormat.FLAC)
        }.getOrElse { error ->
            Log.w(TAG, "Soulseek rankMatches threw", error)
            SoulseekRanked("", emptyList(), null)
        }
        val selected = ranked.best ?: ranked.items.firstOrNull().takeIf { pickFirstMatch }
        if (selected != null) {
            downloadSoulseekItem(track.title, selected, current.downloadTreeUri)
            return null
        }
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
        downloadSoulseekItem(current.track.title, item, destTreeUri)
    }

    private suspend fun downloadSoulseekItem(title: String, item: SoulseekSearchItem, destTreeUri: String?) {
        _status.value = "Downloading \"$title\" from Soulseek..."
        val result = runCatching { soulseek.get().download(item, destTreeUri) }.getOrNull()
        _status.value = if (result?.ok == true) {
            "Saved \"$title\" from Soulseek"
        } else {
            "Soulseek download failed: ${result?.message ?: "error"}"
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
    }
}
