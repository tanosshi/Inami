package com.tanos.inami.data

import com.tanos.inami.model.CacheLimits
import com.tanos.inami.model.ForgottenQuery
import com.tanos.inami.model.ForgottenTracksResult
import com.tanos.inami.model.LibraryFormatUsage
import com.tanos.inami.model.StorageCleanTarget
import com.tanos.inami.model.StorageSnapshot
import kotlinx.coroutines.flow.StateFlow

/** Measures Inami's footprint and the music library, cleans caches and finds tracks nobody listens to anymore. */
class StorageCleanResult(val freedBytes: Long, val failed: Set<StorageCleanTarget>)

interface StorageSenseRepository {
    /** The last [measure] of this app run; null before the first one and after a clean made it wrong. */
    val latest: StateFlow<StorageSnapshot?>

    /** Walks app folders and queries the library; IO-bound, call off the main thread. */
    suspend fun measure(): StorageSnapshot

    /** Measures unless [latest] is younger than [maxAgeMs]; callers that ask at the same time share one walk. */
    suspend fun measureIfOlderThan(maxAgeMs: Long)

    /** What Inami's own files took at the last [measure], also one of an earlier app run; null before the first. */
    suspend fun lastKnownBytes(): Long?

    /** Runs each target in order; one that fails doesn't stop the others. Database-only targets free 0 bytes. */
    suspend fun clean(targets: Set<StorageCleanTarget>): StorageCleanResult

    suspend fun forgottenTracks(query: ForgottenQuery): ForgottenTracksResult

    /** Hides songs from forgotten tracks until [resetKept]. */
    suspend fun keep(songIds: Collection<Long>)

    suspend fun resetKept()

    /** Library songs per format, without walking any folder; cheap enough for capability checks. */
    suspend fun libraryFormats(): List<LibraryFormatUsage>

    /** Song ids sitting in the recycling bin, which still hold their files until the bin is emptied. */
    suspend fun recycledSongIds(): List<Long>
}

/**
 * One cache another module owns. Modules contribute these into a set so Storage Sense can measure and clear
 * caches it cannot see, such as Media3's stream cache, without depending on their module.
 */
interface StorageCleaner {
    val target: StorageCleanTarget

    suspend fun sizeBytes(): Long

    /** Clears what is safe to clear right now and returns the bytes freed. */
    suspend fun clean(): Long

    /** Keeps this cache within the user's [limits], also when it is above them now. */
    suspend fun limitTo(limits: CacheLimits) = Unit
}
