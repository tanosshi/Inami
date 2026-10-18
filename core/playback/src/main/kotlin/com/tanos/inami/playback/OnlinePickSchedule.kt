package com.tanos.inami.playback

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Where each Smart Shuffle online pick plays: right after its anchor song in the shuffle order. The mixer works
 * on the app's media controller while the shuffle order lives in the playback service, so both share this.
 * Keys and anchors are media IDs.
 */
@Singleton
class OnlinePickSchedule @Inject constructor() {
    private val anchors = MutableStateFlow<Map<String, String>>(emptyMap())
    val anchorsByPick: StateFlow<Map<String, String>> = anchors.asStateFlow()

    fun schedule(pickMediaId: String, anchorMediaId: String) = anchors.update { it + (pickMediaId to anchorMediaId) }

    fun remove(pickMediaIds: Collection<String>) {
        if (pickMediaIds.isEmpty()) return
        anchors.update { it - pickMediaIds.toSet() }
    }

    fun clear() {
        anchors.value = emptyMap()
    }
}
