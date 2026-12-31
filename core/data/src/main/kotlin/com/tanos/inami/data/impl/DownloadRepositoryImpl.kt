package com.tanos.inami.data.impl

import androidx.work.NetworkType
import com.tanos.inami.data.DownloadFolderProblem
import com.tanos.inami.data.DownloadFolderException
import com.tanos.inami.data.DownloadFolderAccess
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.DownloadRecord
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.OwnNetwork
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.work.DownloadCancellations
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.data.work.DownloadWorker
import com.tanos.inami.data.work.ServerDownloadWorker
import com.tanos.inami.data.work.NetworkWorkPolicies
import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.DownloadFailureKind
import com.tanos.inami.model.DownloadPhase
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.DownloadState
import com.tanos.inami.network.YtDlpEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Optional
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.tanos.inami.data.work.DownloadFailure
import kotlinx.coroutines.flow.flowOn
import androidx.work.Constraints
import com.tanos.inami.model.normalizeMaxConcurrentDownloads
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

internal fun DownloadRequest.toWorkerInputData() = StoredDownload.of(this).toInputData()

/** What a yt-dlp download needs to start again later: a resume, a retry after a restart, a new network rule. */
@Serializable
internal data class StoredDownload(
    val sourceUrl: String,
    val destTreeUri: String,
    val format: String,
    val title: String,
    val artist: String,
    val album: String,
    val embedThumbnail: Boolean,
    val durationMs: Long = 0L,
    /** The person asked for this one on mobile data too. */
    val onMobileData: Boolean = false,
) {
    fun toInputData(): Data = workDataOf(
        DownloadWorker.KEY_SOURCE_URL to sourceUrl,
        DownloadWorker.KEY_DEST_TREE to destTreeUri,
        DownloadWorker.KEY_FORMAT to format,
        DownloadWorker.KEY_TITLE to title,
        DownloadWorker.KEY_ARTIST to artist,
        DownloadWorker.KEY_ALBUM to album,
        DownloadWorker.KEY_EMBED_THUMB to embedThumbnail,
        DownloadWorker.KEY_DURATION to durationMs,
    )

    companion object {
        fun of(request: DownloadRequest) = StoredDownload(
            sourceUrl = request.track.sourceUrl,
            destTreeUri = request.destTreeUri,
            format = request.format.name,
            title = request.track.title,
            artist = request.track.artist.orEmpty(),
            album = request.track.album.orEmpty(),
            embedThumbnail = request.embedThumbnail,
            durationMs = request.track.durationMs,
        )
    }
}

