package com.tanos.inami.data.storage

import com.tanos.inami.data.StorageCleanResult
import android.util.Log
import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.FavoritesRepository
import com.tanos.inami.data.LastFmHistoryImportState
import com.tanos.inami.data.LastFmHistoryRepository
import com.tanos.inami.data.history.LastFmHistoryAggregator
import com.tanos.inami.data.history.LastFmSongLinker
import com.tanos.inami.data.SettingsRepository
import com.tanos.inami.data.StorageCleaner
import com.tanos.inami.data.StorageSenseRepository
import com.tanos.inami.data.TelemetryRepository
import com.tanos.inami.database.LibraryFormatRow
import com.tanos.inami.database.SongSignalsRow
import com.tanos.inami.database.StorageSenseDao
import com.tanos.inami.database.StreamUrlCacheDao
import com.tanos.inami.model.CleanableItem
import com.tanos.inami.model.DeviceStorage
import com.tanos.inami.model.ForgottenQuery
import com.tanos.inami.model.ForgottenReason
import com.tanos.inami.model.ForgottenSignalSource
import com.tanos.inami.model.ForgottenSort
import com.tanos.inami.model.ForgottenTrack
import com.tanos.inami.model.ForgottenTracksResult
import com.tanos.inami.model.InamiFootprint
import com.tanos.inami.model.LibraryFormatUsage
import com.tanos.inami.model.MusicFootprint
import com.tanos.inami.model.StorageArea
import com.tanos.inami.model.StorageAreaUsage
import com.tanos.inami.model.StorageCleanTarget
import com.tanos.inami.model.StorageSnapshot
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class StorageSenseRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: StorageSenseDao,
    private val streamUrlCacheDao: StreamUrlCacheDao,
    private val telemetry: Lazy<TelemetryRepository>,
    private val lastFmHistory: Lazy<LastFmHistoryRepository>,
    private val lastFmAggregator: Lazy<LastFmHistoryAggregator>,
    private val lastFmLinker: Lazy<LastFmSongLinker>,
    private val favorites: FavoritesRepository,
    private val settingsRepository: SettingsRepository,
    private val cleaners: Set<@JvmSuppressWildcards StorageCleaner>,
    @param:Dispatcher(InamiDispatcher.IO) private val io: CoroutineDispatcher,
) : StorageSenseRepository {

    private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }

    /** One clean at a time; a second tap while files are being deleted waits instead of racing it. */
    private val cleanLock = Mutex()
    private val measureLock = Mutex()

    private val _latest = MutableStateFlow<StorageSnapshot?>(null)
    override val latest: StateFlow<StorageSnapshot?> = _latest.asStateFlow()

    override suspend fun measure(): StorageSnapshot = withContext(io) {
        coroutineScope {
            val music = async { musicFootprint() }
            val inami = async { inamiFootprint() }
            StorageSnapshot(
                device = deviceStorage(),
                inami = inami.await(),
                music = music.await(),
                measuredAtMs = System.currentTimeMillis(),
            )
        }.also { snapshot ->
            _latest.value = snapshot
            preferences.edit().putLong(LAST_BYTES_KEY, snapshot.inami.totalBytes).apply()
        }
    }

    override suspend fun measureIfOlderThan(maxAgeMs: Long) = measureLock.withLock {
        val last = _latest.value
        if (last == null || System.currentTimeMillis() - last.measuredAtMs >= maxAgeMs) measure()
    }

    override suspend fun lastKnownBytes(): Long? = withContext(io) {
        preferences.getLong(LAST_BYTES_KEY, -1L).takeIf { it >= 0L }
    }

    override suspend fun clean(targets: Set<StorageCleanTarget>): StorageCleanResult = cleanLock.withLock {
        withContext(io) {
            var freed = 0L
            val failed = LinkedHashSet<StorageCleanTarget>()
            StorageCleanTarget.entries.filter { it in targets }.forEach { target ->
                try {
                    freed += cleanOne(target)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Couldn't clean $target", error)
                    failed += target
                }
            }
            _latest.value = null
            StorageCleanResult(freed, failed)
        }
    }

    private suspend fun cleanOne(target: StorageCleanTarget): Long = when (target) {
        StorageCleanTarget.EXPIRED_STREAM_LINKS -> {
            streamUrlCacheDao.deleteExpired(System.currentTimeMillis())
            0L
        }
        StorageCleanTarget.TELEMETRY -> {
            telemetry.get().reset()
            0L
        }
        StorageCleanTarget.LAST_FM_HISTORY -> {
            val folder = StorageFolders.lastFmHistory(context)
            val before = folder.treeSize()
            dao.lastFmHistoryUsers().forEach { lastFmHistory.get().deleteHistory(it) }
            (before - folder.treeSize()).coerceAtLeast(0L)
        }
        else -> cleaners.filter { it.target == target }.sumOf { it.clean() }
    }

    override suspend fun forgottenTracks(query: ForgottenQuery): ForgottenTracksResult = withContext(io) {
        catchUpLastFmHistory()
        val rows = dao.listeningSignals()
        val favoriteIds = favorites.observeFavorites().first()
        val kept = keptIds()
        val origins = DownloadOrigins(context, settingsRepository.observeSettings().first().downloadTreeUri)
        val downloaded = origins.downloadedIds(dao.libraryFiles())
        val nowSec = System.currentTimeMillis() / 1_000L
        val cutoffSec = nowSec - query.window.days * SECONDS_PER_DAY
        var keptCount = 0
        var protectedCount = 0
        val tracks = rows.mapNotNull { row ->
            val signal = newestSignal(row)
            val reference = maxOf(signal?.second ?: 0L, row.dateAddedSec)
            when {
                reference > cutoffSec -> null
                row.id in favoriteIds || row.lovedAnywhere -> {
                    protectedCount++
                    null
                }
                row.id in kept -> {
                    keptCount++
                    null
                }
                !query.includePlaylistTracks && row.playlistCount > 0 -> null
                query.onlyDownloadedByInami && row.id !in downloaded -> null
                else -> row.toForgotten(signal, row.id in downloaded)
            }
        }
        val sorted = when (query.sort) {
            ForgottenSort.LARGEST -> tracks.sortedByDescending(ForgottenTrack::sizeBytes)
            ForgottenSort.OLDEST -> tracks.sortedBy { it.lastActiveSec ?: it.dateAddedSec }
            ForgottenSort.NAME -> tracks.sortedBy { it.title.lowercase() }
        }
        ForgottenTracksResult(
            tracks = sorted,
            totalBytes = sorted.sumOf(ForgottenTrack::sizeBytes),
            keptCount = keptCount,
            protectedCount = protectedCount,
            lastFmLinked = rows.any { it.lastFmSec != null },
            lastFmPartial = dao.incompleteLastFmImports() > 0,
            telemetryUsed = rows.any { (it.lastTelemetryMs ?: 0L) > 0L },
        )
    }

    /**
     * Brings whatever Last.fm history exists into the signals, finished or not: finalized chunks a paused, failed or
     * interrupted download never aggregated are applied, and library links are refreshed. While a download runs the
     * importer aggregates each chunk itself, so this stays out of its way; the query still reads the staged scrobbles.
     */
    private suspend fun catchUpLastFmHistory() {
        val users = dao.lastFmHistoryUsers()
        if (users.isEmpty() || lastFmHistory.get().importState.value.isRunning()) return
        users.forEach { user -> quietly { lastFmAggregator.get().applyPending(user) } }
        quietly { lastFmLinker.get().refresh() }
    }

    private suspend inline fun quietly(block: () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }

    private fun LastFmHistoryImportState.isRunning(): Boolean = when (this) {
        is LastFmHistoryImportState.Preparing,
        is LastFmHistoryImportState.WaitingForNetwork,
        is LastFmHistoryImportState.Building,
        is LastFmHistoryImportState.Downloading,
        is LastFmHistoryImportState.Retrying,
        -> true
        else -> false
    }

    /** Newest scrobble from linked, name-matched or still-staged history. */
    private val SongSignalsRow.lastFmSec: Long?
        get() = listOfNotNull(lastScrobbleSec, lastNamedScrobbleSec, lastStagedScrobbleSec).filter { it > 0L }.maxOrNull()

    /** Linked and name-matched rows describe the same aggregates, so the larger wins; staged ones come on top. */
    private val SongSignalsRow.totalScrobbles: Long
        get() = maxOf(scrobbles, namedScrobbles) + stagedScrobbles

    private val SongSignalsRow.lovedAnywhere: Boolean
        get() = lovedOnLastFm || namedLoved || stagedLoved

    override suspend fun keep(songIds: Collection<Long>) = withContext(io) {
        val updated = keptIds() + songIds
        preferences.edit().putStringSet(KEPT_KEY, updated.mapTo(HashSet(), Long::toString)).apply()
    }

    override suspend fun resetKept() = withContext(io) {
        preferences.edit().remove(KEPT_KEY).apply()
    }

    override suspend fun recycledSongIds(): List<Long> = withContext(io) { dao.recycledFiles().map { it.id } }

    override suspend fun libraryFormats(): List<LibraryFormatUsage> = withContext(io) { dao.libraryFormats().map { it.toUsage() } }

    private fun LibraryFormatRow.toUsage() = LibraryFormatUsage(
        mimeType = mimeType,
        songs = songs,
        bytes = bytes,
        hiResSongs = hiResSongs,
        maxSampleRate = maxSampleRate,
    )

    private fun keptIds(): Set<Long> =
        preferences.getStringSet(KEPT_KEY, emptySet()).orEmpty().mapNotNullTo(HashSet(), String::toLongOrNull)

    private fun newestSignal(row: SongSignalsRow): Pair<ForgottenSignalSource, Long>? = listOfNotNull(
        row.lastLibraryPlaySec?.let { ForgottenSignalSource.LIBRARY to it },
        row.lastStreamPlaySec?.let { ForgottenSignalSource.STREAMING to it },
        row.lastFmSec?.let { ForgottenSignalSource.LAST_FM to it },
        row.lastTelemetryMs?.takeIf { it > 0L }?.let { ForgottenSignalSource.TELEMETRY to it / 1_000L },
    ).filter { it.second > 0L }.maxByOrNull { it.second }

    private fun SongSignalsRow.toForgotten(
        signal: Pair<ForgottenSignalSource, Long>?,
        downloadedByInami: Boolean,
    ): ForgottenTrack {
        val skips = maxOf(startedPlays - completedPlays, telemetrySkips.toInt())
        val starts = maxOf(startedPlays, completedPlays + telemetrySkips.toInt())
        val reasons = buildList {
            add(if (signal == null) ForgottenReason.NeverPlayed(dateAddedSec) else ForgottenReason.LastActive(signal.second))
            if (starts >= MIN_STARTS_FOR_SKIP_REASON && skips * 3 >= starts * 2) add(ForgottenReason.MostlySkipped(skips, starts))
        }
        return ForgottenTrack(
            songId = id,
            title = title,
            artist = artist,
            album = album,
            artworkUri = artworkUri,
            mimeType = mimeType.takeIf(String::isNotBlank),
            sizeBytes = sizeBytes,
            durationMs = durationMs,
            dateAddedSec = dateAddedSec,
            lastActiveSec = signal?.second,
            lastActiveSource = signal?.first,
            completedPlays = completedPlays,
            scrobbles = totalScrobbles,
            playlistCount = playlistCount,
            downloadedByInami = downloadedByInami,
            reasons = reasons,
        )
    }

    private suspend fun musicFootprint(): MusicFootprint {
        val formats = dao.libraryFormats()
        val files = dao.libraryFiles()
        val recycled = dao.recycledFiles()
        val origins = DownloadOrigins(context, settingsRepository.observeSettings().first().downloadTreeUri)
        val downloaded = origins.downloadedIds(files)
        return MusicFootprint(
            songs = formats.sumOf { it.songs },
            bytes = formats.sumOf { it.bytes },
            durationMs = formats.sumOf { it.durationMs },
            downloadedSongs = downloaded.size,
            downloadedBytes = files.filter { it.id in downloaded }.sumOf { it.sizeBytes },
            recycledSongs = recycled.size,
            recycledBytes = recycled.sumOf { it.sizeBytes },
            onlineSongs = dao.onlineSongCount(),
            unavailableSongs = dao.unavailableSongCount(),
            formats = formats.map { it.toUsage() },
        )
    }

    private suspend fun inamiFootprint(): InamiFootprint {
        val walked = StorageFolders.byArea(context).mapValues { (_, folders) -> folders.sumOf(File::treeSize) }
        val system = systemStats()
        val appBytes = system?.first ?: apkBytes()
        val walkedTotal = walked.values.sum()
        val total = system?.let { it.first + it.second } ?: (appBytes + dataFolderBytes())
        val other = (total - appBytes - walkedTotal).coerceAtLeast(0L)
        val areas = buildList {
            add(StorageAreaUsage(StorageArea.APP, appBytes))
            walked.forEach { (area, bytes) -> add(StorageAreaUsage(area, bytes)) }
            add(StorageAreaUsage(StorageArea.OTHER, other))
        }.sortedByDescending(StorageAreaUsage::bytes)
        return InamiFootprint(
            totalBytes = maxOf(total, appBytes + walkedTotal),
            areas = areas,
            cleanable = cleanableItems(),
            systemMeasured = system != null,
        )
    }

    private suspend fun cleanableItems(): List<CleanableItem> = buildList {
        cleaners.distinctBy(StorageCleaner::target).forEach { cleaner ->
            val bytes = cleaners.filter { it.target == cleaner.target }.sumOf { runCatching { it.sizeBytes() }.getOrDefault(0L) }
            add(CleanableItem(cleaner.target, bytes, entries = null))
        }
        add(
            CleanableItem(
                StorageCleanTarget.EXPIRED_STREAM_LINKS,
                bytes = null,
                entries = dao.expiredStreamLinkCount(System.currentTimeMillis()),
            ),
        )
        add(
            CleanableItem(
                StorageCleanTarget.TELEMETRY,
                bytes = null,
                entries = dao.telemetryEventCount() + dao.telemetryCounterCount(),
            ),
        )
        if (dao.lastFmHistoryUsers().isNotEmpty()) {
            add(CleanableItem(StorageCleanTarget.LAST_FM_HISTORY, StorageFolders.lastFmHistory(context).treeSize(), entries = null))
        }
    }.sortedBy { it.target.ordinal }

    /** App code and data as Android counts them; an app may always read its own statistics. */
    private fun systemStats(): Pair<Long, Long>? = runCatching {
        val manager = context.getSystemService(StorageStatsManager::class.java) ?: return null
        val stats = manager.queryStatsForUid(StorageManager.UUID_DEFAULT, Process.myUid())
        stats.appBytes to stats.dataBytes
    }.getOrNull()

    private fun apkBytes(): Long {
        val info = context.applicationInfo
        val apks = listOfNotNull(info.sourceDir) + info.splitSourceDirs.orEmpty()
        return apks.sumOf { File(it).length() } + File(info.nativeLibraryDir).treeSize()
    }

    private fun dataFolderBytes(): Long =
        context.dataDir.treeSize() + (context.getExternalFilesDir(null)?.parentFile?.treeSize() ?: 0L)

    private fun deviceStorage(): DeviceStorage = runCatching {
        val manager = context.getSystemService(StorageStatsManager::class.java)
        DeviceStorage(
            totalBytes = manager.getTotalBytes(StorageManager.UUID_DEFAULT),
            freeBytes = manager.getFreeBytes(StorageManager.UUID_DEFAULT),
        )
    }.getOrElse {
        val stat = StatFs(Environment.getDataDirectory().path)
        DeviceStorage(totalBytes = stat.totalBytes, freeBytes = stat.availableBytes)
    }

    private companion object {
        const val TAG = "StorageSense"
        const val PREFERENCES = "storage_sense"
        const val KEPT_KEY = "kept_song_ids"
        const val LAST_BYTES_KEY = "last_bytes"
        const val SECONDS_PER_DAY = 86_400L
        const val MIN_STARTS_FOR_SKIP_REASON = 3
    }
}
