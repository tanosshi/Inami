package com.tanos.inami.feature.shell.settings

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.RecyclingBinRepository
import com.tanos.inami.data.RecyclingBinRepository.SystemDeleteOutcome
import com.tanos.inami.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RecyclingBinViewModel @Inject constructor(
    private val recyclingBin: RecyclingBinRepository,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    /** A system delete-consent prompt the screen must launch. */
    data class PendingDeleteConsent(
        val intentSender: IntentSender,
        val songIds: List<Long>,
        val remainingIds: List<Long>,
    )

    val songs: StateFlow<List<Song>> =
        recyclingBin.observeRecycled()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _pendingConsent = MutableStateFlow<PendingDeleteConsent?>(null)
    val pendingConsent: StateFlow<PendingDeleteConsent?> = _pendingConsent.asStateFlow()

    fun restore(songId: Long) {
        viewModelScope.launch { recyclingBin.restore(listOf(songId)) }
    }

    fun purge(songId: Long) {
        deleteFromDevice(listOf(songId))
    }

    fun restoreAll() {
        viewModelScope.launch { recyclingBin.restore(songs.value.map { it.id }) }
    }

    fun emptyNow() {
        deleteFromDevice(songs.value.map { it.id })
    }

    /** Result of the system consent prompt launched for [pendingConsent]. */
    fun onConsentResult(granted: Boolean) {
        val pending = _pendingConsent.value ?: return
        _pendingConsent.value = null
        viewModelScope.launch {
            recyclingBin.onDeleteConsent(pending.songIds, granted)
            // API 29 issues one consent per item — keep going through the rest.
            if (granted && pending.remainingIds.isNotEmpty()) {
                requestDeleteFromDevice(pending.remainingIds)
            }
        }
    }

    fun grantFolderAccess(treeUri: String) {
        viewModelScope.launch { runCatching { libraryRepository.addSafTree(treeUri) } }
    }

    private fun deleteFromDevice(songIds: List<Long>) {
        viewModelScope.launch { requestDeleteFromDevice(songIds) }
    }

    private suspend fun requestDeleteFromDevice(songIds: List<Long>) {
        if (songIds.isEmpty()) return
        when (val outcome = recyclingBin.deleteFromDevice(songIds)) {
            is SystemDeleteOutcome.RequiresConsent -> _pendingConsent.value = PendingDeleteConsent(
                intentSender = outcome.intentSender,
                songIds = outcome.pendingIds,
                remainingIds = outcome.remainingIds,
            )
            is SystemDeleteOutcome.Completed -> Unit
        }
    }
}
