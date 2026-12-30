package com.tanos.inami.feature.shell.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.DeviceDeleteRequests
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RecyclingBinViewModel @Inject constructor(
    private val recyclingBin: RecyclingBinRepository,
    private val deviceDelete: DeviceDeleteRequests,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    /** Null until the bin was read, so a full bin never looks empty for a moment. */
    val songs: StateFlow<List<Song>?> =
        recyclingBin.observeRecycled()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun restore(songId: Long) {
        viewModelScope.launch { recyclingBin.restore(listOf(songId)) }
    }

    fun purge(songId: Long) = deviceDelete.delete(listOf(songId))

    fun restoreAll() {
        viewModelScope.launch { recyclingBin.restore(songs.value.orEmpty().map { it.id }) }
    }

    fun emptyNow() = deviceDelete.delete(songs.value.orEmpty().map { it.id })

    fun grantFolderAccess(treeUri: String) {
        viewModelScope.launch { runCatching { libraryRepository.addSafTree(treeUri) } }
    }
}
