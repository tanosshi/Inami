package com.tanos.inami.data

import com.tanos.inami.database.AlbumDao
import com.tanos.inami.database.ArtistDao
import com.tanos.inami.database.GenreDao
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.MetadataCacheEntity
import com.tanos.inami.database.SongDao
import com.tanos.inami.database.SongEntity
import com.tanos.inami.platform.FilePicker
import com.tanos.inami.platform.LibraryScanEvent
import com.tanos.inami.platform.LibraryScanner
import com.tanos.inami.platform.PathRef
import com.tanos.inami.platform.PlatformPaths
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.prefs.Preferences
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey

class DesktopLibraryScanner : LibraryScanner {
    override fun scan(roots: Set<PathRef>): Flow<LibraryScanEvent> = flow {
        emit(LibraryScanEvent.Started(roots.size))
        var discovered = 0
        roots.forEach { root ->
            val path = Path.of(root.value)
            try {
                Files.walk(path).use { files ->
                    val iterator = files.iterator()
                    while (iterator.hasNext()) {
                        val candidate = iterator.next()
                        if (Files.isRegularFile(candidate) && candidate.extension.lowercase() in AUDIO_EXTENSIONS) {
                            discovered += 1
                            emit(LibraryScanEvent.FileDiscovered(PathRef(candidate.toAbsolutePath().normalize().toString())))
                        }
                    }
                }
            } catch (error: Exception) {
                emit(LibraryScanEvent.Failed(root, error.message ?: "Folder could not be scanned"))
            }
        }
        emit(LibraryScanEvent.Completed(discovered))
    }.flowOn(Dispatchers.IO)

