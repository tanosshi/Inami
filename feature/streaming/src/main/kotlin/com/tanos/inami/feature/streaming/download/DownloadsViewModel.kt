package com.tanos.inami.feature.streaming.download

import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.DownloadFolderAccess
import java.util.Optional
import kotlin.jvm.optionals.getOrNull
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
import com.tanos.inami.model.effectiveDownloadSource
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
    private val soulseekController: Optional<SoulseekDownloadController>,
    private val downloadFolder: DownloadFolderAccess,
) : ViewModel() {

    private val titles = MutableStateFlow<Map<String, String>>(emptyMap())

    private val retryPayloads = MutableStateFlow<Map<String, RetryPayload>>(emptyMap())

    private val preparing = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val message = MutableStateFlow<String?>(null)
    private val activityStatus = MutableStateFlow<String?>(null)
    private val feedback = combine(message, activityStatus, downloadFolder.problem) { msg, status, folderProblem ->
        DownloadFeedback(message = msg, activityStatus = status, folderProblem = folderProblem)
    }

    val uiState: StateFlow<DownloadsUiState> =
        combine(
            downloadRepository.observeAllDownloads(),
            settingsRepository.observeSettings(),
            titles,
            feedback,
            downloadRepository.observeMeteredNetwork(),
        ) { downloads, settings, titleMap, currentFeedback, metered ->
            DownloadsUiState(
                items = downloads.toSortedItems(titleMap),
                loaded = true,
                wifiOnly = settings.downloadOnWifiOnly,
                onMeteredNetwork = metered,
                maxConcurrentDownloads = settings.maxConcurrentDownloads,
                downloadTreeUri = settings.downloadTreeUri,
                folderProblem = currentFeedback.folderProblem,
                defaultFormat = settings.defaultDownloadFormat,
                allowLossyToFlac = settings.allowLossyToFlac,
                animationSpeed = settings.animationSpeed,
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

    /** Downloads in the preferred format unless a retry names the one it had. */
    fun download(track: RemoteTrack, format: DownloadFormat? = null, embedThumbnail: Boolean = true) {
        // A Soulseek search runs before anything is queued; repeated taps meanwhile would start parallel searches.
        if (!preparing.add(track.sourceUrl)) return
        activityStatus.value = "Preparing \"${track.title}\"..."
        message.value = "Preparing download..."
        viewModelScope.launch {
            try {
                startDownload(track, format, embedThumbnail)
            } finally {
                preparing.remove(track.sourceUrl)
            }
        }
    }

    private suspend fun startDownload(track: RemoteTrack, requested: DownloadFormat?, embedThumbnail: Boolean) {
        val settings = currentSettings()
        val format = requested ?: settings.defaultDownloadFormat
        val formatName = format.name
        val soulseek = soulseekController.getOrNull()
        if (soulseek != null && (track.backend == StreamSource.SOULSEEK || settings.effectiveDownloadSource == StreamLikeDownloadSource.SOULSEEK)) {
            // Soulseek tells how it goes by itself; the last line here must not go on saying "Preparing".
            message.value = null
            soulseek.startDownload(track, format, embedThumbnail)
            return
        }
        val tree = downloadFolder.usableFolder(settings.downloadTreeUri)
        if (tree == null) {
            val status = (downloadFolder.problem.value ?: DownloadFolderProblem.NO_ACCESS).message
            activityStatus.value = status
            message.value = status
            return
        }
        val request = DownloadRequest(
            track = track,
            format = format,
            destTreeUri = tree,
            embedThumbnail = embedThumbnail,
        )
        runCatching { downloadRepository.enqueueOnce(request) }
            .onSuccess { id ->
                val alreadyWatched = id in titles.value
                titles.value = titles.value + (id to track.title)
                retryPayloads.value = retryPayloads.value + (id to RetryPayload(track, format, embedThumbnail))
                activityStatus.value =
                    "$formatName request accepted for \"${track.title}\". Waiting for yt-dlp to start..."
                message.value = "$formatName download accepted for \"${track.title}\""
                if (!alreadyWatched) monitorDownload(id, track.title, format)
            }
            .onFailure { error ->
                val status = "Could not start $formatName download: ${error.userMessage ?: error.javaClass.simpleName}"
                activityStatus.value = status
                message.value = status
            }
    }

    fun downloadToFolder(
        track: RemoteTrack,
        folderUri: String,
        format: DownloadFormat? = null,
        embedThumbnail: Boolean = true,
    ) {
        viewModelScope.launch {
            downloadFolder.choose(folderUri)
            download(track, format, embedThumbnail)
        }
    }

    fun cancel(id: String) {
        viewModelScope.launch { downloadRepository.cancel(id) }
    }

    fun clearCompleted() {
        viewModelScope.launch { downloadRepository.clearCompleted() }
    }

    fun pause(id: String) {
        viewModelScope.launch {
            if (!downloadRepository.pause(id)) message.value = "This download can't be paused. Cancel it and start it again instead."
        }
    }

    fun resume(id: String) {
        viewModelScope.launch { downloadRepository.resume(id) }
    }

    fun pauseAll() {
        val count = uiState.value.items.count { it.state.isPausable }
        viewModelScope.launch {
            downloadRepository.pauseAll()
            message.value = if (count == 1) "Paused 1 download" else "Paused $count downloads"
        }
    }

    fun resumeAll() {
        viewModelScope.launch { downloadRepository.resumeAll() }
    }

    fun cancelAll() {
        val count = uiState.value.items.count { it.state.isPausable || it.state == DownloadState.Paused }
        viewModelScope.launch {
            downloadRepository.cancelAll()
            message.value = if (count == 1) "Stopped 1 download" else "Stopped $count downloads"
        }
    }

    fun retryFailed() {
        viewModelScope.launch {
            val started = downloadRepository.retryFailed()
            message.value = when (started) {
                0 -> "Nothing could be retried. Start those songs again from search."
                1 -> "Retrying 1 download"
                else -> "Retrying $started downloads"
            }
        }
    }

    fun useMobileData() {
        soulseekController.getOrNull()?.useMobileData()
        viewModelScope.launch { downloadRepository.useMobileData() }
    }

    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDownloadOnWifiOnly(enabled) }
    }

    fun setMaxConcurrentDownloads(value: Int) {
        viewModelScope.launch { settingsRepository.setMaxConcurrentDownloads(value) }
    }

    fun setDefaultFormat(format: DownloadFormat) {
        viewModelScope.launch { settingsRepository.setDefaultDownloadFormat(format) }
    }

    fun setDownloadFolder(folderUri: String) {
        viewModelScope.launch { downloadFolder.choose(folderUri) }
    }

    fun retry(id: String) {
        viewModelScope.launch {
            if (downloadRepository.retry(id)) return@launch
            val payload = retryPayloads.value[id] ?: run {
                message.value = "Nothing to retry. Start the song again from search."
                return@launch
            }
            download(payload.track, payload.format, payload.embedThumbnail)
        }
    }

    /** The folder can change outside Inami, such as in a file manager. */
    fun refreshFolder() {
        viewModelScope.launch { downloadFolder.check() }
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
                        DownloadState.Queued, DownloadState.Paused, is DownloadState.Running -> Unit
                    }
                    state is DownloadState.Queued || state is DownloadState.Running || state is DownloadState.Paused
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
        DownloadState.Paused -> "Paused \"$title\""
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
                waitsForWifi = record.waitsForWifi,
            )
        }
            .sortedBy { it.state.sortKey() }

    private fun DownloadState.sortKey(): Int = when (this) {
        is DownloadState.Running -> 0
        DownloadState.Queued -> 1
        DownloadState.Paused -> 2
        is DownloadState.WaitingForPermission -> 3
        is DownloadState.Failed -> 4
        DownloadState.Cancelled -> 5
        is DownloadState.Completed -> 6
    }

    private data class RetryPayload(
        val track: RemoteTrack,
        val format: DownloadFormat,
        val embedThumbnail: Boolean,
    )

    private data class DownloadFeedback(
        val message: String?,
        val activityStatus: String?,
        val folderProblem: DownloadFolderProblem?,
    )

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
