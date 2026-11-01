package com.tanos.inami.data

import com.tanos.inami.model.MediaItemSpec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

enum class FakeArtworkMode { NONE, PER_ALBUM, PER_SONG }

data class FakeLibraryConfig(
    val songCount: Int,
    val artworkMode: FakeArtworkMode = FakeArtworkMode.PER_ALBUM,
    val artworkSizePx: Int = 512,
    val listeningHistory: Boolean = true,
    val playlists: Boolean = true,
    val unicodeTitles: Boolean = true,
)

data class FakeLibraryStats(
    val songs: Int = 0,
    val albums: Int = 0,
    val artists: Int = 0,
    val genres: Int = 0,
    val playlists: Int = 0,
    val plays: Int = 0,
    val artworkFiles: Int = 0,
    val artworkBytes: Long = 0,
)

sealed interface PerfLabJob {
    data object Idle : PerfLabJob

    data class Running(val action: String, val phase: String, val done: Int, val total: Int) : PerfLabJob {
        val fraction: Float? get() = if (total <= 0) null else (done.toFloat() / total).coerceIn(0f, 1f)
    }

    data class Finished(val message: String, val elapsedMs: Long) : PerfLabJob

    data class Failed(val message: String) : PerfLabJob
}

data class QueryBenchmarkResult(
    val name: String,
    val medianMs: Double,
    val p95Ms: Double,
    val maxMs: Double,
    val rows: Int,
)

/** Testers-build tools that stress the real library code paths with generated data. */
interface PerfLab {
    val job: StateFlow<PerfLabJob>

    val stats: Flow<FakeLibraryStats>

    /** Runs in the application scope, so it keeps going when the lab screen closes. */
    fun generate(config: FakeLibraryConfig)

    /** Removes the newest [count] fake songs, or every fake row and file when [count] is null. */
    fun remove(count: Int?)

    fun cancel()

    suspend fun benchmarkQueries(rounds: Int, onProgress: (done: Int, total: Int) -> Unit): List<QueryBenchmarkResult>

    suspend fun randomFakeQueue(limit: Int): List<MediaItemSpec>

    suspend fun fakeArtworkFiles(limit: Int): List<File>
}