    private companion object {
        val AUDIO_EXTENSIONS = setOf("mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "wma", "aiff", "ape")
    }
}

class DesktopLibraryManager(
    private val scanner: LibraryScanner,
    private val filePicker: FilePicker,
    private val paths: PlatformPaths,
    private val preferences: Preferences,
    private val songDao: SongDao,
    private val artistDao: ArtistDao,
    private val albumDao: AlbumDao,
    private val genreDao: GenreDao,
    private val metadataCacheDao: MetadataCacheDao,
) : LibraryManager {
    private val scanMutex = Mutex()
    private val roots = MutableStateFlow(loadRoots())
    private val mutableState = MutableStateFlow(LibraryManagementState(roots = roots.value))
    override val state = mutableState

    override suspend fun chooseAndAddRoot(): Boolean {
        val selected = filePicker.pickDirectory(roots.value.firstOrNull()) ?: return false
        val normalized = PathRef(Path.of(selected.value).toAbsolutePath().normalize().toString())
        if (!Files.isDirectory(Path.of(normalized.value))) return false
        roots.value = (roots.value + normalized).distinctBy { it.value.lowercase() }.sortedBy { it.value.lowercase() }
        persistRoots()
        mutableState.value = mutableState.value.copy(roots = roots.value, message = null)
        return true
    }

    override suspend fun removeRoot(root: PathRef) {
        roots.value = roots.value.filterNot { it.value.equals(root.value, ignoreCase = true) }
        persistRoots()
        mutableState.value = mutableState.value.copy(roots = roots.value, message = null)
    }

    override suspend fun scan() = scanMutex.withLock {
        withContext(Dispatchers.IO) {
            val activeRoots = roots.value
            if (activeRoots.isEmpty()) {
                removeMissing(emptySet())
                mutableState.value = LibraryManagementState(
                    roots = emptyList(),
                    phase = LibraryScanPhase.COMPLETE,
                    message = "Add a music folder to build your library.",
                )
                return@withContext
            }

            val discovered = mutableListOf<PathRef>()
            val failedRootPrefixes = mutableSetOf<String>()
            var scanWarning: String? = null
            mutableState.value = LibraryManagementState(activeRoots, LibraryScanPhase.SCANNING)
            scanner.scan(activeRoots.toSet()).collect { event ->
                when (event) {
                    is LibraryScanEvent.FileDiscovered -> {
                        discovered += event.path
                        mutableState.value = mutableState.value.copy(discoveredFileCount = discovered.size)
                    }
                    is LibraryScanEvent.Failed -> {
                        scanWarning = event.message
                        event.path?.let { failedPath ->
                            failedRootPrefixes += Path.of(failedPath.value).toAbsolutePath().normalize().toUri().toString()
                        }
                    }
                    else -> Unit
                }
            }

            var indexed = 0
            discovered.forEach { path ->
                runCatching { index(path) }
                    .onSuccess { indexed += 1 }
                    .onFailure { scanWarning = "${Path.of(path.value).fileName}: ${it.message ?: "metadata read failed"}" }
                mutableState.value = mutableState.value.copy(indexedFileCount = indexed)
            }
            removeMissing(
                discoveredUris = discovered.mapTo(HashSet()) { Path.of(it.value).toUri().toString() },
                ignoredPrefixes = failedRootPrefixes,
            )
            mutableState.value = LibraryManagementState(
                roots = activeRoots,
                phase = if (scanWarning == null) LibraryScanPhase.COMPLETE else LibraryScanPhase.ERROR,
                discoveredFileCount = discovered.size,
                indexedFileCount = indexed,
                message = scanWarning,
            )
        }
    }

    private suspend fun index(pathRef: PathRef) {
        val path = Path.of(pathRef.value)
        val uri = path.toUri().toString()
        val previous = songDao.getByUri(uri)
        val metadata = readMetadata(path, previous)
        val artistId = artistDao.getOrCreate(metadata.artist)
        val albumId = albumDao.getOrCreate(metadata.album, artistId, metadata.year, metadata.artworkUri)
        val songId = songDao.upsertReturningId(metadata.toEntity(previous, artistId, albumId))
        if (metadata.genres.isNotEmpty()) genreDao.tagAll(songId, metadata.genres)
        metadata.lyrics?.let { lyrics ->
            val previousCache = metadataCacheDao.get(songId)
            metadataCacheDao.upsert(
                previousCache?.copy(lyrics = lyrics, lyricsOrigin = "LOCAL_FILE")
                    ?: MetadataCacheEntity(songId = songId, lyrics = lyrics, lyricsOrigin = "LOCAL_FILE"),
            )
        }
    }

    private suspend fun removeMissing(discoveredUris: Set<String>, ignoredPrefixes: Set<String> = emptySet()) {
        val missing = songDao.getAllActive()
            .filter {
                it.mediaUri.startsWith("file:") &&
                    it.mediaUri !in discoveredUris &&
                    ignoredPrefixes.none(it.mediaUri::startsWith)
            }
            .map(SongEntity::id)
        if (missing.isNotEmpty()) songDao.softDelete(missing)
    }

    private fun readMetadata(path: Path, previous: SongEntity?): DesktopTrackMetadata {
        val fileName = path.fileName.toString()
        val fallbackTitle = path.nameWithoutExtension
        val attributes = Files.readAttributes(path, BasicFileAttributes::class.java)
        val tagged = runCatching { AudioFileIO.read(path.toFile()) }.getOrNull()
        val tag = tagged?.tag
        val header = tagged?.audioHeader
        val rawTitle = tag.field(FieldKey.TITLE) ?: fallbackTitle.substringAfter(" - ", fallbackTitle)
        val rawArtist = tag.field(FieldKey.ARTIST) ?: tag.field(FieldKey.ALBUM_ARTIST)
            ?: fallbackTitle.substringBefore(" - ", "Unknown Artist")
        val artworkUri = tag?.firstArtwork?.binaryData?.takeIf(ByteArray::isNotEmpty)?.let { bytes ->
            cacheArtwork(bytes, tag.firstArtwork.mimeType)
        } ?: previous?.artworkUri
        return DesktopTrackMetadata(
            displayName = fileName,
            title = rawTitle.normalized("Unknown title"),
            artist = rawArtist.normalized("Unknown Artist"),
            album = tag.field(FieldKey.ALBUM).normalized("Unknown Album"),
            durationMs = header?.trackLength?.toLong()?.times(1_000L) ?: previous?.durationMs ?: 0L,
            trackNumber = tag.field(FieldKey.TRACK)?.substringBefore('/')?.toIntOrNull(),
            discNumber = tag.field(FieldKey.DISC_NO)?.substringBefore('/')?.toIntOrNull(),
            year = tag.field(FieldKey.YEAR)?.take(4)?.toIntOrNull(),
            genres = tag.field(FieldKey.GENRE)?.split('/', ';', ',')?.map(String::trim)?.filter(String::isNotEmpty).orEmpty(),
            lyrics = tag.field(FieldKey.LYRICS) ?: sidecarLyrics(path),
            artworkUri = artworkUri,
            mimeType = Files.probeContentType(path) ?: mimeType(path.extension),
            sizeBytes = attributes.size(),
            dateAddedSec = previous?.dateAddedSec?.takeIf { it > 0 } ?: Clock.System.now().epochSeconds,
            dateModifiedSec = attributes.lastModifiedTime().toMillis() / 1_000L,
            bitrate = header?.bitRateAsNumber?.toInt()?.takeIf { it > 0 }?.times(1_000),
            sampleRate = header?.sampleRateAsNumber?.takeIf { it > 0 },
            mediaUri = path.toUri().toString(),
        )
    }

    private fun cacheArtwork(bytes: ByteArray, mimeType: String?): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val extension = if (mimeType.equals("image/png", true)) "png" else "jpg"
        val target = Path.of(paths.artworkCacheDirectory.value).resolve("$hash.$extension")
        if (!Files.exists(target)) Files.write(target, bytes)
        return target.toUri().toString()
    }

