package com.tanos.inami.feature.shell.storage

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.DeviceDeleteRequests
import com.tanos.inami.data.DeviceDeleteResult
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StorageSenseRepository
import com.tanos.inami.model.CacheLimits
import com.tanos.inami.model.ForgottenQuery
import com.tanos.inami.model.ForgottenSort
import com.tanos.inami.model.ForgottenTracksResult
import com.tanos.inami.model.ForgottenWindow
import com.tanos.inami.model.StorageCleanTarget
import com.tanos.inami.model.StorageSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StorageUiState(
    val measuring: Boolean = true,
    val snapshot: StorageSnapshot? = null,
    val measureError: Boolean = false,
    val cleaning: Set<StorageCleanTarget> = emptySet(),
    val forgotten: ForgottenUiState = ForgottenUiState(),
)

data class ForgottenUiState(
    val loading: Boolean = true,
    val query: ForgottenQuery = ForgottenQuery(),
    val result: ForgottenTracksResult? = null,
    val failed: Boolean = false,
    val selected: Set<Long> = emptySet(),
    val busy: Boolean = false,
) {
    val selectedBytes: Long
        get() = result?.tracks?.filter { it.songId in selected }?.sumOf { it.sizeBytes } ?: 0L
}

sealed interface StorageMessage {
    data class Freed(val bytes: Long, val failed: Int) : StorageMessage
    data class Kept(val count: Int) : StorageMessage
    data class Recycled(val count: Int) : StorageMessage
    data class Deleted(val count: Int, val failed: Int) : StorageMessage
    data object DeleteDeclined : StorageMessage
    data object Failed : StorageMessage
}

