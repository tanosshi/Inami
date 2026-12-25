package com.tanos.inami.feature.shell.settings.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.MusicRepository
import com.tanos.inami.data.ScanState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn

internal data class LibraryFolders(val songs: Int, val addedFolders: Int, val scan: ScanState)

@HiltViewModel
internal class LibrarySettingsViewModel @Inject constructor(music: MusicRepository, library: LibraryRepository) : ViewModel() {
    /** Null until the songs were counted. */
    val folders: StateFlow<LibraryFolders?> = combine(
        music.observeSongCount().distinctUntilChanged(),
        library.observeSafTrees(),
        library.observeScanState(),
    ) { songs, trees, scan -> LibraryFolders(songs, trees.size, scan) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
