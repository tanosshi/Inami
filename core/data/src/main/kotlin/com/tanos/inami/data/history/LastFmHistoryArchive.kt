package com.tanos.inami.data.history

import com.tanos.inami.database.LastFmHistoryChunkEntity
import com.tanos.inami.database.LastFmHistoryDao
import com.tanos.inami.database.LastFmHistoryStagingEntity
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class LastFmHistoryArchive(
    private val rootDirectory: File,
    private val dao: LastFmHistoryDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maximumStoredBytes: Long = MAXIMUM_STORED_BYTES,
    private val minimumFreeBytes: Long = MINIMUM_FREE_BYTES,
) {
    private val json = Json {
        encodeDefaults = true
        explicitNulls = false
    }

    suspend fun finalizeNextChunk(
        username: String,
        generation: Long,
        chunkIndex: Int,
        allowPartial: Boolean,
        firstCursorEpochSec: Long?,
        lastCursorEpochSec: Long?,
    ): LastFmHistoryChunkEntity? {
        val staged = dao.stagedRecords(username, generation, CHUNK_RECORD_COUNT)
        if (staged.isEmpty() || (!allowPartial && staged.size < CHUNK_RECORD_COUNT)) return null

        val accountHash = accountHash(username)
        val locations = locations(accountHash)
        locations.chunks.mkdirsChecked()
        locations.staging.mkdirsChecked()
        val fileName = chunkFileName(chunkIndex)
        val partialFile = File(locations.staging, "$fileName.partial")
        val finalFile = File(locations.chunks, fileName)
        partialFile.deleteIfPresent()
        ensureDiskSpace(staged.size)

        try {
            write(partialFile, staged)
            val inspection = inspect(partialFile)
            check(inspection.recordCount == staged.size) { "History chunk record count changed while writing" }
            val projectedBytes = archiveBytes() + partialFile.length() + staged.size * STAGING_ESTIMATED_BYTES
            if (projectedBytes > maximumStoredBytes) {
                throw LastFmHistoryStorageException.StorageCapReached(projectedBytes, maximumStoredBytes)
            }
            moveAtomically(partialFile, finalFile)
            val chunk = LastFmHistoryChunkEntity(
                username = username,
                accountHash = accountHash,
                generation = generation,
                chunkIndex = chunkIndex,
                fileName = fileName,
                formatVersion = FORMAT_VERSION,
                recordCount = inspection.recordCount,
                minimumTimestampEpochSec = inspection.minimumTimestampEpochSec,
                maximumTimestampEpochSec = inspection.maximumTimestampEpochSec,
                firstCursorEpochSec = firstCursorEpochSec,
                lastCursorEpochSec = lastCursorEpochSec,
                compressedBytes = finalFile.length(),
                sha256 = sha256(finalFile),
                createdAtEpochMs = clock(),
                aggregateVersion = 0,
                finalized = true,
            )
            dao.publishChunk(chunk, staged.size)
            return chunk
        } catch (error: Throwable) {
            partialFile.deleteIfPresent()
            throw error
        }
    }

    suspend fun recover(username: String): LastFmHistoryRecoveryReport {
        val accountHash = accountHash(username)
        val locations = locations(accountHash)
        locations.chunks.mkdirsChecked()
        locations.staging.mkdirsChecked()
        val import = dao.importFor(username)
        var recovered = 0
        var deletedPartials = 0
        var missingFiles = 0

        locations.staging.listFiles { file -> file.name.endsWith(PARTIAL_SUFFIX) }.orEmpty().forEach { partial ->
            val index = parseChunkIndex(partial.name.removeSuffix(".partial"))
            if (import == null || index == null) {
                partial.deleteIfPresent()
                deletedPartials++
            } else {
                val finalFile = File(locations.chunks, chunkFileName(index))
                val valid = runCatching { inspect(partial).recordCount > 0 }.getOrDefault(false)
                if (valid && !finalFile.exists()) {
                    moveAtomically(partial, finalFile)
                } else {
                    partial.deleteIfPresent()
                    deletedPartials++
                }
            }
        }

        val manifests = dao.chunks(username)
        manifests.forEach { manifest ->
            val file = File(locations.chunks, manifest.fileName)
            if (!file.exists() || runCatching { sha256(file) }.getOrNull() != manifest.sha256) {
                dao.deleteChunk(username, manifest.generation, manifest.chunkIndex)
                missingFiles++
            }
        }

        val currentManifests = dao.chunks(username).associateBy { it.fileName }
        locations.chunks.listFiles { file -> file.name.endsWith(CHUNK_SUFFIX) }.orEmpty().forEach { file ->
            if (file.name !in currentManifests) {
                val index = parseChunkIndex(file.name)
                if (import == null || index == null) {
                    file.deleteIfPresent()
                } else {
                    val inspection = runCatching { inspect(file) }.getOrNull()
                    if (inspection == null || inspection.recordCount == 0) {
                        file.deleteIfPresent()
                    } else {
                        dao.upsertChunk(
                            LastFmHistoryChunkEntity(
                                username = username,
                                accountHash = accountHash,
                                generation = import.generation,
                                chunkIndex = index,
                                fileName = file.name,
                                formatVersion = FORMAT_VERSION,
                                recordCount = inspection.recordCount,
                                minimumTimestampEpochSec = inspection.minimumTimestampEpochSec,
                                maximumTimestampEpochSec = inspection.maximumTimestampEpochSec,
                                firstCursorEpochSec = null,
                                lastCursorEpochSec = null,
                                compressedBytes = file.length(),
                                sha256 = sha256(file),
                                createdAtEpochMs = file.lastModified().takeIf { it > 0 } ?: clock(),
                                aggregateVersion = 0,
                                finalized = true,
                            ),
                        )
                        recovered++
                    }
                }
            }
        }
        return LastFmHistoryRecoveryReport(recovered, deletedPartials, missingFiles)
    }

    fun forEachRecord(
        username: String,
        chunk: LastFmHistoryChunkEntity,
        consume: (CompactLastFmScrobble) -> Unit,
    ) {
        val file = File(locations(accountHash(username)).chunks, chunk.fileName)
        require(file.isFile) { "History chunk is missing" }
        GZIPInputStream(file.inputStream().buffered()).use { gzip ->
            BufferedReader(InputStreamReader(gzip, StandardCharsets.UTF_8)).useLines { lines ->
                lines.filter(String::isNotBlank).forEach { consume(json.decodeFromString(it)) }
            }
        }
    }

    suspend fun eventKeysSince(username: String, minimumTimestampEpochSec: Long): Set<String> {
        val keys = dao.stagedEventKeysSince(username, minimumTimestampEpochSec).toMutableSet()
        dao.chunks(username)
            .filter { it.maximumTimestampEpochSec >= minimumTimestampEpochSec }
            .forEach { chunk ->
                forEachRecord(username, chunk) { record ->
                    if (record.timestampEpochSec >= minimumTimestampEpochSec) keys += record.eventKey
                }
            }
        return keys
    }

    suspend fun verify(username: String): LastFmHistoryVerification {
        val accountHash = accountHash(username)
        val chunks = dao.chunks(username)
        var records = 0L
        val corrupt = mutableListOf<Int>()
        chunks.forEach { chunk ->
            val file = File(locations(accountHash).chunks, chunk.fileName)
            val valid = runCatching {
                val inspection = inspect(file)
                inspection.recordCount == chunk.recordCount &&
                    inspection.minimumTimestampEpochSec == chunk.minimumTimestampEpochSec &&
                    inspection.maximumTimestampEpochSec == chunk.maximumTimestampEpochSec &&
                    sha256(file) == chunk.sha256
            }.getOrDefault(false)
            if (valid) records += chunk.recordCount else corrupt += chunk.chunkIndex
        }
        return LastFmHistoryVerification(
            valid = corrupt.isEmpty(),
            verifiedRecords = records,
            corruptChunkIndices = corrupt,
        )
    }

    suspend fun delete(username: String) {
        val accountDirectory = locations(accountHash(username)).account
        if (accountDirectory.exists() && !accountDirectory.deleteRecursively()) {
            throw LastFmHistoryStorageException.FileFailure("Unable to delete imported Last.fm history")
        }
        dao.deleteAccount(username)
    }

    fun storedBytes(): Long = archiveBytes()

    private fun write(file: File, staged: List<LastFmHistoryStagingEntity>) {
        GZIPOutputStream(file.outputStream().buffered()).bufferedWriter(StandardCharsets.UTF_8).use { writer ->
            staged.forEach { entity ->
                writer.appendLine(json.encodeToString(entity.toCompactRecord()))
            }
        }
    }

    private fun inspect(file: File): ChunkInspection {
        var count = 0
        var minimum = Long.MAX_VALUE
        var maximum = Long.MIN_VALUE
        GZIPInputStream(file.inputStream().buffered()).use { gzip ->
            BufferedReader(InputStreamReader(gzip, StandardCharsets.UTF_8)).useLines { lines ->
                lines.filter(String::isNotBlank).forEach { line ->
                    val record = json.decodeFromString<CompactLastFmScrobble>(line)
                    require(record.version == FORMAT_VERSION) { "Unsupported history chunk format" }
                    require(record.timestampEpochSec > 0) { "Invalid history timestamp" }
                    minimum = minOf(minimum, record.timestampEpochSec)
                    maximum = maxOf(maximum, record.timestampEpochSec)
                    count++
                }
            }
        }
        require(count > 0) { "Empty history chunk" }
        return ChunkInspection(count, minimum, maximum)
    }

    private fun ensureDiskSpace(recordCount: Int) {
        val required = recordCount * UNCOMPRESSED_ESTIMATED_BYTES + minimumFreeBytes
        if (rootDirectory.usableSpace in 1 until required) {
            throw LastFmHistoryStorageException.StorageLow(required, rootDirectory.usableSpace)
        }
    }

    private fun archiveBytes(): Long =
        if (!rootDirectory.exists()) 0L else rootDirectory.walkTopDown().filter(File::isFile).sumOf(File::length)

    private fun locations(accountHash: String): Locations {
        val account = File(rootDirectory, accountHash)
        return Locations(account, File(account, "chunks"), File(account, "staging"))
    }

    private fun File.mkdirsChecked() {
        if (!isDirectory && !mkdirs()) throw LastFmHistoryStorageException.FileFailure("Unable to create history storage")
    }

    private fun File.deleteIfPresent() {
        if (exists() && !delete()) throw LastFmHistoryStorageException.FileFailure("Unable to clear incomplete history data")
    }

    private fun moveAtomically(source: File, destination: File) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    private data class Locations(val account: File, val chunks: File, val staging: File)
    private data class ChunkInspection(
        val recordCount: Int,
        val minimumTimestampEpochSec: Long,
        val maximumTimestampEpochSec: Long,
    )

    companion object {
        const val FORMAT_VERSION = 1
        const val CHUNK_RECORD_COUNT = 10_000
        const val MAXIMUM_STORED_BYTES = 95_000_000L
        const val MINIMUM_FREE_BYTES = 16_000_000L
        private const val UNCOMPRESSED_ESTIMATED_BYTES = 512L
        private const val STAGING_ESTIMATED_BYTES = 256L
        private const val CHUNK_SUFFIX = ".ndjson.gz"
        private const val PARTIAL_SUFFIX = ".partial"

        fun accountHash(username: String): String {
            val normalized = username.trim().lowercase(Locale.ROOT)
            return MessageDigest.getInstance("SHA-256")
                .digest(normalized.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { "%02x".format(Locale.ROOT, it) }
        }

        fun chunkFileName(index: Int): String = "chunk-${index.toString().padStart(6, '0')}$CHUNK_SUFFIX"

        fun parseChunkIndex(fileName: String): Int? =
            fileName.removePrefix("chunk-").removeSuffix(CHUNK_SUFFIX).toIntOrNull()
    }
}

@Serializable
data class CompactLastFmScrobble(
    @SerialName("v") val version: Int,
    @SerialName("ts") val timestampEpochSec: Long,
    @SerialName("e") val eventKey: String,
    @SerialName("t") val title: String,
    @SerialName("ar") val artist: String,
    @SerialName("al") val album: String? = null,
    @SerialName("tm") val trackMbid: String? = null,
    @SerialName("am") val artistMbid: String? = null,
    @SerialName("bm") val albumMbid: String? = null,
    @SerialName("u") val lastFmUrl: String? = null,
    @SerialName("l") val loved: Boolean = false,
)

private fun LastFmHistoryStagingEntity.toCompactRecord() = CompactLastFmScrobble(
    version = LastFmHistoryArchive.FORMAT_VERSION,
    timestampEpochSec = timestampEpochSec,
    eventKey = eventKey,
    title = title,
    artist = artist,
    album = album,
    trackMbid = trackMbid,
    artistMbid = artistMbid,
    albumMbid = albumMbid,
    lastFmUrl = lastFmUrl,
    loved = loved,
)

data class LastFmHistoryRecoveryReport(
    val recoveredChunks: Int,
    val deletedPartialFiles: Int,
    val missingOrCorruptChunks: Int,
)

data class LastFmHistoryVerification(
    val valid: Boolean,
    val verifiedRecords: Long,
    val corruptChunkIndices: List<Int>,
)

sealed class LastFmHistoryStorageException(message: String) : Exception(message) {
    class StorageLow(val requiredBytes: Long, val availableBytes: Long) :
        LastFmHistoryStorageException("Not enough free storage for Last.fm history")

    class StorageCapReached(val projectedBytes: Long, val maximumBytes: Long) :
        LastFmHistoryStorageException("Last.fm history storage safety limit reached")

    class FileFailure(message: String) : LastFmHistoryStorageException(message)
}
