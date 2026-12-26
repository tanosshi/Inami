package com.tanos.inami.feature.library.servers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.ServerLibraryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.model.ServerLibraryMode
import com.tanos.inami.model.ServerLibraryStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ServerLibraryViewModel @Inject constructor(
    private val repository: ServerLibraryRepository,
    private val downloadFolder: DownloadFolderAccess,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    private val statuses = HashMap<String, StateFlow<ServerLibraryStatus?>>()

    /** Where the folder picker opens. */
    val currentDownloadFolder: StateFlow<String?> = settingsRepository.observeSettings().map { it.downloadTreeUri }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Null until it has been read. */
    fun status(sourceId: String): StateFlow<ServerLibraryStatus?> = statuses.getOrPut(sourceId) {
        repository.observe(sourceId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    }

    fun setMode(sourceId: String, mode: ServerLibraryMode) = repository.setMode(sourceId, mode)

    fun syncNow(sourceId: String) = repository.syncNow(sourceId)

    fun onDownloadFolderChosen(sourceId: String, treeUri: String) {
        viewModelScope.launch {
            downloadFolder.choose(treeUri)
            repository.syncNow(sourceId)
        }
    }
}
