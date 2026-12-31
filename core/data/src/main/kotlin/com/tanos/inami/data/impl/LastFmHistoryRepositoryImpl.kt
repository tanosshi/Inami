package com.tanos.inami.data.impl

import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.LastFmHistorySummary
import com.tanos.inami.data.LastFmImportEstimate
import com.tanos.inami.data.LastFmImportFailure
import com.tanos.inami.data.LastFmImportNetworkPolicy
import com.tanos.inami.data.history.LastFmHistoryArchive
import com.tanos.inami.data.history.LastFmHistoryImportEngine
import com.tanos.inami.data.history.LastFmHistoryScheduler
import com.tanos.inami.data.history.LastFmHistoryNotifications
import com.tanos.inami.data.history.LastFmImportException
import com.tanos.inami.data.history.wasCompletedBefore
import com.tanos.inami.data.internal.LastFmSessionStore
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmHistoryImportEntity
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Singleton
internal class LastFmHistoryRepositoryImpl @Inject constructor(
    private val dao: LastFmHistoryDao,
    private val archive: LastFmHistoryArchive,
    private val engine: LastFmHistoryImportEngine,
    private val scheduler: LastFmHistoryScheduler,
    private val notifications: LastFmHistoryNotifications,
    private val sessionStore: LastFmSessionStore,
    @ApplicationScope private val applicationScope: CoroutineScope,
) : LastFmHistoryRepository {
    private val selectedUsername = MutableStateFlow<String?>(null)
    private val _importState = MutableStateFlow<LastFmHistoryImportState>(LastFmHistoryImportState.NotDownloaded)
    private val estimates = ConcurrentHashMap<String, LastFmImportEstimate>()
    override val importState: StateFlow<LastFmHistoryImportState> = _importState.asStateFlow()

    init {
        applicationScope.launch {
            selectedUsername.collectLatest { username ->
                if (username == null) {
                    _importState.value = LastFmHistoryImportState.NotDownloaded
                } else {
                    dao.observeImport(username).collectLatest { entity ->
                        _importState.value = entity?.toImportState() ?: LastFmHistoryImportState.NotDownloaded
                    }
                }
            }
        }
    }

    override suspend fun getSummary(username: String): LastFmHistorySummary? {
        select(username)
        val entity = dao.importFor(username) ?: return null
        return entity.toSummary()
    }

    override suspend fun prepareFullImport(username: String): LastFmImportEstimate {
        val connected = requireConnected(username)
        select(connected)
        _importState.value = LastFmHistoryImportState.Preparing(connected)
        return try {
            engine.prepare(connected).also { estimates[connected.lowercase()] = it }
        } finally {
            _importState.value = dao.importFor(connected)?.toImportState() ?: LastFmHistoryImportState.NotDownloaded
        }
    }

    override suspend fun startFullImport(username: String, networkPolicy: LastFmImportNetworkPolicy) {
        val connected = requireConnected(username)
        select(connected)
        _importState.value = LastFmHistoryImportState.WaitingForNetwork(
            username = connected,
            requiresUnmetered = networkPolicy == LastFmImportNetworkPolicy.UNMETERED,
        )
        scheduler.enqueueFull(connected, networkPolicy, estimates[connected.lowercase()]?.estimatedStoredBytes)
    }

    override suspend fun startIncrementalSync(username: String, networkPolicy: LastFmImportNetworkPolicy) {
        val connected = requireConnected(username)
        select(connected)
        scheduler.enqueueIncremental(connected, networkPolicy)
    }

    override suspend fun pauseImport(username: String) {
        select(username)
        // Stop the running job first so it can't write its in-memory progress back over the paused state.
        scheduler.cancel(username)
        notifications.dismiss(username)
        dao.importFor(username)?.let { entity ->
            dao.upsertImport(entity.copy(state = LastFmHistoryImportEngine.STATE_PAUSED, updatedAtEpochMs = now()))
            _importState.value = entity.copy(state = LastFmHistoryImportEngine.STATE_PAUSED).toImportState()
        }
        // A page that was already mid-write can still land; restate the pause once the job has wound down.
        delay(PAUSE_SETTLE_MS)
        dao.importFor(username)?.takeIf { it.state != LastFmHistoryImportEngine.STATE_PAUSED && it.state in ACTIVE_STATES }?.let { entity ->
            val paused = entity.copy(state = LastFmHistoryImportEngine.STATE_PAUSED, updatedAtEpochMs = now())
            dao.upsertImport(paused)
            _importState.value = paused.toImportState()
        }
    }

    override suspend fun resumeImport(username: String) {
        val connected = requireConnected(username)
        select(connected)
        val entity = dao.importFor(connected)
            ?: throw LastFmImportException(LastFmImportFailure.CORRUPT_CHECKPOINT, false)
        val policy = runCatching { LastFmImportNetworkPolicy.valueOf(entity.networkPolicy) }
            .getOrDefault(LastFmImportNetworkPolicy.ANY)
        dao.upsertImport(
            entity.copy(
                state = LastFmHistoryImportEngine.STATE_DOWNLOADING,
                updatedAtEpochMs = now(),
                retryAtEpochMs = null,
            ),
        )
        scheduler.enqueueFull(connected, policy, estimates[connected.lowercase()]?.estimatedStoredBytes)
    }

    override suspend fun cancelImport(username: String) {
        select(username)
        scheduler.cancel(username)
        notifications.dismiss(username)
        // A page that is being saved would otherwise write "downloading" over it.
        engine.afterRuns {
            dao.importFor(username)?.let { entity ->
                dao.upsertImport(entity.copy(state = LastFmHistoryImportEngine.STATE_CANCELLED, updatedAtEpochMs = now()))
            }
        }
    }

    override suspend fun restartImport(username: String, networkPolicy: LastFmImportNetworkPolicy) {
        val connected = requireConnected(username)
        scheduler.cancel(connected)
        engine.afterRuns { archive.delete(connected) }
        select(connected)
        scheduler.enqueueFull(connected, networkPolicy, estimates[connected.lowercase()]?.estimatedStoredBytes)
    }

    override suspend fun repairMissingData(username: String) {
        val connected = requireConnected(username)
        select(connected)
        val report = archive.recover(connected)
        val entity = dao.importFor(connected) ?: return
        if (report.missingOrCorruptChunks > 0) {
            dao.upsertImport(
                entity.copy(
                    state = LastFmHistoryImportEngine.STATE_PARTIAL,
                    updatedAtEpochMs = now(),
                    completedAtEpochMs = null,
                ),
            )
        }
        val policy = runCatching { LastFmImportNetworkPolicy.valueOf(entity.networkPolicy) }
            .getOrDefault(LastFmImportNetworkPolicy.ANY)
        scheduler.enqueueFull(connected, policy, estimates[connected.lowercase()]?.estimatedStoredBytes)
    }

    override suspend fun deleteHistory(username: String) {
        scheduler.cancel(username)
        notifications.dismiss(username)
        engine.afterRuns { archive.delete(username) }
        estimates.remove(username.lowercase())
        select(username)
        _importState.value = LastFmHistoryImportState.NotDownloaded
    }

    private fun select(username: String) {
        selectedUsername.value = username.trim().takeIf(String::isNotEmpty)
    }

    private fun requireConnected(username: String): String {
        val requested = username.trim()
        val connected = sessionStore.profile.value?.username?.trim()
            ?: throw LastFmImportException(LastFmImportFailure.ACCOUNT_CHANGED, false)
        if (!connected.equals(requested, ignoreCase = true)) {
            throw LastFmImportException(LastFmImportFailure.ACCOUNT_CHANGED, false)
        }
        return connected
    }

    private fun LastFmHistoryImportEntity.toSummary() = LastFmHistorySummary(
        username = username,
        state = toImportState(),
        downloaded = downloadedCount,
        expectedTotal = expectedTotal,
        chunks = completedChunkCount,
        storedBytes = storedBytes,
        oldestScrobbleEpochSec = oldestStoredEpochSec,
        newestScrobbleEpochSec = newestStoredEpochSec,
    )

    private fun LastFmHistoryImportEntity.toImportState(): LastFmHistoryImportState = when {
        // Catching up on new scrobbles happens quietly: the history stays complete and usable throughout.
        wasCompletedBefore() && state in QUIET_CATCH_UP_STATES -> completedState()
        else -> progressState()
    }

    private fun LastFmHistoryImportEntity.completedState() = LastFmHistoryImportState.Completed(
        username,
        downloadedCount,
        completedChunkCount,
        storedBytes,
        oldestStoredEpochSec,
        newestStoredEpochSec,
    )

    private fun LastFmHistoryImportEntity.progressState(): LastFmHistoryImportState = when (state) {
        LastFmHistoryImportEngine.STATE_DOWNLOADING -> LastFmHistoryImportState.Downloading(
            username = username,
            downloaded = downloadedCount,
            expectedTotal = expectedTotal,
            completedChunks = completedChunkCount,
            currentChunkRecords = currentStagingCount,
            estimatedRemainingRequests = expectedTotal?.let { total ->
                ceil((total - downloadedCount).coerceAtLeast(0) / LastFmHistoryImportEngine.PAGE_SIZE.toDouble()).toInt()
            },
            connectionLabel = if (networkPolicy == LastFmImportNetworkPolicy.UNMETERED.name) "Wi-Fi" else "Connected",
        )
        LastFmHistoryImportEngine.STATE_BUILDING -> LastFmHistoryImportState.Building(
            username = username,
            downloaded = downloadedCount,
            completedChunks = completedChunkCount,
        )
        LastFmHistoryImportEngine.STATE_RETRYING -> LastFmHistoryImportState.Retrying(
            username,
            lastProviderError.toFailure(),
            retryAtEpochMs,
        )
        LastFmHistoryImportEngine.STATE_PAUSED -> LastFmHistoryImportState.Paused(
            username,
            downloadedCount,
            expectedTotal,
        )
        LastFmHistoryImportEngine.STATE_PARTIAL -> LastFmHistoryImportState.Partial(
            username,
            downloadedCount,
            expectedTotal,
            missingRanges = 1,
        )
        LastFmHistoryImportEngine.STATE_COMPLETED -> completedState()
        LastFmHistoryImportEngine.STATE_CANCELLED -> LastFmHistoryImportState.Failed(
            username,
            LastFmImportFailure.CANCELLED,
            canResume = true,
        )
        LastFmHistoryImportEngine.STATE_FAILED -> LastFmHistoryImportState.Failed(
            username,
            lastProviderError.toFailure(),
            canResume = lastProviderError.toFailure() in RESUMABLE_FAILURES,
        )
        else -> LastFmHistoryImportState.NotDownloaded
    }

    private fun String?.toFailure(): LastFmImportFailure = runCatching {
        LastFmImportFailure.valueOf(orEmpty())
    }.getOrDefault(LastFmImportFailure.UNKNOWN_PERMANENT)

    private fun now(): Long = System.currentTimeMillis()

    private companion object {
        const val PAUSE_SETTLE_MS = 750L
        val QUIET_CATCH_UP_STATES = setOf(
            LastFmHistoryImportEngine.STATE_DOWNLOADING,
            LastFmHistoryImportEngine.STATE_RETRYING,
            LastFmHistoryImportEngine.STATE_BUILDING,
            LastFmHistoryImportEngine.STATE_FAILED,
        )
        val ACTIVE_STATES = setOf(
            LastFmHistoryImportEngine.STATE_DOWNLOADING,
            LastFmHistoryImportEngine.STATE_RETRYING,
            LastFmHistoryImportEngine.STATE_BUILDING,
        )
        val RESUMABLE_FAILURES = setOf(
            LastFmImportFailure.OFFLINE,
            LastFmImportFailure.TIMEOUT,
            LastFmImportFailure.RATE_LIMITED,
            // Saved pages stay good: the download goes on from there with another key.
            LastFmImportFailure.INVALID_API_KEY,
            LastFmImportFailure.SUSPENDED_API_KEY,
            LastFmImportFailure.PRO_REQUIRED,
            LastFmImportFailure.STORAGE_LOW,
            LastFmImportFailure.STORAGE_CAP_REACHED,
            LastFmImportFailure.CORRUPT_CHECKPOINT,
            LastFmImportFailure.CORRUPT_RESPONSE,
            LastFmImportFailure.PERMISSION_OR_FILE_FAILURE,
            LastFmImportFailure.UNKNOWN_RECOVERABLE,
        )
    }
}
