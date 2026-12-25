package com.tanos.inami.data.storage

import com.tanos.inami.data.LibraryRepository
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.StorageSenseRepository
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** Knows how much storage Inami uses before anyone opens Settings, without getting in the way of a start. */
class StorageWarmup @Inject constructor(
    private val storage: StorageSenseRepository,
    private val library: LibraryRepository,
) {
    suspend fun run() {
        delay(SETTLE_MS)
        library.observeScanState().first { it !is ScanState.Scanning }
        storage.measureIfOlderThan(Long.MAX_VALUE)
    }

    private companion object {
        /** Long enough for Home, its covers and the first song. */
        const val SETTLE_MS = 8_000L
    }
}
