package com.tanos.inami.data

import android.util.Log
import com.tanos.inami.data.internal.ItunesLookup
import com.tanos.inami.data.internal.SoulseekMatching
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.StreamSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton
import dagger.Lazy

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
    private val soulseek: Lazy<SoulseekRepository>,
    private val downloads: DownloadRepository,
    private val settings: SettingsRepository,
    private val itunesLookup: ItunesLookup,
) {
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

    suspend fun startDownload(track: RemoteTrack, format: DownloadFormat, embedThumbnail: Boolean = true) {
        val current = settings.observeSettings().first()
        if (track.backend == StreamSource.SOULSEEK) {
            val item = track.soulseekItem
            if (item == null) {
                _status.value = "Soulseek download failed: missing search result details"
                return
            }
            downloadSoulseekItem(track.title, item, current.downloadTreeUri)
            return
        }
        if (current.streamLikeDownloadSource != StreamLikeDownloadSource.SOULSEEK) {
            enqueueYtDlp(track, format, embedThumbnail, current.downloadTreeUri)
            return
        }
        _status.value = "Searching Soulseek for \"${track.title}\"..."
        val (normalizedArtist, normalizedTitle) = SoulseekMatching.normalizeArtistTitle(
            track.artist.orEmpty(),
            track.title,
        )
        Log.i(TAG, "Normalized \"${track.artist.orEmpty()}\" / \"${track.title}\" -> \"$normalizedArtist\" / \"$normalizedTitle\"")
        val verified = runCatching { itunesLookup.verify(normalizedArtist, normalizedTitle) }.getOrNull()
        val searchArtist = verified?.first ?: normalizedArtist
        val searchTitle = verified?.second ?: normalizedTitle
        if (verified != null) {
            Log.i(TAG, "iTunes verified -> \"$searchArtist\" / \"$searchTitle\"")
        }
        val ranked = runCatching {
            soulseek.get().rankMatches(searchArtist, searchTitle, preferLossless = format == DownloadFormat.FLAC)
        }.getOrElse { SoulseekRanked("", emptyList(), null) }
        val best = ranked.best
        if (best != null) {
            downloadSoulseekItem(track.title, best, current.downloadTreeUri)
            return
        }
        _picker.value = SoulseekPickerState(
            track = track,
            format = format,
            embedThumbnail = embedThumbnail,
            query = ranked.query.ifBlank { SoulseekMatching.buildQuery(searchArtist, searchTitle) },
            items = ranked.items,
            isSearching = false,
        )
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
    ) {
        val tree = downloadTreeUri?.takeIf { it.isNotBlank() }
        if (tree == null) {
            _status.value = "Choose a download folder in Settings to use yt-dlp"
            return
        }
        runCatching {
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
        }
    }

    private companion object {
        const val TAG = "Soulseek"
    }
}
