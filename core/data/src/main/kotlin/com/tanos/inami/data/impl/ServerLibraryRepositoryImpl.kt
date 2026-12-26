package com.tanos.inami.data.impl

import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.common.userMessage
import com.tanos.inami.data.DownloadFolderAccess
import com.tanos.inami.data.DownloadRepository
import com.tanos.inami.data.MusicServerRepository
import com.tanos.inami.data.ServerLibraryRepository
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.TaildriveRepository
import com.tanos.inami.data.scan.LibraryIndexer
import com.tanos.inami.data.scan.RawScanItem
import com.tanos.inami.data.servers.ServerLibraryEntry
import com.tanos.inami.data.servers.ServerLibraryReader
import com.tanos.inami.data.servers.ServerLibraryStore
import com.tanos.inami.data.servers.SongMatcher
import com.tanos.inami.data.work.ServerLibrarySyncScheduler
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.DownloadFormat
import com.tanos.inami.model.DownloadRequest
import com.tanos.inami.model.MusicServer
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.SaverTopic
import com.tanos.inami.model.ServerLibraryMode
import com.tanos.inami.model.ServerLibraryStatus
import com.tanos.inami.model.StreamSource
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The songs of a source are library rows on [LibraryStreams] addresses, so they show up in Tracks, Artists, Albums and
 * Genres. A song that is on this device already is left out, and a saved file takes the place of its online row.
 */
