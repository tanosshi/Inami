package com.tanos.inami.data.history

import com.tanos.inami.data.LastFmImportEstimate
import com.tanos.inami.data.LastFmImportFailure
import com.tanos.inami.data.LastFmImportNetworkPolicy
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmHistoryImportEntity
import com.tanos.inami.database.LastFmHistoryStagingEntity
import com.tanos.inami.network.LastFmApi
import com.tanos.inami.network.LastFmHistoryParseException
import com.tanos.inami.network.LastFmHistoryResponseDto
import com.tanos.inami.network.LastFmProviderException
import com.tanos.inami.network.LastFmRecentTracksPage
import com.tanos.inami.network.LastFmScrobbleRecord
import com.tanos.inami.network.lastfm.LASTFM_PRO_REQUIRED
import com.tanos.inami.network.lastfm.LastFmApiException
import com.tanos.inami.network.lastfm.LastFmApiFactory
import com.tanos.inami.network.toRecentTracksPage
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import retrofit2.Response

@Singleton
class LastFmHistoryImportEngine @Inject constructor(
    private val api: LastFmApi,
    private val dao: LastFmHistoryDao,
    private val archive: LastFmHistoryArchive,
    private val pacer: LastFmRequestPacer,
    private val aggregator: LastFmHistoryAggregator,
) {
    // One run at a time: a quick check and a scheduled download would otherwise fight over the same checkpoint.
    private val runLock = Mutex()

    suspend fun prepare(username: String): LastFmImportEstimate {
        val normalizedUsername = username.requireValidUsername()
        pacer.awaitSlot()
        val page = requestOnce(
            username = normalizedUsername,
            fromEpochSec = null,
            toEpochSec = nowEpochSec(),
            extended = true,
        )
        val total = page.total
        return LastFmImportEstimate(
            username = page.username,
            reportedScrobbles = total,
            estimatedRequests = total?.let { ceil(it / PAGE_SIZE.toDouble()).toInt() },
            estimatedStoredBytes = total?.let { it * ESTIMATED_COMPRESSED_BYTES_PER_RECORD },
        )
    }

    suspend fun runFullImport(
        username: String,
        networkPolicy: LastFmImportNetworkPolicy,
        onProgress: suspend (LastFmHistoryImportEntity) -> Unit = {},
    ): LastFmImportRunResult = runImport(
        username = username,
        networkPolicy = networkPolicy,
        incremental = false,
        onProgress = onProgress,
    )

    suspend fun runIncrementalImport(
        username: String,
        networkPolicy: LastFmImportNetworkPolicy,
        onProgress: suspend (LastFmHistoryImportEntity) -> Unit = {},
    ): LastFmImportRunResult = runImport(
        username = username,
        networkPolicy = networkPolicy,
        incremental = true,
        onProgress = onProgress,
    )

    /**
     * Fetches the scrobbles made since the last download, newest first, without waiting for a running download
     * and with a single retry. Returns null when another run holds the history.
     */
    suspend fun runQuickIncrementalImport(
        username: String,
        networkPolicy: LastFmImportNetworkPolicy,
    ): LastFmImportRunResult? {
        if (!runLock.tryLock()) return null
        return try {
            runImportLocked(username, networkPolicy, requestedIncremental = true, maxRetries = QUICK_MAX_RETRIES, onProgress = {})
        } finally {
            runLock.unlock()
        }
    }

    /** Runs [change] when no download writes to the history any more. Stop the download first. */
    suspend fun afterRuns(change: suspend () -> Unit) = runLock.withLock { change() }

    private suspend fun runImport(
        username: String,
        networkPolicy: LastFmImportNetworkPolicy,
        incremental: Boolean,
        onProgress: suspend (LastFmHistoryImportEntity) -> Unit,
    ): LastFmImportRunResult = runLock.withLock {
        runImportLocked(username, networkPolicy, incremental, MAX_RETRIES, onProgress)
    }

    private suspend fun runImportLocked(
        username: String,
        networkPolicy: LastFmImportNetworkPolicy,
        requestedIncremental: Boolean,
        maxRetries: Int,
        onProgress: suspend (LastFmHistoryImportEntity) -> Unit,
    ): LastFmImportRunResult {
        val normalizedUsername = username.requireValidUsername()
        // A history that was complete once only ever needs the newer scrobbles, even when resumed as a full run.
        val incremental = requestedIncremental || dao.importFor(normalizedUsername)?.wasCompletedBefore() == true
        try {
            archive.recover(normalizedUsername)
            var checkpoint = initialCheckpoint(normalizedUsername, networkPolicy, incremental)
            checkpoint = synchronizeProgress(checkpoint)
            dao.upsertImport(checkpoint)
            onProgress(checkpoint)
            val lowerBoundary = if (incremental) {
                (checkpoint.newestStoredEpochSec ?: 0L).minus(INCREMENTAL_OVERLAP_SECONDS).coerceAtLeast(0L)
            } else {
                0L
            }
            var cursor = checkpoint.backwardCursorEpochSec ?: checkpoint.snapshotUpperEpochSec ?: nowEpochSec()
            val deduplicationBoundary = if (incremental) lowerBoundary else (cursor - 1L).coerceAtLeast(0L)
            val knownKeys = archive.eventKeysSince(normalizedUsername, deduplicationBoundary)
                .associateWithTo(mutableMapOf()) { Long.MAX_VALUE }
            var pageSequence = checkpoint.downloadedCount
            var reachedEnd = false
            var exhausted = false
            // Raised only once the catch-up finishes, so an interrupted one starts again from the same boundary.
            var newestIncremental = checkpoint.newestStoredEpochSec

            while (!reachedEnd && cursor >= lowerBoundary) {
                checkpoint = requireActiveCheckpoint(normalizedUsername, checkpoint)
                val page = requestWithRetry(
                    username = normalizedUsername,
                    fromEpochSec = lowerBoundary.takeIf { incremental },
                    toEpochSec = cursor,
                    checkpoint = checkpoint,
                    maxRetries = maxRetries,
                )
                validatePage(page, normalizedUsername, cursor, checkpoint.snapshotUpperEpochSec)
                if (checkpoint.expectedTotal == null && page.total != null) {
                    checkpoint = checkpoint.copy(expectedTotal = page.total)
                }
                if (page.tracks.isEmpty()) {
                    // Last.fm's total counts a few rows it only ever returns without a date or name. When those are all
                    // that is left the history is done; unreadable rows short of the total are a format problem.
                    val onlyUnreadableTailLeft = checkpoint.expectedTotal
                        ?.let { checkpoint.downloadedCount + page.unreadableCount >= it } ?: true
                    if (page.unreadableCount > 0 && !onlyUnreadableTailLeft) {
                        throw LastFmImportException(LastFmImportFailure.CORRUPT_RESPONSE, true)
                    }
                    reachedEnd = true
                    exhausted = true
                    continue
                }

                val oldestTimestamp = page.tracks.minOf { it.timestampEpochSec }
                val accepted = buildList {
                    page.tracks.forEach { record ->
                        val key = eventKey(normalizedUsername, record)
                        if (record.timestampEpochSec >= lowerBoundary && knownKeys.putIfAbsent(key, record.timestampEpochSec) == null) {
                            add(record)
                        }
                    }
                }
                val staging = accepted.mapIndexed { index, record ->
                    val key = eventKey(normalizedUsername, record)
                    record.toStaging(normalizedUsername, checkpoint.generation, pageSequence, index, key)
                }
                val nextCursor = TimestampCursor.next(cursor, oldestTimestamp, accepted.isEmpty())
                val newestAccepted = accepted.maxOfOrNull { it.timestampEpochSec }
                val oldestAccepted = accepted.minOfOrNull { it.timestampEpochSec }
                val pageCheckpoint = checkpoint.copy(
                    state = STATE_DOWNLOADING,
                    updatedAtEpochMs = System.currentTimeMillis(),
                    backwardCursorEpochSec = nextCursor,
                    newestStoredEpochSec = if (incremental) {
                        checkpoint.newestStoredEpochSec
                    } else {
                        maxNullable(checkpoint.newestStoredEpochSec, newestAccepted)
                    },
                    oldestStoredEpochSec = minNullable(checkpoint.oldestStoredEpochSec, oldestAccepted),
                    retryCount = 0,
                    retryAtEpochMs = null,
                    lastProviderError = null,
                    lastSuccessfulRequestAtEpochMs = System.currentTimeMillis(),
                )
                // Pause or cancel may have landed while the page downloaded; never write over it.
                requireActiveCheckpoint(normalizedUsername, checkpoint)
                val inserted = dao.checkpointPage(pageCheckpoint, staging)
                checkpoint = pageCheckpoint.copy(
                    downloadedCount = pageCheckpoint.downloadedCount + inserted,
                    currentStagingCount = pageCheckpoint.currentStagingCount + inserted,
                )
                pageSequence += maxOf(inserted, 1)
                newestIncremental = maxNullable(newestIncremental, newestAccepted)
                checkpoint = finalizeFullChunks(checkpoint)
                onProgress(checkpoint)
                cursor = nextCursor
                knownKeys.entries.removeAll { (_, timestamp) -> timestamp < cursor - BOUNDARY_MEMORY_SECONDS }

                reachedEnd = when {
                    incremental && oldestTimestamp <= lowerBoundary -> true
                    // The total belongs to the first download; a catch-up runs until it meets the stored history.
                    !incremental && checkpoint.expectedTotal?.let { checkpoint.downloadedCount >= it } == true -> true
                    else -> false
                }
            }

            checkpoint = finalizeTail(checkpoint)
            checkpoint = checkpoint.copy(
                state = STATE_BUILDING,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            dao.upsertImport(checkpoint)
            onProgress(checkpoint)
            aggregator.applyPending(normalizedUsername)
            val verification = archive.verify(normalizedUsername)
            val complete = verification.valid &&
                (incremental || exhausted || checkpoint.expectedTotal.let { it == null || checkpoint.downloadedCount >= it })
            val finalState = if (complete) STATE_COMPLETED else STATE_PARTIAL
            checkpoint = checkpoint.copy(
                state = finalState,
                updatedAtEpochMs = System.currentTimeMillis(),
                completedAtEpochMs = System.currentTimeMillis().takeIf { complete },
                newestStoredEpochSec = if (incremental && complete) newestIncremental else checkpoint.newestStoredEpochSec,
                expectedTotal = if (incremental) {
                    maxOf(checkpoint.expectedTotal ?: 0L, checkpoint.downloadedCount)
                } else {
                    checkpoint.expectedTotal
                },
            )
            dao.upsertImport(checkpoint)
            onProgress(checkpoint)
            return if (complete) {
                LastFmImportRunResult.Completed(checkpoint)
            } else {
                LastFmImportRunResult.Partial(
                    checkpoint = checkpoint,
                    missingRanges = maxOf(1, verification.corruptChunkIndices.size),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (paused: ImportPausedException) {
            return LastFmImportRunResult.Paused(paused.checkpoint)
        } catch (failure: LastFmImportException) {
            persistFailure(normalizedUsername, failure, incremental)
            return LastFmImportRunResult.Failed(failure.failure, failure.canResume)
        } catch (storage: LastFmHistoryStorageException.StorageLow) {
            val failure = LastFmImportException(LastFmImportFailure.STORAGE_LOW, true, storage)
            persistFailure(normalizedUsername, failure, incremental)
            return LastFmImportRunResult.Failed(failure.failure, failure.canResume)
        } catch (storage: LastFmHistoryStorageException.StorageCapReached) {
            val failure = LastFmImportException(LastFmImportFailure.STORAGE_CAP_REACHED, true, storage)
            persistFailure(normalizedUsername, failure, incremental)
            return LastFmImportRunResult.Failed(failure.failure, failure.canResume)
        } catch (storage: LastFmHistoryStorageException) {
            val failure = LastFmImportException(LastFmImportFailure.PERMISSION_OR_FILE_FAILURE, true, storage)
            persistFailure(normalizedUsername, failure, incremental)
            return LastFmImportRunResult.Failed(failure.failure, failure.canResume)
        }
    }

    private suspend fun initialCheckpoint(
        username: String,
        networkPolicy: LastFmImportNetworkPolicy,
        incremental: Boolean,
    ): LastFmHistoryImportEntity {
        val existing = dao.importFor(username)
        val now = System.currentTimeMillis()
        val snapshot = now / 1_000L
        if (existing != null && !incremental && existing.snapshotUpperEpochSec != null && existing.state != STATE_COMPLETED) {
            return existing.copy(
                state = STATE_DOWNLOADING,
                updatedAtEpochMs = now,
                networkPolicy = networkPolicy.name,
                retryAtEpochMs = null,
            )
        }
        if (incremental) {
            if (existing == null || existing.state != STATE_COMPLETED && !existing.wasCompletedBefore()) {
                throw LastFmImportException(LastFmImportFailure.CORRUPT_CHECKPOINT, false)
            }
            return existing.copy(
                state = STATE_DOWNLOADING,
                updatedAtEpochMs = now,
                snapshotUpperEpochSec = snapshot,
                backwardCursorEpochSec = snapshot,
                networkPolicy = networkPolicy.name,
                retryCount = 0,
                retryAtEpochMs = null,
                lastProviderError = null,
            )
        }
        return LastFmHistoryImportEntity(
            username = username,
            accountHash = LastFmHistoryArchive.accountHash(username),
            state = STATE_DOWNLOADING,
            formatVersion = LastFmHistoryArchive.FORMAT_VERSION,
            generation = now,
            startedAtEpochMs = now,
            updatedAtEpochMs = now,
            snapshotUpperEpochSec = snapshot,
            expectedTotal = null,
            downloadedCount = 0,
            newestStoredEpochSec = null,
            oldestStoredEpochSec = null,
            backwardCursorEpochSec = snapshot,
            completedChunkCount = 0,
            currentStagingCount = 0,
            storedBytes = 0,
            networkPolicy = networkPolicy.name,
            retryCount = 0,
            retryAtEpochMs = null,
            lastProviderError = null,
            lastSuccessfulRequestAtEpochMs = null,
            completedAtEpochMs = null,
        )
    }

    private suspend fun synchronizeProgress(checkpoint: LastFmHistoryImportEntity): LastFmHistoryImportEntity {
        val staged = dao.stagingCount(checkpoint.username, checkpoint.generation)
        val finalized = dao.finalizedRecordCount(checkpoint.username)
        return checkpoint.copy(
            downloadedCount = finalized + staged,
            completedChunkCount = dao.chunkCount(checkpoint.username),
            currentStagingCount = staged,
            storedBytes = dao.finalizedBytes(checkpoint.username),
        )
    }

    private suspend fun requireActiveCheckpoint(
        username: String,
        fallback: LastFmHistoryImportEntity,
    ): LastFmHistoryImportEntity {
        val current = dao.importFor(username) ?: fallback
        if (current.state == STATE_PAUSED) throw ImportPausedException(current)
        if (current.state == STATE_CANCELLED) throw LastFmImportException(LastFmImportFailure.CANCELLED, false)
        return current
    }

    private suspend fun finalizeFullChunks(checkpoint: LastFmHistoryImportEntity): LastFmHistoryImportEntity {
        var current = checkpoint
        while (current.currentStagingCount >= LastFmHistoryArchive.CHUNK_RECORD_COUNT) {
            val chunk = archive.finalizeNextChunk(
                username = current.username,
                generation = current.generation,
                chunkIndex = current.completedChunkCount + 1,
                allowPartial = false,
                firstCursorEpochSec = current.snapshotUpperEpochSec,
                lastCursorEpochSec = current.backwardCursorEpochSec,
            ) ?: break
            aggregator.applyChunk(current.username, chunk)
            current = current.copy(
                completedChunkCount = current.completedChunkCount + 1,
                currentStagingCount = current.currentStagingCount - chunk.recordCount,
                storedBytes = current.storedBytes + chunk.compressedBytes,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            dao.upsertImport(current)
        }
        return current
    }

    private suspend fun finalizeTail(checkpoint: LastFmHistoryImportEntity): LastFmHistoryImportEntity {
        if (checkpoint.currentStagingCount == 0) return checkpoint
        val chunk = archive.finalizeNextChunk(
            username = checkpoint.username,
            generation = checkpoint.generation,
            chunkIndex = checkpoint.completedChunkCount + 1,
            allowPartial = true,
            firstCursorEpochSec = checkpoint.snapshotUpperEpochSec,
            lastCursorEpochSec = checkpoint.backwardCursorEpochSec,
        ) ?: return checkpoint
        aggregator.applyChunk(checkpoint.username, chunk)
        return checkpoint.copy(
            completedChunkCount = checkpoint.completedChunkCount + 1,
            currentStagingCount = checkpoint.currentStagingCount - chunk.recordCount,
            storedBytes = checkpoint.storedBytes + chunk.compressedBytes,
            updatedAtEpochMs = System.currentTimeMillis(),
        ).also { dao.upsertImport(it) }
    }

    private suspend fun requestWithRetry(
        username: String,
        fromEpochSec: Long?,
        toEpochSec: Long,
        checkpoint: LastFmHistoryImportEntity,
        maxRetries: Int,
    ): LastFmRecentTracksPage {
        var attempt = checkpoint.retryCount.coerceAtLeast(0)
        while (true) {
            try {
                pacer.awaitSlot()
                return requestOnce(username, fromEpochSec, toEpochSec, extended = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                val classified = classify(error)
                if (!classified.retryable || attempt >= maxRetries) {
                    throw LastFmImportException(classified.failure, classified.retryable, error)
                }
                attempt++
                val backoff = classified.retryAfterMs ?: retryDelayMs(attempt)
                val retryAt = System.currentTimeMillis() + backoff
                requireActiveCheckpoint(username, checkpoint)
                dao.upsertImport(
                    checkpoint.copy(
                        state = STATE_RETRYING,
                        updatedAtEpochMs = System.currentTimeMillis(),
                        retryCount = attempt,
                        retryAtEpochMs = retryAt,
                        lastProviderError = classified.failure.name,
                    ),
                )
                delay(backoff)
            }
        }
    }

    private suspend fun requestOnce(
        username: String,
        fromEpochSec: Long?,
        toEpochSec: Long,
        extended: Boolean,
    ): LastFmRecentTracksPage {
        val response = try {
            api.getHistoryPage(
                user = username,
                limit = PAGE_SIZE,
                page = 1,
                fromEpochSec = fromEpochSec,
                toEpochSec = toEpochSec,
                extended = if (extended) 1 else 0,
            )
        } catch (serialization: SerializationException) {
            if (extended) return requestOnce(username, fromEpochSec, toEpochSec, extended = false)
            throw LastFmHistoryParseException("Last.fm history response could not be decoded")
        }
        return response.requireHistoryBody(username)
    }

    private fun Response<LastFmHistoryResponseDto>.requireHistoryBody(username: String): LastFmRecentTracksPage {
        if (!isSuccessful) {
            val error = errorBody()?.string()?.take(MAX_ERROR_BODY_CHARS)?.let { body ->
                runCatching { LastFmApiFactory.json.decodeFromString<LastFmHistoryResponseDto>(body) }.getOrNull()
            }
            error?.error?.let { throw LastFmProviderException(it, error.message) }
            throw LastFmHttpException(code(), headers()["Retry-After"])
        }
        return body()?.toRecentTracksPage(username)
            ?: throw LastFmHistoryParseException("Empty Last.fm history response")
    }

    private fun validatePage(
        page: LastFmRecentTracksPage,
        username: String,
        cursor: Long,
        snapshot: Long?,
    ) {
        if (!page.username.equals(username, ignoreCase = true)) {
            throw LastFmImportException(LastFmImportFailure.ACCOUNT_CHANGED, false)
        }
        if (page.perPage > PAGE_SIZE || page.page != 1) {
            throw LastFmImportException(LastFmImportFailure.CORRUPT_RESPONSE, false)
        }
        if (page.tracks.any { it.timestampEpochSec > cursor || snapshot != null && it.timestampEpochSec > snapshot }) {
            throw LastFmImportException(LastFmImportFailure.CORRUPT_RESPONSE, false)
        }
        if (page.tracks.zipWithNext().any { (newer, older) -> newer.timestampEpochSec < older.timestampEpochSec }) {
            throw LastFmImportException(LastFmImportFailure.CORRUPT_RESPONSE, false)
        }
    }

    /** A failed catch-up leaves the complete history as it was; only a first download can fail outright. */
    private suspend fun persistFailure(username: String, failure: LastFmImportException, incremental: Boolean) {
        dao.importFor(username)?.let { checkpoint ->
            val keepsCompleted = incremental && checkpoint.wasCompletedBefore()
            dao.upsertImport(
                checkpoint.copy(
                    state = if (keepsCompleted) STATE_COMPLETED else STATE_FAILED,
                    updatedAtEpochMs = System.currentTimeMillis(),
                    lastProviderError = failure.failure.name,
                    retryAtEpochMs = null,
                ),
            )
        }
    }

    private fun classify(error: Throwable): ClassifiedFailure = when (error) {
        is LastFmImportException -> ClassifiedFailure(error.failure, error.canResume)
        is SocketTimeoutException -> ClassifiedFailure(LastFmImportFailure.TIMEOUT, true)
        // The signing interceptor already threw what Last.fm answered; it is an IOException too, but not a lost connection.
        is LastFmApiException -> classifyAnswer(error.code)
        is LastFmProviderException -> classifyAnswer(error.providerCode)
        is IOException -> ClassifiedFailure(LastFmImportFailure.OFFLINE, true)
        is LastFmHttpException -> when {
            error.statusCode == 429 -> ClassifiedFailure(
                LastFmImportFailure.RATE_LIMITED,
                true,
                error.retryAfterMs(),
            )
            error.statusCode >= 500 -> ClassifiedFailure(LastFmImportFailure.UNKNOWN_RECOVERABLE, true)
            else -> ClassifiedFailure(LastFmImportFailure.UNKNOWN_PERMANENT, false)
        }
        is LastFmHistoryParseException, is SerializationException ->
            ClassifiedFailure(LastFmImportFailure.CORRUPT_RESPONSE, false)
        else -> ClassifiedFailure(LastFmImportFailure.UNKNOWN_PERMANENT, false)
    }

    private fun classifyAnswer(code: Int): ClassifiedFailure = when (code) {
        6 -> ClassifiedFailure(LastFmImportFailure.ACCOUNT_NOT_FOUND, false)
        10 -> ClassifiedFailure(LastFmImportFailure.INVALID_API_KEY, false)
        8, 11, 16 -> ClassifiedFailure(LastFmImportFailure.UNKNOWN_RECOVERABLE, true)
        26 -> ClassifiedFailure(LastFmImportFailure.SUSPENDED_API_KEY, false)
        29 -> ClassifiedFailure(LastFmImportFailure.RATE_LIMITED, true)
        LASTFM_PRO_REQUIRED -> ClassifiedFailure(LastFmImportFailure.PRO_REQUIRED, false)
        else -> ClassifiedFailure(LastFmImportFailure.UNKNOWN_PERMANENT, false)
    }

    private fun retryDelayMs(attempt: Int): Long {
        val exponential = (BASE_RETRY_MS * (1L shl (attempt - 1).coerceAtMost(6))).coerceAtMost(MAX_RETRY_MS)
        return (exponential + Random.nextLong(0L, RETRY_JITTER_MS + 1L)).coerceAtMost(MAX_RETRY_MS)
    }

    private fun eventKey(username: String, record: LastFmScrobbleRecord): String = LastFmTrackIdentity.eventKey(
        username = username,
        timestampEpochSec = record.timestampEpochSec,
        artist = record.artistName,
        title = record.trackTitle,
        album = record.albumName,
        trackMbid = record.trackMbid,
    )

    private fun LastFmScrobbleRecord.toStaging(
        username: String,
        generation: Long,
        requestSequence: Long,
        recordSequence: Int,
        eventKey: String,
    ) = LastFmHistoryStagingEntity(
        username = username,
        generation = generation,
        requestSequence = requestSequence,
        recordSequence = recordSequence,
        eventKey = eventKey,
        timestampEpochSec = timestampEpochSec,
        title = trackTitle,
        artist = artistName,
        album = albumName,
        trackMbid = trackMbid,
        artistMbid = artistMbid,
        albumMbid = albumMbid,
        lastFmUrl = lastFmUrl,
        loved = loved == true,
    )

    private fun String.requireValidUsername(): String = trim().takeIf(String::isNotEmpty)
        ?: throw LastFmImportException(LastFmImportFailure.ACCOUNT_NOT_FOUND, false)

    private fun nowEpochSec(): Long = System.currentTimeMillis() / 1_000L

    private fun maxNullable(first: Long?, second: Long?): Long? = listOfNotNull(first, second).maxOrNull()
    private fun minNullable(first: Long?, second: Long?): Long? = listOfNotNull(first, second).minOrNull()

    private data class ClassifiedFailure(
        val failure: LastFmImportFailure,
        val retryable: Boolean,
        val retryAfterMs: Long? = null,
    )

    private class LastFmHttpException(
        val statusCode: Int,
        private val retryAfter: String?,
    ) : Exception("Last.fm HTTP $statusCode") {
        fun retryAfterMs(nowEpochMs: Long = System.currentTimeMillis()): Long? {
            retryAfter?.trim()?.toLongOrNull()?.let { return it.coerceAtLeast(0L) * 1_000L }
            return retryAfter?.let { value ->
                runCatching {
                    (ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - nowEpochMs)
                        .coerceAtLeast(0L)
                }.getOrNull()
            }
        }
    }

    companion object {
        const val PAGE_SIZE = 200
        const val INCREMENTAL_OVERLAP_SECONDS = 300L
        const val STATE_DOWNLOADING = "DOWNLOADING"
        const val STATE_RETRYING = "RETRYING"
        const val STATE_BUILDING = "BUILDING"
        const val STATE_PAUSED = "PAUSED"
        const val STATE_CANCELLED = "CANCELLED"
        const val STATE_PARTIAL = "PARTIAL"
        const val STATE_COMPLETED = "COMPLETED"
        const val STATE_FAILED = "FAILED"
        private const val ESTIMATED_COMPRESSED_BYTES_PER_RECORD = 160L
        private const val BOUNDARY_MEMORY_SECONDS = 2L
        private const val MAX_RETRIES = 5
        private const val QUICK_MAX_RETRIES = 1
        private const val BASE_RETRY_MS = 1_000L
        private const val MAX_RETRY_MS = 60_000L
        private const val RETRY_JITTER_MS = 500L
        private const val MAX_ERROR_BODY_CHARS = 2_048
    }
}

/** The full history finished downloading at some point; later runs only add newer scrobbles to it. */
internal fun LastFmHistoryImportEntity.wasCompletedBefore(): Boolean = completedAtEpochMs != null

object TimestampCursor {
    fun next(current: Long, oldestTimestamp: Long, repeatedBoundaryOnly: Boolean): Long =
        if (repeatedBoundaryOnly || oldestTimestamp >= current) oldestTimestamp - 1L else oldestTimestamp
}

sealed interface LastFmImportRunResult {
    data class Completed(val checkpoint: LastFmHistoryImportEntity) : LastFmImportRunResult
    data class Partial(val checkpoint: LastFmHistoryImportEntity, val missingRanges: Int) : LastFmImportRunResult
    data class Paused(val checkpoint: LastFmHistoryImportEntity) : LastFmImportRunResult
    data class Failed(val failure: LastFmImportFailure, val canResume: Boolean) : LastFmImportRunResult
}

class LastFmImportException(
    val failure: LastFmImportFailure,
    val canResume: Boolean,
    cause: Throwable? = null,
) : Exception(failure.name.lowercase(Locale.ROOT), cause)

private class ImportPausedException(val checkpoint: LastFmHistoryImportEntity) : Exception()