@HiltViewModel
class StorageViewModel @Inject constructor(
    private val repository: StorageSenseRepository,
    private val recyclingBin: RecyclingBinRepository,
    private val deviceDelete: DeviceDeleteRequests,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(StorageUiState())
    val state: StateFlow<StorageUiState> = mutableState.asStateFlow()

    private val messageChannel = Channel<StorageMessage>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    val recycleBinEnabled: StateFlow<Boolean> = settingsRepository.observeSettings()
        .map { it.libraryDisplay.recycleBinEnabled }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val cacheLimits: StateFlow<CacheLimits?> = settingsRepository.observeSettings()
        .map { it.cacheLimits }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setCacheLimits(limits: CacheLimits) {
        viewModelScope.launch {
            settingsRepository.setCacheLimits(limits)
            // The caches shrink in the background; measured right away the page would still show the old size.
            delay(SHRINK_SETTLE_MS)
            refresh()
        }
    }

    private var measureJob: Job? = null
    private var forgottenJob: Job? = null
    private var cleanJob: Job? = null
    private var awaitingDelete = false

    init {
        refresh()
        viewModelScope.launch {
            deviceDelete.results.collect { result ->
                if (!awaitingDelete) return@collect
                awaitingDelete = false
                when (result) {
                    DeviceDeleteResult.Declined -> messageChannel.send(StorageMessage.DeleteDeclined)
                    is DeviceDeleteResult.Finished -> {
                        messageChannel.send(StorageMessage.Deleted(result.deleted, result.failed))
                        mutableState.update { it.copy(forgotten = it.forgotten.copy(selected = emptySet())) }
                    }
                }
                mutableState.update { it.copy(forgotten = it.forgotten.copy(busy = false)) }
                refresh()
            }
        }
    }

    /** Latest wins: a new request cancels the measurement still running. */
    fun refresh() {
        measureJob?.cancel()
        measureJob = viewModelScope.launch {
            mutableState.update { it.copy(measuring = true, measureError = false) }
            try {
                val snapshot = repository.measure()
                mutableState.update { it.copy(measuring = false, snapshot = snapshot) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.update { it.copy(measuring = false, measureError = true) }
            }
        }
        loadForgotten()
    }

    fun clean(targets: Set<StorageCleanTarget>) {
        if (targets.isEmpty() || cleanJob?.isActive == true) return
        cleanJob = viewModelScope.launch {
            mutableState.update { it.copy(cleaning = targets) }
            try {
                val result = repository.clean(targets)
                messageChannel.send(
                    if (result.failed.size == targets.size) StorageMessage.Failed
                    else StorageMessage.Freed(result.freedBytes, failed = result.failed.size),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                messageChannel.send(StorageMessage.Failed)
            } finally {
                mutableState.update { it.copy(cleaning = emptySet()) }
            }
            refresh()
        }
    }

    fun emptyRecyclingBin() {
        viewModelScope.launch {
            val ids = repository.recycledSongIds()
            if (ids.isNotEmpty()) requestDeviceDelete(ids)
        }
    }

    /** The system prompt is app-wide and modal; while another screen's prompt is open, report instead of queueing. */
    private suspend fun requestDeviceDelete(ids: List<Long>) {
        if (deviceDelete.pending.value != null) {
            messageChannel.send(StorageMessage.Failed)
            return
        }
        awaitingDelete = true
        deviceDelete.delete(ids)
    }

    fun setWindow(window: ForgottenWindow) = updateQuery { copy(window = window) }

    fun setSort(sort: ForgottenSort) = updateQuery { copy(sort = sort) }

    fun setIncludePlaylistTracks(include: Boolean) = updateQuery { copy(includePlaylistTracks = include) }

    fun setOnlyDownloaded(only: Boolean) = updateQuery { copy(onlyDownloadedByInami = only) }

    fun toggleSelected(songId: Long) = updateForgotten {
        copy(selected = if (songId in selected) selected - songId else selected + songId)
    }

    fun selectAll() = updateForgotten {
        copy(selected = result?.tracks?.mapTo(HashSet()) { it.songId }.orEmpty())
    }

    fun clearSelection() = updateForgotten { copy(selected = emptySet()) }

    fun keepSelected() = runOnSelection { ids ->
        repository.keep(ids)
        messageChannel.send(StorageMessage.Kept(ids.size))
        clearSelection()
        loadForgotten()
    }

    fun resetKept() {
        viewModelScope.launch {
            repository.resetKept()
            loadForgotten()
        }
    }

    /** Hidden in the recycling bin first, files kept until the bin empties. Without a bin, Android asks to delete. */
    fun recycleSelected(binEnabled: Boolean) = runOnSelection { ids ->
        if (binEnabled) {
            recyclingBin.recycle(ids.toList())
            messageChannel.send(StorageMessage.Recycled(ids.size))
            clearSelection()
            refresh()
        } else {
            requestDeviceDelete(ids.toList())
        }
    }

    fun deleteSelected() = runOnSelection { ids -> requestDeviceDelete(ids.toList()) }

    private fun runOnSelection(action: suspend (Set<Long>) -> Unit) {
        val forgotten = mutableState.value.forgotten
        if (forgotten.busy || forgotten.selected.isEmpty()) return
        val ids = forgotten.selected
        viewModelScope.launch {
            updateForgotten { copy(busy = true) }
            try {
                action(ids)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                awaitingDelete = false
                messageChannel.send(StorageMessage.Failed)
            } finally {
                if (!awaitingDelete) updateForgotten { copy(busy = false) }
            }
        }
    }

    private fun updateQuery(transform: ForgottenQuery.() -> ForgottenQuery) {
        val current = mutableState.value.forgotten.query
        val next = current.transform()
        if (next == current) return
        updateForgotten { copy(query = next, selected = emptySet()) }
        loadForgotten()
    }

    private fun loadForgotten() {
        forgottenJob?.cancel()
        val query = mutableState.value.forgotten.query
        forgottenJob = viewModelScope.launch {
            updateForgotten { copy(loading = true, failed = false) }
            try {
                val result = repository.forgottenTracks(query)
                val visible = result.tracks.mapTo(HashSet()) { it.songId }
                updateForgotten { copy(loading = false, result = result, selected = selected.filterTo(HashSet()) { it in visible }) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                updateForgotten { copy(loading = false, failed = true) }
            }
        }
    }

    private fun updateForgotten(transform: ForgottenUiState.() -> ForgottenUiState) {
        mutableState.update { it.copy(forgotten = it.forgotten.transform()) }
    }

    private companion object {
        const val SHRINK_SETTLE_MS = 1_500L
    }
}