    private fun sidecarLyrics(path: Path): String? {
        val sidecar = path.resolveSibling("${path.nameWithoutExtension}.lrc")
        return runCatching { Files.readString(sidecar).trim().takeIf(String::isNotEmpty) }.getOrNull()
    }

    private fun loadRoots(): List<PathRef> {
        val stored = preferences.get(ROOTS_KEY, "").lineSequence().filter(String::isNotBlank).map(::PathRef).toList()
        if (stored.isNotEmpty()) return stored
        val music = Path.of(System.getProperty("user.home"), "Music")
        return if (Files.isDirectory(music)) listOf(PathRef(music.toString())) else emptyList()
    }

    private fun persistRoots() {
        preferences.put(ROOTS_KEY, roots.value.joinToString("\n", transform = PathRef::value))
        preferences.flush()
    }

    private companion object {
        const val ROOTS_KEY = "libraryRoots"
    }
}

private data class DesktopTrackMetadata(
    val displayName: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val trackNumber: Int?,
    val discNumber: Int?,
    val year: Int?,
    val genres: List<String>,
    val lyrics: String?,
    val artworkUri: String?,
    val mimeType: String,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val bitrate: Int?,
    val sampleRate: Int?,
    val mediaUri: String,
) {
    fun toEntity(previous: SongEntity?, artistId: Long, albumId: Long) = SongEntity(
        id = previous?.id ?: 0,
        mediaUri = mediaUri,
        displayName = displayName,
        title = title,
        artist = artist,
        album = album,
        artistId = artistId,
        albumId = albumId,
        trackNumber = trackNumber,
        discNumber = discNumber,
        durationMs = durationMs,
        year = year,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        dateAddedSec = dateAddedSec,
        dateModifiedSec = dateModifiedSec,
        sampleRate = sampleRate,
        bitrate = bitrate,
        artworkUri = artworkUri,
        isDeleted = false,
        dateDeletedSec = null,
        isUnavailable = false,
        duplicateOfId = null,
    )
}

private fun org.jaudiotagger.tag.Tag?.field(key: FieldKey): String? =
    this?.let { tag -> runCatching { tag.getFirst(key) }.getOrNull()?.trim()?.takeIf(String::isNotEmpty) }

private fun String?.normalized(fallback: String): String = this?.trim()?.takeIf(String::isNotEmpty) ?: fallback

private fun mimeType(extension: String): String = when (extension.lowercase()) {
    "mp3" -> "audio/mpeg"
    "flac" -> "audio/flac"
    "m4a", "aac" -> "audio/mp4"
    "ogg", "opus" -> "audio/ogg"
    "wav" -> "audio/wav"
    "wma" -> "audio/x-ms-wma"
    else -> "audio/*"
}
