package com.tanos.inami.data.scan

import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.tanos.inami.model.DuplicateRules

import android.net.Uri
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.common.diagnostics.FakeLibrary
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.data.OwnNetwork
import com.tanos.inami.data.ScanState
import com.tanos.inami.data.internal.ReplayGainReader
import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.AlbumEntity
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.ArtistEntity
import com.tanos.inami.data.GenreCurator
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class LibraryIndexer @Inject constructor(
    private val songDao: SongDao,
    private val artistDao: ArtistDao,
    private val albumDao: AlbumDao,
    private val genreCurator: GenreCurator,
    private val replayGainReader: ReplayGainReader,
    private val embeddedTagReader: EmbeddedTagReader,
    private val mediaStoreScanner: MediaStoreScanner,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    /** Scans the user started or waits for. Quiet ones, which follow a download or a change on the phone, stay out. */
    val scanState = MutableStateFlow<ScanState>(ScanState.Idle)

    private val indexing = Mutex()

    private val _added = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Files on this device joined the library, whether a scan was shown or quiet. */
    val added: SharedFlow<Unit> = _added.asSharedFlow()

    private val shownScans = AtomicInteger(0)

    /** Shows [scan] from its first moment. One that is stopped halfway goes quietly, unless another has taken over. */
    suspend fun <T> shown(scan: suspend () -> T): T {
        shownScans.incrementAndGet()
        scanState.value = ScanState.Scanning(scanned = 0, total = 0)
        try {
            return scan()
        } finally {
            if (shownScans.decrementAndGet() == 0) {
                scanState.update { if (it is ScanState.Scanning) ScanState.Idle else it }
            }
        }
    }

    private fun publish(state: ScanState, quiet: Boolean) {
        if (!quiet) scanState.value = state
    }

    suspend fun findLegacyDebugCorruption(): Set<Long> = withContext(ioDispatcher) {
        val songs = songDao.getAllActive()
        val hasLegacyDamage = songs.any {
            it.mediaUri.startsWith("debug-missing://") || it.needsArtworkRepair()
        }
        if (!hasLegacyDamage) emptySet() else {
            songs.filterTo(mutableSetOf()) {
                it.mediaUri.startsWith("debug-missing://") ||
                    it.artworkUri == null ||
                    it.needsArtworkRepair()
            }.mapTo(mutableSetOf()) { it.id }
        }
    }

    suspend fun requiresSafRecovery(repairIds: Set<Long>): Boolean = withContext(ioDispatcher) {
        songDao.getAllActive().any {
            it.id in repairIds && it.id < 0 && it.mediaUri.startsWith("debug-missing://")
        }
    }

    suspend fun refreshOnLaunch(
        mediaStoreItems: List<RawScanItem>,
        forcedRepairIds: Set<Long> = emptySet(),
        quiet: Boolean = false,
    ): ScanState.Done =
        withContext(ioDispatcher) {
            val existing = songDao.getAllActive()
            val known = songsByIds(mediaStoreItems.map { it.id })
                .filter { !it.isDeleted || it.duplicateOfId != null || it.dateDeletedSec != null }
                .mapTo(HashSet()) { it.mediaUri }
            val newItems = mediaStoreItems.filter { it.sourceUri !in known }
            val artworkRepairs = existing.filter {
                it.needsArtworkRepair() || (it.id in forcedRepairIds && it.artworkUri == null)
            }
            val totalWork = newItems.size + artworkRepairs.size

            if (totalWork == 0) {
                val done = ScanState.Done(added = 0, updated = 0, removed = 0)
                publish(done, quiet)
                return@withContext done
            }

            val completed = AtomicInteger(0)
            val repaired = coroutineScope {
                val limiter = Semaphore(MAX_PARALLEL_TAG_READS)
                artworkRepairs.map { prior ->
                    async {
                        limiter.withPermit {
                            val raw = prior.toRawScanItem(artworkUri = null)
                            val repairedArtwork = embeddedTagReader.enrich(raw).artworkUri
                            val didRepair = repairedArtwork != null
                            if (didRepair) {
                                songDao.update(prior.copy(artworkUri = repairedArtwork))
                                prior.albumId?.let { albumDao.updateArtwork(it, repairedArtwork) }
                            }
                            publish(ScanState.Scanning(scanned = completed.incrementAndGet(), total = totalWork), quiet)
                            didRepair
                        }
                    }
                }.awaitAll().count { it }
            }

            if (newItems.isNotEmpty()) {
                val indexed = index(newItems, quiet = quiet)
                indexed.copy(updated = indexed.updated + repaired).also { publish(it, quiet) }
            } else {
                ScanState.Done(added = 0, updated = repaired, removed = 0)
                    .also { publish(it, quiet) }
            }
        }

    /**
     * Brings [items] into the library. Songs that aren't among them are removed only where [removal] says the scan
     * looked: a scan of the picked folders knows nothing about the rest of the phone, and the other way round.
     */
    suspend fun index(
        items: List<RawScanItem>,
        removal: ScanCoverage? = null,
        quiet: Boolean = false,
    ): ScanState.Done = indexing.withLock { indexLocked(items, removal, quiet) }

    private suspend fun indexLocked(
        items: List<RawScanItem>,
        removal: ScanCoverage?,
        quiet: Boolean,
    ): ScanState.Done = withContext(ioDispatcher) {
        val startNs = System.nanoTime()
        embeddedTagReader.clearArtworkProbes()
        val existing = songDao.getDuplicateCandidates()
        val knownById = songsByIds(items.map { it.id }).associateBy { it.id }

        val returned = ArrayList<Long>()
        val candidates = items.mapNotNull { raw ->
            val prior = knownById[raw.id] ?: return@mapNotNull raw to true
            // The file of a song in the recycling bin is still there; only the user takes it out again.
            if (prior.dateDeletedSec != null) return@mapNotNull null
            val isBack = prior.isDeleted && prior.duplicateOfId == null
            when {
                prior.changedBy(raw) || prior.needsArtworkRepair() || prior.hasUnresolvableArtwork() -> raw to isBack
                isBack -> null.also { returned += raw.id }
                else -> null
            }
        }
        returned.chunked(STREAM_BIND_CHUNK).forEach { songDao.revive(it) }
        val added = candidates.count { it.second } + returned.size
        val updated = candidates.count { !it.second }
        val completed = AtomicInteger(0)
        val toUpsert = coroutineScope {
            val limiter = Semaphore(MAX_PARALLEL_TAG_READS)
            candidates.map { (raw, _) ->
                async {
                    limiter.withPermit {
                        val item = withGains(embeddedTagReader.enrich(raw))
                        publish(ScanState.Scanning(scanned = completed.incrementAndGet(), total = candidates.size), quiet)
                        item
                    }
                }
            }.awaitAll().withSiblingArtwork(existing)
        }

        if (toUpsert.isNotEmpty()) {
            songDao.upsert(toUpsert.map { it.toEntity() })
            indexCatalog(toUpsert)
        }

        val scannedIds = items.mapTo(HashSet()) { it.id }
        val removedIds = if (removal == null) {
            emptyList()
        } else {
            existing.filter {
                it.id !in scannedIds && !FakeLibrary.isFake(it.mediaUri) && !LibraryStreams.isStream(it.mediaUri) &&
                    removal.covers(it.mediaUri)
            }.map { it.id }
        }
        removedIds.chunked(STREAM_BIND_CHUNK).forEach { songDao.softDelete(it) }

        val done = ScanState.Done(added = added, updated = updated, removed = removedIds.size)
        publish(done, quiet)
        if (added > 0) _added.tryEmit(Unit)
        PerfDiagnostics.event("scan") {
            "ms=${PerfDiagnostics.ms(System.nanoTime() - startNs)} items=${items.size} existing=${existing.size} " +
                "added=$added updated=$updated removed=${removedIds.size} coverage=$removal quiet=$quiet"
        }
        done
    }

    /**
     * Adds or refreshes online library rows ([LibraryStreams]) with their artists and albums. Rows the user recycled
     * or that were hidden as duplicates stay as they are; play history, playlists and the date added are kept.
     */
    suspend fun indexStreams(items: List<RawScanItem>): Unit = withContext(ioDispatcher) {
        if (items.isEmpty()) return@withContext
        val prior = songsByIds(items.map { it.id }).associateBy { it.id }
        val changed = items.filter { item ->
            val old = prior[item.id] ?: return@filter true
            !old.isDeleted && (old.mediaUri != item.sourceUri || old.title != item.title ||
                old.artist != item.artist || old.album != item.album || old.durationMs != item.durationMs ||
                (LibraryStreams.isOwn(item.sourceUri) && old.differsOnServer(item)))
        }
        if (changed.isEmpty()) return@withContext
        // A row from an older id scheme can hold the same upload; it steps aside for the new row and hands over
        // its playlist entries, since the media URI must stay unique.
        val displaced = changed.filterNot { LibraryStreams.isOwn(it.sourceUri) }.mapNotNull { item ->
            songDao.getByUri(item.sourceUri)?.takeIf { it.id != item.id }?.let { old ->
                songDao.update(old.copy(mediaUri = "${old.mediaUri}#replaced-${old.id}"))
                old.id to item.id
            }
        }
        val nowSec = System.currentTimeMillis() / 1_000
        val catalog = catalogOf(changed)
        songDao.upsert(
            changed.map { item ->
                val old = prior[item.id]
                val artistId = catalog.artistOf(item)
                item.toEntity().copy(
                    artistId = artistId,
                    albumId = catalog.albumOf(item),
                    artworkUri = item.artworkUri ?: old?.artworkUri,
                    dateAddedSec = old?.dateAddedSec ?: nowSec,
                )
            },
        )
        displaced.forEach { (oldId, newId) -> replaceStream(streamId = oldId, localId = newId) }
        for (item in changed) {
            val genres = splitGenres(item.genre)
            if (genres.isNotEmpty()) linkGenres(item.id, genres)
        }
    }

    /** What an update of a server's songs can change besides the names. */
    private fun SongEntity.differsOnServer(item: RawScanItem): Boolean =
        (item.artworkUri != null && artworkUri != item.artworkUri) ||
            (item.trackNumber > 0 && trackNumber != item.trackNumber) ||
            sizeBytes != item.sizeBytes || dateModifiedSec != item.dateModifiedSec

    suspend fun songsByIds(ids: Collection<Long>): List<SongEntity> = withContext(ioDispatcher) {
        ids.chunked(STREAM_BIND_CHUNK).flatMap { songDao.getByIds(it) }
    }

    /** Online rows from the web, such as Last.fm favourites; see [ownRows] for those on the user's own servers. */
    suspend fun streamRows(): List<SongEntity> = withContext(ioDispatcher) {
        val (ownLow, ownHigh) = LibraryStreams.ownRange()
        songDao.getByUriRange(LibraryStreams.URI_LOW, ownLow) + songDao.getByUriRange(ownHigh, LibraryStreams.URI_HIGH)
    }

    /** Rows of songs on the user's own servers whose address starts with [address]. */
    suspend fun ownRows(address: String = ""): List<SongEntity> = withContext(ioDispatcher) {
        val (low, high) = LibraryStreams.ownRange(address)
        songDao.getByUriRange(low, high)
    }

    /** Whether songs under [address] can play. The ones that can't leave the library lists and are marked in playlists. */
    suspend fun setReachable(address: String, reachable: Boolean): Unit = withContext(ioDispatcher) {
        val (low, high) = LibraryStreams.ownRange(address)
        songDao.setUnavailable(low, high, unavailable = !reachable)
    }

    /** Removes online rows; with [keepPlaylisted] the ones the user put in a playlist stay. Returns the removed ids. */
    suspend fun removeStreams(ids: Collection<Long>, keepPlaylisted: Boolean): List<Long> = withContext(ioDispatcher) {
        if (ids.isEmpty()) return@withContext emptyList()
        val kept = if (keepPlaylisted) ids.chunked(STREAM_BIND_CHUNK).flatMapTo(HashSet()) { songDao.playlistedIds(it) } else emptySet()
        val removed = ids.filter { it !in kept }
        removed.chunked(STREAM_BIND_CHUNK).forEach { songDao.deleteByIds(it) }
        removed
    }

    /** Swaps an online row for the device file of the same song, carrying its playlist entries over. */
    suspend fun replaceStream(streamId: Long, localId: Long): Unit = withContext(ioDispatcher) {
        songDao.movePlaylistEntries(fromId = streamId, toId = localId)
        songDao.moveOnlineRowBacking(fromId = streamId, toId = localId)
        songDao.deleteByIds(listOf(streamId))
    }

    private fun withGains(item: RawScanItem): RawScanItem {
        if (item.trackGainDb != null || item.albumGainDb != null) return item
        val gains = replayGainReader.read(item.sourceUri)
        if (gains.isEmpty) return item
        return item.copy(trackGainDb = gains.trackGainDb, albumGainDb = gains.albumGainDb)
    }

    private class Catalog(private val artistIds: Map<String, Long>, private val albumIds: Map<Pair<String, Long?>, Long>) {
        fun artistOf(item: RawScanItem): Long? = artistIds[item.artist.normalizedOrUnknown(UNKNOWN_ARTIST)]

        fun albumOf(item: RawScanItem): Long? = albumIds[item.album.normalizedOrUnknown(UNKNOWN_ALBUM) to artistOf(item)]
    }

    /** Adds the artists and albums of [items] that are missing. */
    private suspend fun catalogOf(items: List<RawScanItem>): Catalog {
        val artistNames = items.map { it.artist.normalizedOrUnknown(UNKNOWN_ARTIST) }.distinct()
        artistDao.insertArtists(artistNames.map { ArtistEntity(name = it) })
        val artistIdByName = HashMap<String, Long>(artistNames.size)
        for (name in artistNames) artistDao.getByName(name)?.let { artistIdByName[name] = it.id }

        val tracksByAlbum = items.groupBy {
            it.album.normalizedOrUnknown(UNKNOWN_ALBUM) to it.artist.normalizedOrUnknown(UNKNOWN_ARTIST)
        }
        val albumKeys = tracksByAlbum.keys.toList()
        val albumEntities = albumKeys.map { key ->
            val (albumName, artistName) = key
            val artistId = artistIdByName[artistName]
            val tracks = tracksByAlbum.getValue(key)
            val track = tracks.firstOrNull { it.artworkUri != null } ?: tracks.first()
            AlbumEntity(
                name = albumName,
                artistId = artistId,
                year = track.year.takeIf { it > 0 },
                artworkUri = track.artworkUri,
            )
        }
        albumDao.upsertAlbums(albumEntities)
        val albumIdByKey = HashMap<Pair<String, Long?>, Long>(albumKeys.size)
        albumKeys.forEachIndexed { index, (albumName, artistName) ->
            val artistId = artistIdByName[artistName]
            val album = albumDao.getByNameAndArtist(albumName, artistId) ?: return@forEachIndexed
            albumIdByKey[albumName to artistId] = album.id
            val artwork = albumEntities[index].artworkUri
            // A server gives a changed cover a new address, and the old one may stop working.
            val isOutdated = OwnNetwork.isOwn(album.artworkUri) && OwnNetwork.isOwn(artwork)
            if (artwork != null && artwork != album.artworkUri && (isOutdated || !embeddedTagReader.isUsableArtwork(album.artworkUri))) {
                albumDao.updateArtwork(album.id, artwork)
            }
        }
        return Catalog(artistIdByName, albumIdByKey)
    }

    private suspend fun indexCatalog(items: List<RawScanItem>) {
        val catalog = catalogOf(items)
        for (item in items) {
            val artistId = catalog.artistOf(item)
            val albumId = catalog.albumOf(item)

            val row = songDao.getByUri(item.sourceUri) ?: continue
            if (row.artistId != artistId || row.albumId != albumId) {
                songDao.update(row.copy(artistId = artistId, albumId = albumId))
            }

            val genres = splitGenres(item.genre)
            if (genres.isNotEmpty()) linkGenres(row.id, genres)
        }
    }

    suspend fun linkGenres(songId: Long, genres: List<String>) = genreCurator.tag(songId, genres)

    private fun splitGenres(genre: String?): List<String> = genre
        ?.split('/', ';', ',')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        .orEmpty()

    suspend fun hideDuplicates(rules: DuplicateRules): Int = withContext(ioDispatcher) {
        indexing.withLock {
            val songs = songDao.getDuplicateCandidates()
            val groups = resolveDuplicates(songs, rules, fileKeys(songs))
            songDao.replaceDuplicates(groups.associate { it.keeperId to it.duplicateIds })
            groups.sumOf { it.duplicateIds.size }
        }
    }

    /** A file in a picked folder is listed by MediaStore too; its place on the phone tells that both are one song. */
    private suspend fun fileKeys(songs: List<SongEntity>): Map<Long, String> {
        val picked = buildMap {
            songs.filter { isPickedFolderFile(it.mediaUri) }.forEach { song ->
                runCatching { DocumentsContract.getDocumentId(Uri.parse(song.mediaUri)) }.getOrNull()
                    ?.let(::storageFileKey)
                    ?.let { put(song.id, it) }
            }
        }
        if (picked.isEmpty()) return emptyMap()
        val listed = runCatching { mediaStoreScanner.fileKeys() }.getOrDefault(emptyMap())
        return listed.filterKeys { it > 0 } + picked
    }

    /** Un-hides everything previously hidden as a duplicate. */
    suspend fun unhideDuplicates() = withContext(ioDispatcher) {
        songDao.clearAllDuplicates()
    }

    suspend fun backfillMissingMetadata(): Int = withContext(ioDispatcher) {
        val stale = songDao.getActiveMissingTechMetadata()
        if (stale.isEmpty()) return@withContext 0
        val updatedCount = AtomicInteger(0)
        coroutineScope {
            val limiter = Semaphore(MAX_PARALLEL_TAG_READS)
            stale.map { prior ->
                async {
                    limiter.withPermit {
                        val enriched = embeddedTagReader.enrich(prior.toRawScanItem(artworkUri = prior.artworkUri))
                        val gainedTech = enriched.bitrate != prior.bitrate ||
                            enriched.sampleRate != prior.sampleRate ||
                            (enriched.mimeType != null && enriched.mimeType != prior.mimeType)
                        if (gainedTech) {
                            songDao.update(
                                prior.copy(
                                    bitrate = enriched.bitrate ?: prior.bitrate,
                                    sampleRate = enriched.sampleRate ?: prior.sampleRate,
                                    mimeType = enriched.mimeType ?: prior.mimeType,
                                ),
                            )
                            updatedCount.incrementAndGet()
                        }
                        val genres = splitGenres(enriched.genre)
                        if (genres.isNotEmpty()) linkGenres(prior.id, genres)
                    }
                }
            }.awaitAll()
        }
        updatedCount.get()
    }

    /**
     * Rows indexed before folder-named albums were checked still hold the folder name ("Inami") as album. Re-reads the
     * real tag of only those rows; files with no album tag drop to no album.
     */
    suspend fun repairFolderAlbums(items: List<RawScanItem>): Int = withContext(ioDispatcher) {
        val flagged = items.filter { it.albumFromFolder }
        if (flagged.isEmpty()) return@withContext 0
        val existingById = songsByIds(flagged.map { it.id }).associateBy { it.id }
        val repaired = coroutineScope {
            val limiter = Semaphore(MAX_PARALLEL_TAG_READS)
            flagged.mapNotNull { raw -> existingById[raw.id]?.takeIf { it.album == raw.album } }.map { prior ->
                async {
                    limiter.withPermit {
                        val stored = prior.toRawScanItem(artworkUri = prior.artworkUri).copy(albumFromFolder = true)
                        val album = embeddedTagReader.enrich(stored).album
                        if (album == prior.album) return@withPermit null
                        songDao.update(prior.copy(album = album))
                        stored.copy(album = album, albumFromFolder = false)
                    }
                }
            }.awaitAll().filterNotNull()
        }
        if (repaired.isNotEmpty()) indexCatalog(repaired)
        repaired.size
    }

    private fun SongEntity.changedBy(item: RawScanItem): Boolean =
        mediaUri != item.sourceUri ||
            dateModifiedSec != item.dateModifiedSec ||
            sizeBytes != item.sizeBytes ||
            (artist == UNKNOWN_ARTIST && durationMs <= 0L) ||
            // Stored by versions that kept MediaStore's placeholder for a missing tag.
            artist == MediaStore.UNKNOWN_STRING || album == MediaStore.UNKNOWN_STRING

    private fun SongEntity.hasUnresolvableArtwork(): Boolean =
        artworkUri != null && !embeddedTagReader.isUsableArtwork(artworkUri)

    /** A track with no cover of its own shows the cover another track of the same album carries. */
    private fun List<RawScanItem>.withSiblingArtwork(existing: List<SongEntity>): List<RawScanItem> {
        val wanted = mapNotNullTo(HashSet()) { item -> if (item.artworkUri == null) albumKey(item.album, item.artist) else null }
        if (wanted.isEmpty()) return this
        val artworkByAlbum = HashMap<Pair<String, String>, String>(wanted.size)
        for (item in this) {
            val key = albumKey(item.album, item.artist) ?: continue
            if (key in wanted) item.artworkUri?.let { artworkByAlbum.putIfAbsent(key, it) }
        }
        for (song in existing) {
            val key = albumKey(song.album, song.artist) ?: continue
            if (key !in wanted || key in artworkByAlbum) continue
            song.artworkUri?.takeIf { embeddedTagReader.isUsableArtwork(it) }?.let { artworkByAlbum[key] = it }
        }
        if (artworkByAlbum.isEmpty()) return this
        return map { item ->
            if (item.artworkUri != null) item
            else albumKey(item.album, item.artist)?.let(artworkByAlbum::get)?.let { item.copy(artworkUri = it) } ?: item
        }
    }

    private fun albumKey(album: String, artist: String): Pair<String, String>? {
        val albumName = album.normalizedOrUnknown(UNKNOWN_ALBUM)
        if (albumName == UNKNOWN_ALBUM) return null
        return albumName.lowercase() to artist.normalizedOrUnknown(UNKNOWN_ARTIST).lowercase()
    }

    private fun SongEntity.needsArtworkRepair(): Boolean {
        val uri = artworkUri?.let(Uri::parse) ?: return false
        if (uri.scheme != "file") return false
        val path = uri.path ?: return true
        val file = File(path)
        val isLegacyCachePath = path.replace('\\', '/').contains("/cache/embedded_artwork/")
        return isLegacyCachePath || !file.isFile || file.length() == 0L
    }

    private fun SongEntity.toRawScanItem(artworkUri: String?): RawScanItem = RawScanItem(
        id = id,
        displayName = displayName,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        trackNumber = trackNumber ?: 0,
        year = year ?: 0,
        sourceUri = mediaUri,
        artworkUri = artworkUri,
        dateModifiedSec = dateModifiedSec,
        sizeBytes = sizeBytes,
        trackGainDb = trackGainDb,
        albumGainDb = albumGainDb,
        bitrate = bitrate,
        sampleRate = sampleRate,
        mimeType = mimeType.takeIf { it.isNotEmpty() },
    )

    private companion object {
        fun String?.normalizedOrUnknown(fallback: String): String =
            this?.trim()?.takeIf { it.isNotEmpty() } ?: fallback

        const val MAX_PARALLEL_TAG_READS = 5
        const val STREAM_BIND_CHUNK = 500
        const val UNKNOWN_ARTIST = "Unknown Artist"
        const val UNKNOWN_ALBUM = "Unknown Album"
    }
}

internal data class ScanCoverage(
    val mediaStore: Boolean,
    val folders: Boolean,
    val unreadableFolders: Set<String> = emptySet(),
) {
    fun covers(mediaUri: String): Boolean = when {
        mediaUri.startsWith("content://media/") -> mediaStore
        isPickedFolderFile(mediaUri) -> folders && unreadableFolders.none { mediaUri.startsWith("$it/document/") }
        else -> mediaStore && folders
    }
}

private fun isPickedFolderFile(mediaUri: String): Boolean = mediaUri.startsWith("content://") && "/tree/" in mediaUri
