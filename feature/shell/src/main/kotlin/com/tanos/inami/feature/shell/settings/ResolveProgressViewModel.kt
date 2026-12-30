package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.PlaylistResolveController
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.ResolveItem
import com.tanos.inami.data.ResolveLogEntry
import com.tanos.inami.data.ResolveRetryPickerState
import com.tanos.inami.data.ResolveStatus
import com.tanos.inami.model.RemoteTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ResolveProgressViewModel @Inject constructor(
    private val controller: PlaylistResolveController,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    val status: StateFlow<ResolveStatus> = controller.status

    val downloadsEnabled: StateFlow<Boolean> = settingsRepository.observeSettings()
        .map { it.resolveImportDownloadsEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val items: StateFlow<List<ResolveItem>> = controller.items
    val logs: StateFlow<List<ResolveLogEntry>> = controller.logs
    val retryPicker: StateFlow<ResolveRetryPickerState?> = controller.retryPicker

    fun retry(itemId: Int) = controller.openRetryPicker(itemId)

    fun retryUnresolved() = controller.retryUnresolved()

    fun stop() = controller.stop()

    fun searchPicker(query: String) = controller.searchRetryPicker(query)

    fun pick(itemId: Int, candidate: RemoteTrack) = controller.retryWith(itemId, candidate)

    fun dismissPicker() = controller.dismissRetryPicker()
}
