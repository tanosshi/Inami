package com.tanos.inami.feature.streaming.download

import com.tanos.inami.common.userMessage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.DownloadRecord
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.SoulseekDownloadController
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamLikeDownloadSource
import com.tanos.inami.model.StreamSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloadRepository: DownloadRepository,
    private val settingsRepository: SettingsRepository,
    private val soulseekController: SoulseekDownloadController,
) : ViewModel() {

    private val titles = MutableStateFlow<Map<String, String>>(emptyMap())

    private val retryPayloads = MutableStateFlow<Map<String, RetryPayload>>(emptyMap())

    private val ytDlpStatus = MutableStateFlow<YtDlpStatus>(YtDlpStatus.Unknown)
    private val message = MutableStateFlow<String?>(null)
    private val activityStatus = MutableStateFlow<String?>(null)
    private val feedback = combine(message, activityStatus) { msg, status ->
        DownloadFeedback(message = msg, activityStatus = status)
    }

    val uiState: StateFlow<DownloadsUiState> =
        combine(
            downloadRepository.observeAllDownloads(),
            settingsRepository.observeSettings(),
            titles,
            ytDlpStatus,
            feedback,
        ) { downloads, settings, titleMap, status, currentFeedback ->
            DownloadsUiState(
                items = downloads.toSortedItems(titleMap),
                downloadTreeUri = settings.downloadTreeUri,
                defaultFormat = settings.defaultDownloadFormat,
                allowLossyToFlac = settings.allowLossyToFlac,
                animationSpeed = settings.animationSpeed,
                ytDlp = status,
                message = currentFeedback.message,
                activityStatus = currentFeedback.activityStatus,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = DownloadsUiState(),
        )

    val activeDownloadIds: StateFlow<Set<String>> =
        uiState
            .map { state ->
                state.items
                    .asSequence()
                    .filter { item -> item.state is DownloadState.Queued || item.state is DownloadState.Running }
                    .mapTo(linkedSetOf()) { item -> item.id }
            }
            .distinctUntilChanged()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptySet(),
            )

    fun download(track: RemoteTrack, format: DownloadFormat, embedThumbnail: Boolean = true) {
        val formatName = format.name
        activityStatus.value = "Preparing $formatName download for \"${track.title}\"..."
        message.value = "Preparing $formatName download..."
        viewModelScope.launch {
            val settings = currentSettings()
            if (track.backend == StreamSource.SOULSEEK || settings.streamLikeDownloadSource == StreamLikeDownloadSource.SOULSEEK) {
                soulseekController.startDownload(track, format, embedThumbnail)
                return@launch
            }
            val tree = settings.downloadTreeUri
            if (tree.isNullOrBlank()) {
                val status = "Download cannot start: no download folder is configured in Settings."
                activityStatus.value = status
                message.value = status
                return@launch
            }
            val request = DownloadRequest(
                track = track,
                format = format,
                destTreeUri = tree,
                embedThumbnail = embedThumbnail,
            )
            runCatching { downloadRepository.enqueue(request) }
                .onSuccess { id ->
                    titles.value = titles.value + (id to track.title)
                    retryPayloads.value = retryPayloads.value + (id to RetryPayload(track, format, embedThumbnail))
                    activityStatus.value =
                        "$formatName request accepted for \"${track.title}\". Waiting for yt-dlp to start..."
                    message.value = "$formatName download accepted for \"${track.title}\""
                    monitorDownload(id, track.title, format)
                }
                .onFailure { error ->
                    val status = "Could not start $formatName download: ${error.userMessage ?: error.javaClass.simpleName}"
                    activityStatus.value = status
                    message.value = status
                }
        }
    }

    fun downloadToFolder(
        track: RemoteTrack,
        format: DownloadFormat,
        folderUri: String,
        embedThumbnail: Boolean = true,
    ) {
        viewModelScope.launch {
            settingsRepository.setDownloadTreeUri(folderUri)
            download(track, format, embedThumbnail)
        }
    }

    fun cancel(id: String) {
        viewModelScope.launch { downloadRepository.cancel(id) }
    }

    fun clearCompleted() {
        viewModelScope.launch { downloadRepository.clearCompleted() }
    }

    fun retry(id: String) {
        val payload = retryPayloads.value[id] ?: run {
            message.value = "Nothing to retry."
            return
        }
        download(payload.track, payload.format, payload.embedThumbnail)
    }

    fun retryToFolder(id: String, folderUri: String) {
        val payload = retryPayloads.value[id] ?: run {
            message.value = "Nothing to retry."
            return
        }
        viewModelScope.launch {
            settingsRepository.setDownloadTreeUri(folderUri)
            download(payload.track, payload.format, payload.embedThumbnail)
        }
    }

    fun updateYtDlp() {
        if (ytDlpStatus.value is YtDlpStatus.Updating) return
        ytDlpStatus.value = YtDlpStatus.Updating
        viewModelScope.launch {
            when (val result = downloadRepository.updateYtDlp()) {
                is DownloadState.Completed -> {
                    ytDlpStatus.value = YtDlpStatus.Updated("yt-dlp is up to date")
                    message.value = "yt-dlp updated"
                }

                is DownloadState.Failed -> {
                    val userMessage = "Couldn't update yt-dlp. Try again later."
                    ytDlpStatus.value = YtDlpStatus.Error(userMessage)
                    message.value = userMessage
                }

                is DownloadState.WaitingForPermission -> {
                    ytDlpStatus.value = YtDlpStatus.Error(result.reason)
                    message.value = result.reason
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

    private fun monitorDownload(id: String, title: String, format: DownloadFormat) {
        viewModelScope.launch {
            downloadRepository.observeDownload(id)
                .takeWhile { state ->
                    activityStatus.value = state.statusText(title, format)
                    when (state) {
                        is DownloadState.Completed -> message.value = "Saved \"$title\" as ${format.name}"
                        is DownloadState.Failed -> message.value = "Couldn't download \"$title\". ${state.kind.failureHint()}"
                        is DownloadState.WaitingForPermission -> message.value =
                            "${state.reason} ${state.recoveryAction}."
                        DownloadState.Cancelled -> message.value = "Download cancelled: \"$title\""
                        DownloadState.Queued, is DownloadState.Running -> Unit
                    }
                    state is DownloadState.Queued || state is DownloadState.Running
                }
                .collect()
        }
    }

    private fun DownloadState.statusText(title: String, format: DownloadFormat): String = when (this) {
        DownloadState.Queued ->
            "${format.name} request for \"$title\" is queued; yt-dlp has not started yet."
        is DownloadState.Running -> {
            val percent = (progress * 100).toInt().coerceIn(0, 100)
            val eta = etaSeconds.takeIf { it > 0 }?.let { ", ETA ${it}s" }.orEmpty()
            val transfer = buildString {
                if (bytesReceived > 0L) append(", ${formatBytes(bytesReceived)} received")
                if (bytesPerSecond > 0L) append(" at ${formatBytes(bytesPerSecond)}/s")
            }
            val amount = if (totalBytes == null) transfer else ": $percent%$eta$transfer"
            "${phase.label()} \"$title\" as ${format.name}$amount"
        }
        is DownloadState.WaitingForPermission -> "$reason $recoveryAction."
        is DownloadState.Completed -> "Saved \"$title\" as ${format.name} to $libraryUri"
        is DownloadState.Failed -> "Download failed for \"$title\": $reason"
        DownloadState.Cancelled -> "Download cancelled: \"$title\""
    }

    private fun DownloadFailureKind.failureHint(): String = when (this) {
        DownloadFailureKind.NETWORK -> "The connection dropped. Check it and try again."
        DownloadFailureKind.STORAGE_FULL -> "Your storage is full. Free some space and try again."
        DownloadFailureKind.DESTINATION_PERMISSION -> "Inami can't write to the download folder. Choose it again."
        DownloadFailureKind.DESTINATION_EXISTS -> "A file with the same name is already in the download folder."
        DownloadFailureKind.PROCESSING -> "The audio couldn't be converted. Try another format."
        DownloadFailureKind.SOURCE_UNAVAILABLE -> "YouTube removed or region-blocked this upload. Pick another version of the song."
        DownloadFailureKind.UNKNOWN -> "Try again, or pick another version of the song."
    }

    private fun List<DownloadRecord>.toSortedItems(titleMap: Map<String, String>): List<DownloadItem> =
        map { record ->
            DownloadItem(
                id = record.id,
                title = titleMap[record.id] ?: record.title,
                state = record.state,
            )
        }
            .sortedBy { it.state.sortKey() }

    private fun DownloadState.sortKey(): Int = when (this) {
        is DownloadState.Running -> 0
        DownloadState.Queued -> 1
        is DownloadState.WaitingForPermission -> 2
        is DownloadState.Failed -> 3
        DownloadState.Cancelled -> 4
        is DownloadState.Completed -> 5
    }

    private data class RetryPayload(
        val track: RemoteTrack,
        val format: DownloadFormat,
        val embedThumbnail: Boolean,
    )

    private data class DownloadFeedback(
        val message: String?,
        val activityStatus: String?,
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
