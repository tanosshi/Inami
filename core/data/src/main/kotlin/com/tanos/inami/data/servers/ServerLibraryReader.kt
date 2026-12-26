package com.tanos.inami.data.servers

import com.tanos.inami.common.LibraryStreams
import com.tanos.inami.common.MusicServerUris
import com.tanos.inami.data.MusicServerRepository
import com.tanos.inami.data.ServerLibraryRepository
import com.tanos.inami.data.TaildriveException
import com.tanos.inami.data.TaildriveFailure
import com.tanos.inami.data.TaildriveRepository
import com.tanos.inami.data.TaildriveUris
import com.tanos.inami.data.scan.EmbeddedTagReader
import com.tanos.inami.data.scan.RawScanItem
import com.tanos.inami.database.SongEntity
import com.tanos.inami.model.ServerAlbumOrder
import com.tanos.inami.model.ServerSong
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.TaildriveFile
import com.tanos.inami.model.TaildrivePath
import com.tanos.inami.model.songLabel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Lists everything a source holds as library rows, a part at a time. */
internal class ServerLibraryReader @Inject constructor(
    private val servers: MusicServerRepository,
    private val taildrive: TaildriveRepository,
    private val tags: EmbeddedTagReader,
) {
    interface Sink {
        /** The source's rows from last time by their address. */
        val known: Map<String, SongEntity>

        suspend fun add(items: List<RawScanItem>)

        /** [total] is 0 while it isn't known. */
        fun progress(checked: Int, total: Int)

        /** Everything below [address] couldn't be read this time, so nothing is known about it. */
        fun skipped(address: String)
    }

    suspend fun read(sourceId: String, sink: Sink) =
        if (sourceId == ServerLibraryRepository.TAILDRIVE) readTaildrive(sink) else readServer(sourceId, sink)

    private suspend fun readServer(serverId: String, sink: Sink) {
        var offset: Int? = 0
        var checked = 0
        while (offset != null) {
            val page = servers.songs(serverId, offset)
            if (page.items.isEmpty() && checked == 0) return readAlbums(serverId, sink)
            checked += page.items.size
            sink.progress(checked, 0)
            sink.add(page.items.map(ServerSong::toLibraryItem))
            offset = page.nextOffset
        }
    }

    /** Servers without the OpenSubsonic rules don't list songs; their albums do. */
    private suspend fun readAlbums(serverId: String, sink: Sink) {
        val albums = buildList {
            var offset: Int? = 0
            while (offset != null) {
                val page = servers.albums(serverId, ServerAlbumOrder.NAME, offset)
                addAll(page.items)
                offset = page.nextOffset
            }
        }
        var checked = 0
        for (part in albums.chunked(REQUESTS)) {
            val songs = coroutineScope { part.map { async { servers.albumSongs(serverId, it.id) } }.awaitAll() }.flatten()
            checked += part.size
            sink.progress(checked, albums.size)
            sink.add(songs.map(ServerSong::toLibraryItem))
        }
    }

    private suspend fun readTaildrive(sink: Sink) {
        val files = listFiles(taildrive.observeSettings().first().startFolder ?: TaildrivePath.ROOT, sink)
        val readers = Semaphore(TAG_READERS)
        var checked = 0
        for (part in files.chunked(TAG_BATCH)) {
            val items = coroutineScope {
                part.map { found -> async { sink.known.unchanged(found.file) ?: readers.withPermit { withTags(found) } } }.awaitAll()
            }
            checked += part.size
            sink.progress(checked, files.size)
            sink.add(items)
        }
    }

    private class Found(val file: TaildriveFile, val cover: String?)

    private suspend fun listFiles(root: TaildrivePath, sink: Sink): List<Found> {
        val found = ArrayList<Found>()
        var level = listOf(root)
        while (level.isNotEmpty() && level.first().depth <= MAX_DEPTH) {
            val below = ArrayList<TaildrivePath>()
            for (part in level.chunked(REQUESTS)) {
                currentCoroutineContext().ensureActive()
                val listings = coroutineScope { part.map { async { listOrSkip(it, isRoot = it == root, sink) } }.awaitAll() }
                listings.filterNotNull().forEach { listing ->
                    listing.songs.mapTo(found) { Found(it, listing.artworkUrl) }
                    listing.folders.mapTo(below) { it.path }
                }
                sink.progress(found.size, 0)
            }
            level = below
        }
        return found
    }

    /** One device that is switched off must not keep the others' music out. */
    private suspend fun listOrSkip(path: TaildrivePath, isRoot: Boolean, sink: Sink) = try {
        taildrive.list(path)
    } catch (error: TaildriveException) {
        val reachable = error.failure != TaildriveFailure.UNREACHABLE && error.failure != TaildriveFailure.OFFLINE_MODE
        if (isRoot || !reachable) throw error
        sink.skipped(TaildriveUris.urlOf(path, folder = true))
        null
    }

    private fun Map<String, SongEntity>.unchanged(file: TaildriveFile): RawScanItem? {
        val row = this[TaildriveUris.urlOf(file.path)] ?: return null
        val same = row.durationMs > 0 && row.sizeBytes == file.sizeBytes && row.dateModifiedSec == file.modifiedSec
        return if (!same) null else RawScanItem(
            id = row.id,
            displayName = row.displayName,
            title = row.title,
            artist = row.artist,
            album = row.album,
            durationMs = row.durationMs,
            trackNumber = row.trackNumber ?: 0,
            discNumber = row.discNumber,
            year = row.year ?: 0,
            sourceUri = row.mediaUri,
            artworkUri = row.artworkUri,
            dateModifiedSec = row.dateModifiedSec,
            sizeBytes = row.sizeBytes,
            bitrate = row.bitrate,
            sampleRate = row.sampleRate,
            mimeType = row.mimeType.ifEmpty { null },
        )
    }

    /** Taildrive only knows files. Their tags are read over the network; the path's names fill in what has none. */
    private suspend fun withTags(found: Found): RawScanItem {
        val url = TaildriveUris.urlOf(found.file.path)
        val label = found.file.path.songLabel()
        val item = RawScanItem(
            id = LibraryStreams.ownIdOf(url),
            displayName = found.file.path.name,
            title = label.title,
            artist = label.artist.ifBlank { EmbeddedTagReader.UNKNOWN_ARTIST },
            album = label.album.ifBlank { EmbeddedTagReader.UNKNOWN_ALBUM },
            durationMs = 0L,
            trackNumber = 0,
            year = 0,
            sourceUri = url,
            artworkUri = found.cover,
            dateModifiedSec = found.file.modifiedSec,
            sizeBytes = found.file.sizeBytes,
            mimeType = found.file.mimeType,
        )
        return runInterruptible {
            val tagged = tags.enrich(item)
            if (tagged.durationMs > 0L || !OggLength.isOgg(item.displayName)) return@runInterruptible tagged
            val durationMs = OggLength.read(url, item.sizeBytes)
            val bitrate = if (durationMs > 0L) (item.sizeBytes * 8_000 / durationMs).toInt() else null
            tagged.copy(durationMs = durationMs, bitrate = tagged.bitrate ?: bitrate)
        }.copy(sourceUri = LibraryStreams.uriOf(StreamSource.SERVER, url))
    }

    private val TaildriveFile.modifiedSec: Long get() = (modifiedAtMillis ?: 0L) / 1_000

    internal companion object {
        private const val REQUESTS = 4
        private const val TAG_READERS = 4
        private const val TAG_BATCH = 40
        private const val MAX_DEPTH = 16

        /** Where the addresses of a source's songs start. */
        fun addressesOf(sourceId: String): String =
            if (sourceId == ServerLibraryRepository.TAILDRIVE) TaildriveUris.urlOf(TaildrivePath.ROOT) else MusicServerUris.song(sourceId, "")
    }
}

internal fun ServerSong.toLibraryItem(): RawScanItem = RawScanItem(
    id = LibraryStreams.ownIdOf(uri),
    displayName = title,
    title = title,
    artist = artist,
    album = album.ifBlank { EmbeddedTagReader.UNKNOWN_ALBUM },
    durationMs = durationMs,
    trackNumber = trackNumber,
    year = year,
    sourceUri = LibraryStreams.uriOf(StreamSource.SERVER, uri),
    artworkUri = coverUri,
    dateModifiedSec = 0L,
    sizeBytes = sizeBytes,
    discNumber = discNumber.takeIf { it > 0 },
    genre = genre,
    bitrate = bitrate,
    sampleRate = sampleRate,
    mimeType = mimeType,
)
