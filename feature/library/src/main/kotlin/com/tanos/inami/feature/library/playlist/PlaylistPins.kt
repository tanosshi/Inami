package com.tanos.inami.feature.library.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tanos.inami.data.CrossSyncPlaylistLink
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.model.PlaylistShelf
import com.tanos.inami.model.playlistShelfKey
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Pins and last plays, found under either name of a playlist that is both on this phone and online. */
internal class PlaylistPins(
    private val shelf: PlaylistShelf = PlaylistShelf(),
    links: List<CrossSyncPlaylistLink> = emptyList(),
    copies: Map<Long, String> = emptyMap(),
) {
    private val onlineByLocal: Map<String, String>
    private val localByOnline: Map<String, String>
    private val places = shelf.pins.withIndex().associate { (index, key) -> key to index }

    init {
        val pairs = copies.map { (local, online) -> local.toString() to playlistShelfKey(online) } +
            links.map { it.localPlaylistId.toString() to playlistShelfKey(it.remotePlaylistId) }
        onlineByLocal = pairs.toMap()
        localByOnline = pairs.associate { (local, online) -> online to local }
    }

    val order: List<String> get() = shelf.pins

    /** Every name of the playlist, the given one first. */
    fun keysOf(id: String): List<String> {
        val key = playlistShelfKey(id)
        return listOfNotNull(key, onlineByLocal[key] ?: localByOnline[key]).distinct()
    }

    fun placeOf(id: String): Int? = keysOf(id).mapNotNull(places::get).minOrNull()

    fun isPinned(id: String): Boolean = placeOf(id) != null

    fun lastPlayedSec(id: String): Long? = keysOf(id).mapNotNull(shelf.lastPlayedSec::get).maxOrNull()
}

/** The id [PlaylistPins] knows this entry by. */
internal val PlaylistListItem.pinId: String
    get() = when (this) {
        is PlaylistListItem.Local -> playlist.id.toString()
        is PlaylistListItem.Online -> playlist.id
    }

internal fun PlaylistTabItem.isPinned(pins: PlaylistPins): Boolean = when (this) {
    is PlaylistListItem -> pins.isPinned(pinId)
    is LikedSongsItem -> sides.any { pins.isPinned(it.item.pinId) }
}

internal fun PlaylistTabItem.lastPlayedSec(pins: PlaylistPins): Long? = when (this) {
    is PlaylistListItem -> pins.lastPlayedSec(pinId)
    is LikedSongsItem -> sides.mapNotNull { pins.lastPlayedSec(it.item.pinId) }.maxOrNull()
}

@HiltViewModel
internal class PlaylistPinsViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
) : ViewModel() {
    val pins: StateFlow<PlaylistPins> = combine(
        playlistRepository.observePlaylistShelf(),
        playlistRepository.observeCrossSyncLinks(),
        playlistRepository.observeOnlineCopies(),
        ::PlaylistPins,
    )
        .catch { emit(PlaylistPins()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistPins())

    fun toggle(id: String) {
        val current = pins.value
        viewModelScope.launch { playlistRepository.setPlaylistPinned(current.keysOf(id), pinned = !current.isPinned(id)) }
    }
}