@Singleton
internal class ServerLibraryRepositoryImpl @Inject constructor(
    private val store: ServerLibraryStore,
    private val reader: ServerLibraryReader,
    private val indexer: LibraryIndexer,
    private val songDao: SongDao,
    private val servers: MusicServerRepository,
    private val taildrive: TaildriveRepository,
    private val settingsRepository: SettingsRepository,
    private val downloads: DownloadRepository,
    private val downloadFolder: DownloadFolderAccess,
    private val scheduler: ServerLibrarySyncScheduler,
    @param:ApplicationScope private val scope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : ServerLibraryRepository {

    /** What is only true while the app runs. */
    private data class Live(
        val running: Boolean = false,
        val checked: Int = 0,
        val total: Int = 0,
        val failure: String? = null,
        val needsDownloadFolder: Boolean = false,
    )

    private class Running(val sourceId: String, val job: Job)

    private val live = MutableStateFlow<Map<String, Live>>(emptyMap())

    /** Rows are added, swapped and removed by one job at a time. */
    private val rows = Mutex()
    private val saving = Mutex()
    private val started = AtomicBoolean(false)

    /** Switches are handled in the order they were tapped. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val inOrder = ioDispatcher.limitedParallelism(1)

    @Volatile
    private var running: Running? = null

    override fun observe(sourceId: String): Flow<ServerLibraryStatus> = flow {
        emitAll(combine(store.entries, live) { entries, live -> statusOf(entries[sourceId] ?: ServerLibraryEntry(), live[sourceId] ?: Live()) })
    }.distinctUntilChanged().flowOn(ioDispatcher)

    override fun observeAll(): Flow<Map<String, ServerLibraryStatus>> = flow {
        emitAll(
            combine(store.entries, live) { entries, live ->
                entries.mapValues { (id, entry) -> statusOf(entry, live[id] ?: Live()) }
            },
        )
    }.distinctUntilChanged().flowOn(ioDispatcher)

    private fun statusOf(entry: ServerLibraryEntry, live: Live) = ServerLibraryStatus(
        mode = entry.mode,
        running = live.running && entry.enabled,
        waiting = entry.enabled && entry.requested && !live.running && live.failure == null,
        removing = entry.leaving && !entry.enabled,
        checked = live.checked,
        total = live.total,
        songCount = entry.songCount,
        lastRunAtMs = entry.lastRunAtMs.takeIf { it > 0L },
        failure = live.failure.takeIf { entry.enabled },
        needsDownloadFolder = live.needsDownloadFolder && entry.mode == ServerLibraryMode.DOWNLOAD,
    )

    override fun setMode(sourceId: String, mode: ServerLibraryMode) {
        scope.launch(inOrder) {
            val before = store[sourceId]
            if (before.mode == mode) return@launch
            setLive(sourceId) { it.copy(failure = null, needsDownloadFolder = false) }
            when {
                mode == ServerLibraryMode.OFF -> switchOff(sourceId, before)
                !before.enabled -> {
                    store.update(sourceId) { it.copy(mode = mode, requested = true) }
                    scheduler.request(afterRunning = running != null)
                }
                else -> {
                    store.update(sourceId) { it.copy(mode = mode) }
                    if (mode == ServerLibraryMode.DOWNLOAD) scope.launch(ioDispatcher) { saveSongs(sourceId) } else stopSaving(sourceId, before)
                }
            }
        }
    }

    override fun syncNow(sourceId: String) {
        scope.launch(inOrder) {
            if (running?.sourceId == sourceId || !store[sourceId].enabled) return@launch
            setLive(sourceId) { it.copy(failure = null) }
            store.updateEnabled(sourceId) { it.copy(requested = true) }
            scheduler.request(afterRunning = running != null)
        }
    }

    private fun switchOff(sourceId: String, before: ServerLibraryEntry) {
        store.update(sourceId) { ServerLibraryEntry(leaving = true, downloadId = before.downloadId) }
        running?.takeIf { it.sourceId == sourceId }?.job?.cancel()
        stopSaving(sourceId, before)
        scope.launch(ioDispatcher) { removeLeft(sourceId) }
    }

    @OptIn(FlowPreview::class)
    override fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch(ioDispatcher) {
            store.entries.value.filterValues { it.leaving && !it.enabled }.keys.forEach { removeLeft(it) }
        }
        scope.launch(ioDispatcher) {
            val held = settingsRepository.observeSettings().map { it.networking.isOffline || it.networking.holdsBack(SaverTopic.SYNC) }
            held.distinctUntilChanged().collect { isHeld ->
                val now = System.currentTimeMillis()
                if (!isHeld && running == null && store.entries.value.values.any { it.isDue(now) }) scheduler.request(afterRunning = false)
            }
        }
        scope.launch(ioDispatcher) { followServers() }
        scope.launch(ioDispatcher) {
            taildrive.observeSettings().map { it.startFolder?.key.orEmpty() }.distinctUntilChanged().collect { folder ->
                val entry = store[ServerLibraryRepository.TAILDRIVE]
                if (entry.enabled && entry.folder != null && entry.folder != folder) syncNow(ServerLibraryRepository.TAILDRIVE)
            }
        }
        scope.launch(ioDispatcher) { indexer.added.debounce(SETTLE_MS).collect { rows.withLock { swapSaved() } } }
        scope.launch(ioDispatcher) {
            downloadFolder.restored.collect {
                store.entries.value.filterValues { it.mode == ServerLibraryMode.DOWNLOAD }.keys.forEach { saveSongs(it) }
            }
        }
    }

    /** Only a server that goes away while the app runs was removed; a list that starts without it may just be unreadable. */
    private suspend fun followServers() {
        var before = emptySet<String>()
        servers.servers.filterNotNull().collect { current ->
            val ids = current.mapTo(HashSet(), MusicServer::id)
            (before - ids).forEach { id ->
                setMode(id, ServerLibraryMode.OFF)
                rows.withLock { indexer.setReachable(ServerLibraryReader.addressesOf(id), reachable = false) }
            }
            // The same server gets the same id again, so its songs in playlists play again.
            (ids - before).forEach { id -> indexer.setReachable(ServerLibraryReader.addressesOf(id), reachable = true) }
            before = ids
        }
    }

    /** Called by the worker. Brings in every source that is due; false when one of them couldn't be read. */
    suspend fun runDue(): Boolean {
        val tried = HashSet<String>()
        var complete = true
        while (true) {
            val now = System.currentTimeMillis()
            val (sourceId, _) = store.entries.value.entries
                .firstOrNull { (id, entry) -> id !in tried && entry.isDue(now) }
                ?: return complete
            tried += sourceId
            complete = sync(sourceId) && complete
        }
    }

    private suspend fun sync(sourceId: String): Boolean = rows.withLock {
        if (!store[sourceId].enabled) return true
        setLive(sourceId) { Live(running = true) }
        try {
            supervisorScope {
                val job = async(ioDispatcher) { bringIn(sourceId) }
                running = Running(sourceId, job)
                if (!store[sourceId].enabled) job.cancel()
                job.await()
            }
            setLive(sourceId) { it.copy(running = false) }
            if (store[sourceId].mode == ServerLibraryMode.DOWNLOAD) saveSongs(sourceId)
            true
        } catch (cancelled: CancellationException) {
            // The source was switched off; the worker itself goes on with the others.
            currentCoroutineContext().ensureActive()
            true
        } catch (error: Exception) {
            Log.w(TAG, "The library wasn't updated: ${error.javaClass.simpleName} ${error.message}")
            setLive(sourceId) { it.copy(failure = error.userMessage ?: "Something went wrong while reading the songs.") }
            false
        } finally {
            running = null
            setLive(sourceId) { it.copy(running = false) }
        }
    }

    private suspend fun bringIn(sourceId: String) {
        val folder = if (sourceId == ServerLibraryRepository.TAILDRIVE) currentFolder() else null
        val before = rowsOf(sourceId)
        val recycled = before.filter { it.isDeleted }.mapTo(HashSet()) { it.id }
        val library = songDao.getDuplicateCandidates()
        val owned = SongMatcher(library.filter { !LibraryStreams.isStream(it.mediaUri) || isOtherSource(it, sourceId) })
        val uploads = SongMatcher(library.filter { LibraryStreams.isStream(it.mediaUri) && !LibraryStreams.isOwn(it.mediaUri) })
        val seen = HashSet<Long>()
        val kept = HashSet<Long>()
        val unread = ArrayList<String>()
        reader.read(
            sourceId,
            object : ServerLibraryReader.Sink {
                override val known = before.mapNotNull { row -> LibraryStreams.parse(row.mediaUri)?.let { it.sourceUrl to row } }.toMap()

                override suspend fun add(items: List<RawScanItem>) {
                    val wanted = items.filter { seen.add(it.id) && owned.find(it.title, it.artist, it.durationMs) == null }
                    wanted.chunked(BATCH).forEach { indexer.indexStreams(it) }
                    for (item in wanted) {
                        kept += item.id
                        if (item.id in recycled) continue
                        uploads.find(item.title, item.artist, item.durationMs)?.let { indexer.replaceStream(streamId = it.id, localId = item.id) }
                    }
                }

                override fun progress(checked: Int, total: Int) = setLive(sourceId) { it.copy(checked = checked, total = total) }

                override fun skipped(address: String) {
                    unread += address
                }
            },
        )
        // A server that is still starting up, or whose disk is away, lists nothing.
        if (seen.isEmpty() && before.any { !it.isDeleted }) throw NothingListedException()
        val left = before.filter { row ->
            val address = LibraryStreams.parse(row.mediaUri)?.sourceUrl.orEmpty()
            row.id !in kept && !(row.isDeleted && row.id in seen) && unread.none(address::startsWith)
        }
        val gone = left.filter { row ->
            val other = if (row.dateDeletedSec == null) owned.find(row.title, row.artist, row.durationMs) else null
            if (other != null) indexer.replaceStream(streamId = row.id, localId = other.id)
            other == null
        }
        indexer.removeStreams(gone.map { it.id }, keepPlaylisted = true)
        // The request ends only here, so an update that was stopped or replaced halfway is done again.
        store.updateEnabled(sourceId) {
            it.copy(requested = false, lastRunAtMs = System.currentTimeMillis(), songCount = seen.size, folder = folder)
        }
    }

    private suspend fun currentFolder(): String = taildrive.observeSettings().first().startFolder?.key.orEmpty()

    private fun isOtherSource(row: SongEntity, sourceId: String): Boolean {
        val address = LibraryStreams.parse(row.mediaUri)?.takeIf { LibraryStreams.isOwn(row.mediaUri) }?.sourceUrl ?: return false
        return store.entries.value.any { (id, entry) ->
            id != sourceId && entry.enabled && address.startsWith(ServerLibraryReader.addressesOf(id))
        }
    }

    private suspend fun rowsOf(sourceId: String): List<SongEntity> = indexer.ownRows(ServerLibraryReader.addressesOf(sourceId))

    /** Online rows whose song is a file on this device now give way to it. */
    private suspend fun swapSaved() {
        val online = indexer.ownRows().filter { it.dateDeletedSec == null }
        if (online.isEmpty()) return
        val files = SongMatcher(songDao.getDuplicateCandidates().filterNot { LibraryStreams.isStream(it.mediaUri) })
        for (row in online) {
            files.find(row.title, row.artist, row.durationMs)?.let { indexer.replaceStream(streamId = row.id, localId = it.id) }
        }
    }

    private suspend fun removeLeft(sourceId: String) = rows.withLock {
        for (part in rowsOf(sourceId).chunked(BATCH)) {
            // Switched on again meanwhile: what is still there stays.
            if (store[sourceId].enabled) break
            indexer.removeStreams(part.map { it.id }, keepPlaylisted = true)
        }
        store.update(sourceId) { it.copy(leaving = false) }
        setLive(sourceId) { Live(running = it.running, checked = it.checked, total = it.total) }
        // Songs this source stood for may be on another one, which left them out.
        val others = store.entries.value.filterValues { it.enabled }.keys - sourceId
        others.forEach { id -> store.updateEnabled(id) { it.copy(requested = true) } }
        if (others.isNotEmpty()) scheduler.request(afterRunning = running != null)
    }

    /** One download saves everything a source still has online; see [ServerDownloadWorker][com.tanos.inami.data.work.ServerDownloadWorker]. */
    private suspend fun saveSongs(sourceId: String): Unit = saving.withLock {
        val folder = downloadFolder.usableFolder()
        setLive(sourceId) { it.copy(needsDownloadFolder = folder == null) }
        if (folder == null || rowsOf(sourceId).none { !it.isDeleted }) return
        val address = MusicServerUris.library(sourceId)
        try {
            val id = downloads.enqueueOnce(
                DownloadRequest(
                    track = RemoteTrack(
                        sourceId = address,
                        sourceUrl = address,
                        title = "Songs from ${nameOf(sourceId)}",
                        backend = StreamSource.SERVER,
                    ),
                    format = DownloadFormat.FLAC,
                    destTreeUri = folder,
                    embedThumbnail = false,
                ),
            )
            store.updateEnabled(sourceId) { it.copy(downloadId = id) }
            if (store[sourceId].mode != ServerLibraryMode.DOWNLOAD) downloads.cancel(id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "The songs weren't queued: ${error.javaClass.simpleName}")
            setLive(sourceId) { it.copy(failure = error.userMessage ?: "The downloads couldn't start.") }
        }
    }

    private fun stopSaving(sourceId: String, before: ServerLibraryEntry) {
        val id = before.downloadId ?: return
        scope.launch(ioDispatcher) {
            saving.withLock { if (store[sourceId].mode != ServerLibraryMode.DOWNLOAD) runCatching { downloads.cancel(id) } }
        }
    }

    private fun nameOf(sourceId: String): String =
        if (sourceId == ServerLibraryRepository.TAILDRIVE) "Taildrive"
        else servers.servers.value?.firstOrNull { it.id == sourceId }?.name ?: "your server"

    private fun setLive(sourceId: String, change: (Live) -> Live) = live.update { it + (sourceId to change(it[sourceId] ?: Live())) }

    private class NothingListedException :
        UserFacingException("It lists no songs right now, so the ones in your library stay as they were.")

    private companion object {
        const val TAG = "ServerLibrary"
        const val BATCH = 200
        const val SETTLE_MS = 2_000L
    }
}
