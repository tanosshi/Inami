package com.tanos.inami.feature.streaming.download

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloadRepository: DownloadRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val titles = MutableStateFlow<Map<String, String>>(emptyMap())

    private val retryPayloads = MutableStateFlow<Map<String, RetryPayload>>(emptyMap())

    private val ytDlpStatus = MutableStateFlow<YtDlpStatus>(YtDlpStatus.Unknown)
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<DownloadsUiState> =
        combine(
            downloadRepository.observeAllDownloads(),
            settingsRepository.observeSettings(),
            titles,
            ytDlpStatus,
            message,
        ) { downloads, settings, titleMap, status, msg ->
            DownloadsUiState(
                items = downloads.toSortedItems(titleMap),
                downloadTreeUri = settings.downloadTreeUri,
                defaultFormat = settings.defaultDownloadFormat,
                allowLossyToFlac = settings.allowLossyToFlac,
                ytDlp = status,
                message = msg,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = DownloadsUiState(),
        )

    fun download(track: RemoteTrack, format: DownloadFormat, embedThumbnail: Boolean = true) {
        viewModelScope.launch {
            val settings = currentSettings()
            val tree = settings.downloadTreeUri
            if (tree.isNullOrBlank()) {
                message.value = "Pick a download folder in Settings first."
                return@launch
            }
            if (format == DownloadFormat.FLAC && !settings.allowLossyToFlac) {
                message.value =
                    "FLAC requested. Lossy sources will download as-is unless \"Allow lossy to FLAC\" is on."
            }
            val request = DownloadRequest(
                track = track,
                format = format,
                destTreeUri = tree,
                embedThumbnail = embedThumbnail,
            )
            val id = downloadRepository.enqueue(request)
            titles.value = titles.value + (id to track.title)
            retryPayloads.value = retryPayloads.value + (id to RetryPayload(track, format, embedThumbnail))
            message.value = "Queued \"${track.title}\""
        }
    }

    fun cancel(id: String) {
        viewModelScope.launch { downloadRepository.cancel(id) }
    }

    fun retry(id: String) {
        val payload = retryPayloads.value[id] ?: run {
            message.value = "Nothing to retry."
            return
        }
        download(payload.track, payload.format, payload.embedThumbnail)
    }

    fun updateYtDlp() {
        if (ytDlpStatus.value is YtDlpStatus.Updating) return
        ytDlpStatus.value = YtDlpStatus.Updating
        viewModelScope.launch {
            // TODO: DownloadRepository.updateYtDlp() invokes the youtubedl-android native
            // this branch reports it gracefully rather than crashing.
            when (val result = downloadRepository.updateYtDlp()) {
                is DownloadState.Completed -> {
                    ytDlpStatus.value = YtDlpStatus.Updated("yt-dlp is up to date")
                    message.value = "yt-dlp updated"
                }

                is DownloadState.Failed -> {
                    ytDlpStatus.value = YtDlpStatus.Error(result.reason)
                    message.value = "yt-dlp update failed: ${result.reason}"
                }

                DownloadState.Cancelled -> ytDlpStatus.value = YtDlpStatus.Unknown
                DownloadState.Queued, is DownloadState.Running -> ytDlpStatus.value = YtDlpStatus.Updating
            }
        }
    }

    fun consumeMessage() {
        message.value = null
    }

    private suspend fun currentSettings(): AppSettings =
        settingsRepository.observeSettings().first()

    private fun Map<String, DownloadState>.toSortedItems(titleMap: Map<String, String>): List<DownloadItem> =
        map { (id, state) -> DownloadItem(id = id, title = titleMap[id] ?: id, state = state) }
            .sortedBy { it.state.sortKey() }

    private fun DownloadState.sortKey(): Int = when (this) {
        is DownloadState.Running -> 0
        DownloadState.Queued -> 1
        is DownloadState.Failed -> 2
        DownloadState.Cancelled -> 3
        is DownloadState.Completed -> 4
    }

    private data class RetryPayload(
        val track: RemoteTrack,
        val format: DownloadFormat,
        val embedThumbnail: Boolean,
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