@Singleton
internal class DownloadRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workManager: WorkManager,
    private val ytDlpEngine: Optional<YtDlpEngine>,
    private val settingsRepository: SettingsRepository,
    private val cancellations: DownloadCancellations,
    private val downloadFolder: DownloadFolderAccess,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : DownloadRepository {

    private val historyPreferences = context.getSharedPreferences(HISTORY_PREFERENCES, Context.MODE_PRIVATE)
    private val requestPreferences by lazy { context.getSharedPreferences(REQUEST_PREFERENCES, Context.MODE_PRIVATE) }
    private val clearedIds by lazy {
        MutableStateFlow(
            historyPreferences.getStringSet(KEY_CLEARED_IDS, emptySet()).orEmpty().toSet(),
        )
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val controlMutex = Mutex()

    init {
        appScope.launch(ioDispatcher) {
            settingsRepository.observeSettings().map { it.downloadOnWifiOnly }.distinctUntilChanged()
                .collectIndexed { index, wifiOnly ->
                    runCatching { applyNetworkRule(wifiOnly, changed = index > 0) }.onFailure(::logControlFailure)
                }
        }
        appScope.launch(ioDispatcher) {
            settingsRepository.observeSettings().map { normalizeMaxConcurrentDownloads(it.maxConcurrentDownloads) }.distinctUntilChanged()
                .collectLatest { lanes ->
                    delay(LANES_SETTLE_MS)
                    withContext(NonCancellable) { runCatching { applyLanes(lanes) }.onFailure(::logControlFailure) }
                }
        }
        appScope.launch(ioDispatcher) {
            downloadFolder.restored.collect {
                runCatching { restartWaitingForFolder() }.onFailure(::logControlFailure)
            }
        }
    }

    override suspend fun enqueue(request: DownloadRequest): String = withContext(ioDispatcher) {
        val stored = storedForUsableFolder(request)
        controlMutex.withLock { enqueueLocked(stored) }
    }

    override suspend fun enqueueOnce(request: DownloadRequest): String = withContext(ioDispatcher) {
        val stored = storedForUsableFolder(request)
        controlMutex.withLock {
            activeDownloadOf(stored) ?: enqueueLocked(stored)
        }
    }

    private suspend fun storedForUsableFolder(request: DownloadRequest): StoredDownload {
        val folder = downloadFolder.usableFolder(request.destTreeUri)
            ?: throw DownloadFolderException(downloadFolder.problem.value ?: DownloadFolderProblem.NO_ACCESS)
        return StoredDownload.of(request).copy(destTreeUri = folder)
    }

    /** Songs that failed only because the folder was out of reach start again once there is one. */
    private suspend fun restartWaitingForFolder() {
        val folder = downloadFolder.usableFolder() ?: return
        controlMutex.withLock {
            val cancelled = cancellations.cancelled.value
            val paused = cancellations.paused.value
            allInfos().groupBy { it.inamiDownloadId() }
                .mapNotNull { (id, works) -> works.latest()?.let { id to it } }
                .filter { (id, latest) ->
                    id !in clearedIds.value && latest.toDownloadState(id, cancelled, paused) is DownloadState.WaitingForPermission
                }
                .sortedBy { (_, latest) -> latest.generation() }
                .map { (id, _) -> id }
                .let { waiting -> forgottenFailures { it.kind == DownloadFailureKind.DESTINATION_PERMISSION } + waiting }
                .forEach { id ->
                    val stored = storedRequest(id)?.copy(destTreeUri = folder) ?: return@forEach
                    // The song may have been asked for again meanwhile.
                    if (activeDownloadOf(stored) == null) retryLocked(id, folder)
                }
        }
    }

    private suspend fun enqueueLocked(stored: StoredDownload): String {
        val downloadId = UUID.randomUUID().toString()
        pruneStoredRequests()
        store(downloadId, stored)
        submit(downloadId, stored)
        return downloadId
    }

    override fun observeDownload(downloadId: String): Flow<DownloadState> =
        combine(
            workManager.getWorkInfosByTagFlow(downloadTag(downloadId)),
            cancellations.cancelled,
            cancellations.paused,
        ) { infos, cancelled, paused ->
            infos.withoutReplaced().latest()?.toDownloadState(downloadId, cancelled, paused)
                ?: forgottenState(downloadId)
                ?: DownloadState.Queued
        }.distinctUntilChanged()

    override fun observeAllDownloads(): Flow<List<DownloadRecord>> =
        combine(
            workManager.getWorkInfosByTagFlow(ALL_DOWNLOADS_TAG),
            clearedIds,
            cancellations.cancelled,
            cancellations.paused,
            combine(observeMeteredNetwork(), cancellations.failures, ::Pair),
        ) { infos, hiddenIds, cancelled, paused, (metered, failures) ->
            val known = infos.mapTo(HashSet()) { it.inamiDownloadId() }
            val forgotten = (paused + failures.keys).filter { it !in known && it !in hiddenIds }
                .sortedBy { failures[it]?.failedAtMs ?: 0L }
                .mapNotNull { id ->
                    val state = forgottenState(id) ?: return@mapNotNull null
                    storedRequest(id)?.let { DownloadRecord(id = id, title = it.title.ifBlank { UNNAMED }, state = state) }
                }
            forgotten + infos.withoutReplaced().groupBy { it.inamiDownloadId() }
                .mapNotNull { (id, attempts) ->
                    if (id in hiddenIds) return@mapNotNull null
                    val info = attempts.latest() ?: return@mapNotNull null
                    val state = info.toDownloadState(id, cancelled, paused)
                    info.generation() to DownloadRecord(
                        id = id,
                        title = info.tags.firstOrNull { it.startsWith(DOWNLOAD_TITLE_TAG_PREFIX) }
                            ?.removePrefix(DOWNLOAD_TITLE_TAG_PREFIX)
                            ?.takeIf(String::isNotBlank)
                            ?: UNNAMED,
                        state = state,
                        waitsForWifi = metered && state == DownloadState.Queued &&
                            info.constraints.requiredNetworkType == NetworkType.UNMETERED,
                    )
                }
                .sortedBy { it.first }
                .map { it.second }
        }.flowOn(ioDispatcher)

    override fun observeActiveDownloadCount(): Flow<Int> =
        combine(
            workManager.getWorkInfosByTagFlow(ALL_DOWNLOADS_TAG),
            cancellations.cancelled,
            cancellations.paused,
        ) { infos, cancelled, paused ->
            infos.withoutReplaced().filterNot { it.state.isFinished }.map { it.inamiDownloadId() }.distinct()
                .count { it !in cancelled && it !in paused }
        }.distinctUntilChanged().flowOn(ioDispatcher)

    override fun observeMeteredNetwork(): Flow<Boolean> = callbackFlow {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        if (manager == null) {
            trySend(false)
            awaitClose()
            return@callbackFlow
        }
        trySend(manager.isActiveNetworkMetered)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(capabilities.isMetered())
            }

            override fun onLost(network: Network) {
                trySend(manager.isActiveNetworkMetered)
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }.conflate().distinctUntilChanged()

    // Never cancelled through WorkManager: that would also cancel every download queued behind it in its lane.
    override suspend fun cancel(downloadId: String) = withContext(ioDispatcher) {
        cancelWorks(mapOf(downloadId to workInfos(downloadId)))
    }

    override suspend fun cancel(downloadIds: Collection<String>) = withContext(ioDispatcher) {
        if (downloadIds.isEmpty()) return@withContext
        val byId = allInfos().groupBy { it.inamiDownloadId() }
        cancelWorks(downloadIds.associateWith { byId[it].orEmpty() })
    }

    override suspend fun cancelAll() = withContext(ioDispatcher) {
        controlMutex.withLock {
            val byId = allInfos().groupBy { it.inamiDownloadId() }
            val ids = byId.filterValues { works -> works.any { !it.state.isFinished } }.keys + cancellations.paused.value
            cancelWorks(ids.associateWith { byId[it].orEmpty() })
        }
    }

    /** Every id is marked before the first worker stops, so none of the others gets its turn in between. */
    private fun cancelWorks(works: Map<String, List<WorkInfo>>) {
        val (finished, live) = works.entries.partition { (_, infos) -> infos.all { it.state.isFinished } }
        // A paused download has no worker left; dropping the pause leaves it reading as cancelled.
        finished.forEach { (id, _) -> cancellations.clearPause(id) }
        if (live.isEmpty()) return
        cancellations.cancel(live.map { it.key })
        live.flatMap { it.value }.filter { it.state == WorkInfo.State.RUNNING }
            .forEach { work -> ytDlpEngine.getOrNull()?.cancel(work.id.toString()) }
    }

    override suspend fun pause(downloadId: String): Boolean = withContext(ioDispatcher) {
        controlMutex.withLock { pauseLocked(downloadId, workInfos(downloadId)) }
    }

    override suspend fun pauseAll() = withContext(ioDispatcher) {
        controlMutex.withLock {
            allInfos().groupBy { it.inamiDownloadId() }.forEach { (id, works) -> pauseLocked(id, works) }
        }
    }

    override suspend fun resume(downloadId: String) = withContext(ioDispatcher) {
        controlMutex.withLock { resumeLocked(listOf(downloadId)) }
    }

    override suspend fun resumeAll() = withContext(ioDispatcher) {
        controlMutex.withLock { resumeLocked(cancellations.paused.value.toList()) }
    }

    override suspend fun retry(downloadId: String, destTreeUri: String?): Boolean = withContext(ioDispatcher) {
        controlMutex.withLock { retryLocked(downloadId, destTreeUri) }
    }

    override suspend fun retryFailed(): Int = withContext(ioDispatcher) {
        controlMutex.withLock {
            val cancelled = cancellations.cancelled.value
            val paused = cancellations.paused.value
            allInfos().groupBy { it.inamiDownloadId() }
                .filter { (id, works) -> works.latest()?.toDownloadState(id, cancelled, paused) is DownloadState.Failed }
                .keys
                .plus(forgottenFailures { it.kind != DownloadFailureKind.DESTINATION_PERMISSION })
                .count { id -> retryLocked(id, destTreeUri = null) }
        }
    }

    override suspend fun useMobileData() = withContext(ioDispatcher) {
        controlMutex.withLock {
            val held = allInfos().filter { !it.state.isFinished && it.constraints.requiredNetworkType == NetworkType.UNMETERED }
                .map { it.inamiDownloadId() }
                .filterNot { it in cancellations.cancelled.value || cancellations.isPaused(it) }
            if (held.isEmpty()) return@withLock
            held.forEach { id -> storedRequest(id)?.let { store(id, it.copy(onMobileData = true)) } }
            updateQueued(wifiOnly = settingsRepository.observeSettings().first().downloadOnWifiOnly)
        }
    }

    override suspend fun clearCompleted() = withContext(ioDispatcher) {
        val paused = cancellations.paused.value
        val known = allInfos().groupBy { it.inamiDownloadId() }
        val finishedIds = known.filter { (id, works) -> id !in paused && works.all { it.state.isFinished } }.keys +
            forgottenFailures { true }
        if (finishedIds.isNotEmpty()) {
            // What WorkManager has forgotten can't come back into the list, so it needs no mark.
            val updated = (clearedIds.value + finishedIds).filterTo(HashSet()) { it in known }
            historyPreferences.edit().putStringSet(KEY_CLEARED_IDS, updated).apply()
            clearedIds.value = updated
            requestPreferences.edit().apply { finishedIds.forEach { remove(it) } }.apply()
            cancellations.clearFailures(finishedIds)
        }
    }

    private fun pauseLocked(downloadId: String, works: List<WorkInfo>): Boolean {
        val active = works.filter { !it.state.isFinished }
        if (active.isEmpty() || downloadId in cancellations.cancelled.value) return false
        if (cancellations.isPaused(downloadId)) return true
        if (storedRequest(downloadId) == null) return false
        cancellations.pause(downloadId)
        active.filter { it.state == WorkInfo.State.RUNNING }
            .forEach { work -> ytDlpEngine.getOrNull()?.cancel(work.id.toString()) }
        return true
    }

    private suspend fun resumeLocked(downloadIds: List<String>) {
        val paused = downloadIds.filter(cancellations::isPaused)
        if (paused.isEmpty()) return
        val byId = allInfos().groupBy { it.inamiDownloadId() }
        // A worker told to pause keeps running until yt-dlp exits; it must end as paused before the pause lifts.
        val stopping = coroutineScope {
            paused.mapNotNull { id -> byId[id]?.firstOrNull { it.state == WorkInfo.State.RUNNING }?.let { id to it.id } }
                .map { (id, workId) -> async { id.takeUnless { awaitFinished(workId) } } }
                .awaitAll()
                .filterNotNull()
        }
        stopping.forEach { id -> resumeOnceStopped(id) }
        val settings = settingsRepository.observeSettings().first()
        (paused - stopping.toSet()).sortedBy { id -> byId[id]?.latest()?.generation() ?: Long.MAX_VALUE }.forEach { id ->
            cancellations.clearPause(id)
            val stillQueued = workInfos(id).any { !it.state.isFinished }
            if (!stillQueued) storedRequest(id)?.let { submit(id, it, settings) }
        }
    }

    /** For a worker that takes very long to stop. Its row reads as paused until then. */
    private fun resumeOnceStopped(downloadId: String) {
        appScope.launch(ioDispatcher) {
            workManager.getWorkInfosByTagFlow(downloadTag(downloadId)).first { works -> works.none { it.state == WorkInfo.State.RUNNING } }
            controlMutex.withLock { resumeLocked(listOf(downloadId)) }
        }
    }

    private suspend fun retryLocked(downloadId: String, destTreeUri: String?): Boolean {
        if (workInfos(downloadId).any { !it.state.isFinished }) return false
        val stored = storedRequest(downloadId) ?: return false
        val updated = destTreeUri?.let { stored.copy(destTreeUri = it) } ?: stored
        if (updated != stored) store(downloadId, updated)
        cancellations.clearPause(downloadId)
        submit(downloadId, updated)
        return true
    }

    /**
     * Queued requests take the new network rule in place. Running ones on mobile data restart behind the rule, since
     * Wi-Fi only must mean nothing more is spent on mobile data. Switching it on also takes back "use mobile data".
     */
    private suspend fun applyNetworkRule(wifiOnly: Boolean, changed: Boolean) = controlMutex.withLock {
        if (changed && wifiOnly) {
            allInfos().filter { !it.state.isFinished }.map { it.inamiDownloadId() }.distinct().forEach { id ->
                storedRequest(id)?.takeIf { it.onMobileData }?.let { store(id, it.copy(onMobileData = false)) }
            }
        }
        updateQueued(wifiOnly)
    }

    private suspend fun updateQueued(wifiOnly: Boolean) {
        val pending = allInfos().filter { !it.state.isFinished }
        if (pending.isEmpty()) return
        val restart = mutableListOf<String>()
        val metered = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
        pending.forEach { info ->
            val id = info.inamiDownloadId()
            val stored = storedRequest(id) ?: return@forEach
            val waitsForWifi = wifiOnly && !stored.onMobileData
            if (info.constraints.requiredNetworkType == NetworkWorkPolicies.downloadNetworkType(waitsForWifi)) return@forEach
            if (info.state == WorkInfo.State.RUNNING) {
                if (waitsForWifi && metered && pauseLocked(id, listOf(info))) restart += id
            } else {
                runCatching { workManager.updateWork(buildWork(id, stored, networkRule(stored, wifiOnly), info.id, info.generation())).get() }
                    .onFailure(::logControlFailure)
            }
        }
        if (restart.isNotEmpty()) resumeLocked(restart)
    }

    /**
     * Songs that wait already move to the new number of lanes. Each gets a new attempt there; the old one keeps its
     * place in the chain and ends as soon as its turn comes. Songs that load now go on.
     */
    private suspend fun applyLanes(lanes: Int) = controlMutex.withLock {
        val before = historyPreferences.getInt(KEY_LANES, lanes)
        if (before != lanes) moveWaiting(before, lanes)
        // Only now: when the app closes halfway, its next start moves the rest.
        historyPreferences.edit().putInt(KEY_LANES, lanes).apply()
    }

    private suspend fun moveWaiting(before: Int, lanes: Int) {
        // With more lanes the first songs go to the empty ones.
        historyPreferences.edit().putInt(KEY_NEXT_QUEUE_LANE, if (lanes > before) before else 0).apply()
        val settings = settingsRepository.observeSettings().first()
        val cancelled = cancellations.cancelled.value
        var generation = System.currentTimeMillis()
        allInfos().filter { it.state == WorkInfo.State.BLOCKED || it.waitsForNetwork() }
            .sortedBy { it.generation() }
            .forEach { info ->
                val id = info.inamiDownloadId()
                val stored = storedRequest(id)?.takeIf { id !in cancelled && it.savedLibrary == null } ?: return@forEach
                submit(id, stored, settings, generation++)
                // It has nothing to load any more, so it must not hold up its lane until there is Wi-Fi.
                val placeholder = buildWork(id, stored, Constraints.NONE, info.id, info.generation())
                runCatching { workManager.updateWork(placeholder).get() }.onFailure(::logControlFailure)
            }
    }

    private fun WorkInfo.waitsForNetwork(): Boolean {
        if (state != WorkInfo.State.ENQUEUED || constraints.requiredNetworkType == NetworkType.NOT_REQUIRED) return false
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return manager.activeNetwork == null ||
            constraints.requiredNetworkType == NetworkType.UNMETERED && manager.isActiveNetworkMetered
    }

    private suspend fun submit(
        downloadId: String,
        stored: StoredDownload,
        settings: AppSettings? = null,
        generation: Long = System.currentTimeMillis(),
    ) {
        val current = settings ?: settingsRepository.observeSettings().first()
        cancellations.clearFailures(listOf(downloadId))
        val work = buildWork(downloadId, stored, networkRule(stored, current.downloadOnWifiOnly), generation = generation)
        // Saving a whole server takes hours; in a lane, every download behind it would wait that long.
        val queue = stored.savedLibrary?.let { "$LIBRARY_QUEUE_PREFIX$it" }
            ?: downloadQueueName(nextDownloadLane(current.maxConcurrentDownloads))
        workManager.beginUniqueWork(queue, ExistingWorkPolicy.APPEND_OR_REPLACE, work).enqueue().result.get()
    }

    /** The server whose whole library this saves. */
    private val StoredDownload.savedLibrary: String?
        get() = MusicServerUris.parse(sourceUrl)?.takeIf { it.part == MusicServerUris.Part.LIBRARY }?.serverId

    private fun networkRule(stored: StoredDownload, wifiOnly: Boolean): Constraints =
        NetworkWorkPolicies.downloadConstraints(wifiOnly && !stored.onMobileData)

    private fun buildWork(
        downloadId: String,
        stored: StoredDownload,
        constraints: Constraints,
        workId: UUID? = null,
        generation: Long = System.currentTimeMillis(),
    ): OneTimeWorkRequest = when {
        OwnNetwork.isOwn(stored.sourceUrl) -> OneTimeWorkRequestBuilder<ServerDownloadWorker>()
        else -> OneTimeWorkRequestBuilder<DownloadWorker>()
    }
        .apply { if (workId != null) setId(workId) }
        .setConstraints(constraints)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .setInputData(stored.toInputData())
        .apply { downloadListTags(downloadId, stored.title, generation).forEach { addTag(it) } }
        .build()

    /** False when it still runs after a while. */
    private suspend fun awaitFinished(workId: UUID): Boolean = withTimeoutOrNull(PAUSE_SETTLE_TIMEOUT_MS) {
        workManager.getWorkInfoByIdFlow(workId).first { it == null || it.state.isFinished }
        true
    } ?: false

    private fun workInfos(downloadId: String): List<WorkInfo> =
        workManager.getWorkInfosByTag(downloadTag(downloadId)).get().withoutReplaced()

    private fun allInfos(): List<WorkInfo> = workManager.getWorkInfosByTag(ALL_DOWNLOADS_TAG).get().withoutReplaced()

    /** Leaves out attempts that only hold a place in the lane they were moved out of. */
    private fun List<WorkInfo>.withoutReplaced(): List<WorkInfo> {
        val newest = HashMap<String, Long>()
        forEach { newest.merge(it.inamiDownloadId(), it.generation()) { a, b -> maxOf(a, b) } }
        return filter {
            it.state != WorkInfo.State.BLOCKED && it.state != WorkInfo.State.ENQUEUED || it.generation() == newest[it.inamiDownloadId()]
        }
    }

    private fun store(downloadId: String, stored: StoredDownload) {
        requestPreferences.edit().putString(downloadId, json.encodeToString(StoredDownload.serializer(), stored)).apply()
    }

    private fun storedRequest(downloadId: String): StoredDownload? =
        requestPreferences.getString(downloadId, null)?.let { encoded ->
            runCatching { json.decodeFromString(StoredDownload.serializer(), encoded) }.getOrNull()
        }

    private fun activeDownloadOf(stored: StoredDownload): String? {
        val cancelled = cancellations.cancelled.value
        val unfinished = allInfos().filterNot { it.state.isFinished }.map { it.inamiDownloadId() }
        return (unfinished + cancellations.paused.value)
            .distinct()
            .filterNot { it in cancelled }
            .firstOrNull { id ->
                storedRequest(id)?.let {
                    it.sourceUrl == stored.sourceUrl && it.destTreeUri == stored.destTreeUri && it.format == stored.format
                } == true
            }
    }

    /** The state of a download WorkManager doesn't know any more. */
    private fun forgottenState(id: String): DownloadState? = when {
        cancellations.isPaused(id) -> DownloadState.Paused
        else -> cancellations.failures.value[id]?.let { failedState(it.reason, it.kind, it.recoveryAction) }
    }

    private fun forgottenFailures(matches: (DownloadFailure) -> Boolean): Set<String> {
        val failures = cancellations.failures.value.filterValues(matches).keys
        if (failures.isEmpty()) return emptySet()
        return failures - allInfos().mapTo(HashSet()) { it.inamiDownloadId() } - cancellations.paused.value - clearedIds.value
    }

    /** WorkManager forgets finished work after a day. Paused and failed downloads stay, since they can start again. */
    private fun pruneStoredRequests() {
        val saved = requestPreferences.all.keys
        if (saved.size < PRUNE_THRESHOLD) return
        val known = allInfos().mapTo(HashSet()) { it.inamiDownloadId() }
        val stale = saved - known - cancellations.paused.value - cancellations.failures.value.keys
        if (stale.isNotEmpty()) requestPreferences.edit().apply { stale.forEach { remove(it) } }.apply()
    }

    /** The newest attempt: retries and resumes reuse the id, so one download can own several requests. */
    private fun List<WorkInfo>.latest(): WorkInfo? =
        maxWithOrNull(compareBy<WorkInfo>({ !it.state.isFinished }, { it.generation() }))

    private fun WorkInfo.generation(): Long = generationOf(tags)

    private fun WorkInfo.toDownloadState(id: String, cancelled: Set<String>, paused: Set<String>): DownloadState = when (state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> when (id) {
            in cancelled -> DownloadState.Cancelled
            in paused -> DownloadState.Paused
            else -> DownloadState.Queued
        }
        WorkInfo.State.RUNNING -> when (id) {
            in cancelled -> DownloadState.Cancelled
            in paused -> DownloadState.Paused
            else -> DownloadState.Running(
                progress = progress.getFloat(DownloadWorker.KEY_PROGRESS, 0f),
                etaSeconds = progress.getLong(DownloadWorker.KEY_ETA, -1L),
                line = progress.getString(DownloadWorker.KEY_LINE).orEmpty(),
                phase = progress.getString(DownloadWorker.KEY_PHASE)
                    ?.let { value -> runCatching { DownloadPhase.valueOf(value) }.getOrNull() }
                    ?: DownloadPhase.PREPARING,
                bytesReceived = progress.getLong(DownloadWorker.KEY_BYTES_RECEIVED, 0L),
                totalBytes = progress.getLong(DownloadWorker.KEY_TOTAL_BYTES, -1L).takeIf { it >= 0L },
                bytesPerSecond = progress.getLong(DownloadWorker.KEY_BYTES_PER_SECOND, 0L),
            )
        }
        WorkInfo.State.SUCCEEDED -> when {
            outputData.getBoolean(DownloadWorker.KEY_PAUSED, false) ->
                if (id in paused) DownloadState.Paused else DownloadState.Cancelled
            outputData.getBoolean(DownloadWorker.KEY_CANCELLED, false) -> DownloadState.Cancelled
            outputData.getString(DownloadWorker.KEY_FAILURE) != null -> outputData.toFailedDownloadState()
            else -> DownloadState.Completed(libraryUri = outputData.getString(DownloadWorker.KEY_LIBRARY_URI).orEmpty())
        }
        WorkInfo.State.FAILED -> outputData.toFailedDownloadState()
        WorkInfo.State.CANCELLED -> DownloadState.Cancelled
    }

    private fun Data.toFailedDownloadState(): DownloadState {
        val reason = getString(DownloadWorker.KEY_FAILURE)
            ?: "The download stopped before a failure reason was recorded."
        val kind = getString(DownloadWorker.KEY_FAILURE_KIND)
            ?.let { value -> runCatching { DownloadFailureKind.valueOf(value) }.getOrNull() }
            ?: DownloadFailureKind.UNKNOWN
        val recoveryAction = getString(DownloadWorker.KEY_RECOVERY_ACTION)?.takeIf(String::isNotBlank)
        return failedState(reason, kind, recoveryAction)
    }

    private fun failedState(reason: String, kind: DownloadFailureKind, recoveryAction: String?): DownloadState =
        if (kind == DownloadFailureKind.DESTINATION_PERMISSION) {
            DownloadState.WaitingForPermission(
                reason = reason,
                recoveryAction = recoveryAction ?: "Choose download folder",
            )
        } else {
            DownloadState.Failed(reason, kind, recoveryAction)
        }

    private fun nextDownloadLane(maxConcurrentDownloads: Int): Int = synchronized(historyPreferences) {
        val cursor = historyPreferences.getInt(KEY_NEXT_QUEUE_LANE, 0)
        val lane = downloadQueueLane(cursor, maxConcurrentDownloads)
        historyPreferences.edit().putInt(KEY_NEXT_QUEUE_LANE, cursor + 1).apply()
        lane
    }

    private fun downloadQueueName(lane: Int): String = "$DOWNLOAD_QUEUE_PREFIX$lane"

    private fun WorkInfo.inamiDownloadId(): String =
        tags.firstOrNull { it.startsWith(DOWNLOAD_TAG_PREFIX) }
            ?.removePrefix(DOWNLOAD_TAG_PREFIX)
            ?: id.toString()

    private fun logControlFailure(error: Throwable) {
        if (error is CancellationException) throw error
        Log.w(TAG, "Download control failed", error)
    }

    private fun NetworkCapabilities.isMetered(): Boolean {
        if (hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) return false
        return !(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED))
    }

    internal companion object {
        fun downloadListTags(id: String, title: String, generation: Long = System.currentTimeMillis()): List<String> = listOf(
            downloadTag(id),
            "$DOWNLOAD_TITLE_TAG_PREFIX${title.trim().take(MAX_TITLE_TAG_LENGTH)}",
            "$GENERATION_TAG_PREFIX$generation",
            ALL_DOWNLOADS_TAG,
        )

        fun generationOf(tags: Set<String>): Long =
            tags.firstOrNull { it.startsWith(GENERATION_TAG_PREFIX) }?.removePrefix(GENERATION_TAG_PREFIX)?.toLongOrNull() ?: 0L

        internal fun downloadTag(id: String) = "$DOWNLOAD_TAG_PREFIX$id"

        private const val TAG = "DownloadRepository"
        private const val UNNAMED = "Previous download"
        private const val LIBRARY_QUEUE_PREFIX = "inami_download_library:"
        const val ALL_DOWNLOADS_TAG = "inami_download"
        const val DOWNLOAD_TAG_PREFIX = "inami_download_id:"
        const val DOWNLOAD_TITLE_TAG_PREFIX = "inami_download_title:"
        const val GENERATION_TAG_PREFIX = "inami_download_gen:"
        const val MAX_TITLE_TAG_LENGTH = 180
        const val HISTORY_PREFERENCES = "download_history"
        const val REQUEST_PREFERENCES = "download_requests"
        const val KEY_CLEARED_IDS = "cleared_ids"
        const val KEY_NEXT_QUEUE_LANE = "next_queue_lane"
        const val KEY_LANES = "lanes"
        const val LANES_SETTLE_MS = 700L
        const val DOWNLOAD_QUEUE_PREFIX = "inami_download_queue:"
        const val PAUSE_SETTLE_TIMEOUT_MS = 15_000L
        const val PRUNE_THRESHOLD = 64
    }
}
