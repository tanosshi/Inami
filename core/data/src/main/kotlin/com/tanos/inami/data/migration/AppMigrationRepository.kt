package com.tanos.inami.data.migration

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.common.InamiResult
import com.tanos.inami.common.LocalBackend
import com.tanos.inami.data.BackupImportSelection
import com.tanos.inami.data.BackupPreview
import com.tanos.inami.data.BackupResult
import com.tanos.inami.data.PlaylistRepository
import com.tanos.inami.data.SyncRepository
import com.tanos.inami.data.equalizer.io.EqualizerImportExportManager
import com.tanos.inami.model.EqualizerImportFidelity
import com.tanos.inami.model.EqualizerImportPreview
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

sealed interface MigrationSource {
    val fileName: String

    data class Playlists(
        override val fileName: String,
        val format: ForeignFormat,
        val playlists: List<ForeignPlaylist>,
    ) : MigrationSource

    data class InamiBackup(
        override val fileName: String,
        val documentUri: String,
        val preview: BackupPreview,
    ) : MigrationSource

    data class EqualizerPresets(
        override val fileName: String,
        val preview: EqualizerImportPreview,
    ) : MigrationSource
}

data class PlaylistMigrationResult(
    val playlists: Int,
    val matched: Int,
    val missing: Int,
    val failed: Int,
)

class MigrationException(message: String) : Exception(message)

/** Brings playlists, Inami backups and equalizer presets over from a file another app exported. */
interface AppMigrationRepository {
    /** Reads and identifies the file; throws [MigrationException] with a readable reason when nothing usable is in it. */
    suspend fun inspect(documentUri: String): MigrationSource

    suspend fun importPlaylists(playlists: List<ForeignPlaylist>, sourceName: String): PlaylistMigrationResult

    suspend fun importBackup(source: MigrationSource.InamiBackup): BackupResult

    suspend fun importEqualizer(source: MigrationSource.EqualizerPresets): List<String>
}

internal class AppMigrationRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    @LocalBackend private val playlistRepository: PlaylistRepository,
    private val syncRepository: SyncRepository,
    private val equalizerImports: EqualizerImportExportManager,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : AppMigrationRepository {

    override suspend fun inspect(documentUri: String): MigrationSource = withContext(ioDispatcher) {
        val uri = Uri.parse(documentUri)
        val fileName = displayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Imported file"
        val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            ?: throw MigrationException("Inami couldn't open this file.")
        val bytes = stream.use { it.readCapped(ForeignPlaylistParser.MAX_FILE_BYTES) }
            ?: throw MigrationException("This file is larger than 64 MB.")
        if (bytes.isEmpty()) throw MigrationException("This file is empty.")

        if (looksLikeInamiBackup(bytes)) {
            val preview = syncRepository.inspectBackup(documentUri)
            if (preview is InamiResult.Success) return@withContext MigrationSource.InamiBackup(fileName, documentUri, preview.data)
        }
        val parsed = ForeignPlaylistParser.parse(fileName, bytes)
        val format = parsed.format
        if (format != null && format != ForeignFormat.TEXT && parsed.playlists.isNotEmpty()) {
            return@withContext MigrationSource.Playlists(fileName, format, parsed.playlists)
        }
        equalizerPreview(fileName, bytes)?.let { return@withContext MigrationSource.EqualizerPresets(fileName, it) }
        if (format != null && parsed.playlists.isNotEmpty()) {
            return@withContext MigrationSource.Playlists(fileName, format, parsed.playlists)
        }
        throw MigrationException("No playlists, Inami backup or equalizer presets were found in this file.")
    }

    override suspend fun importPlaylists(
        playlists: List<ForeignPlaylist>,
        sourceName: String,
    ): PlaylistMigrationResult = withContext(ioDispatcher) {
        var created = 0
        var matched = 0
        var missing = 0
        var failed = 0
        playlists.filter { it.tracks.isNotEmpty() }.forEach { playlist ->
            try {
                val (_, log) = playlistRepository.importPlaylist(playlist.name.take(MAX_NAME_LENGTH), sourceName, playlist.toM3u())
                created++
                matched += log.added.size
                missing += maxOf(log.notFound.size, playlist.tracks.size - log.added.size)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalArgumentException) {
                // Builds without online music skip a playlist none of whose songs are in the library.
                missing += playlist.tracks.size
            } catch (_: Exception) {
                failed++
            }
        }
        PlaylistMigrationResult(created, matched, missing, failed)
    }

    override suspend fun importBackup(source: MigrationSource.InamiBackup): BackupResult {
        val preview = source.preview
        val selection = BackupImportSelection(
            settingsGroups = preview.settingsGroups,
            playlistIndexes = preview.playlists.indices.toSet(),
            smartPlaylistIndexes = preview.smartPlaylists.indices.toSet(),
            includeStats = preview.hasStats,
            metadataFields = preview.metadataFields,
        )
        return when (val result = syncRepository.importBackup(source.documentUri, selection)) {
            is InamiResult.Success -> result.data
            is InamiResult.Error -> throw MigrationException("This backup couldn't be restored.")
            InamiResult.Loading -> throw MigrationException("This backup couldn't be restored.")
        }
    }

    override suspend fun importEqualizer(source: MigrationSource.EqualizerPresets): List<String> =
        withContext(ioDispatcher) { equalizerImports.saveImport(source.preview) }

    private fun equalizerPreview(fileName: String, bytes: ByteArray): EqualizerImportPreview? {
        if (bytes.size > MAX_EQUALIZER_BYTES) return null
        return runCatching { equalizerImports.previewImport(fileName, bytes) }.getOrNull()?.takeIf { preview ->
            preview.presets.isNotEmpty() && preview.fidelity !in unsavableFidelity
        }
    }

    private fun looksLikeInamiBackup(bytes: ByteArray): Boolean {
        val head = decodeText(bytes.copyOf(minOf(bytes.size, BACKUP_SNIFF_BYTES))).trimStart('﻿').trimStart()
        return head.startsWith("{") && "\"exportedAtSec\"" in head
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.takeIf(String::isNotBlank) else null
        }
    }.getOrNull()

    private companion object {
        const val MAX_NAME_LENGTH = 120
        const val MAX_EQUALIZER_BYTES = 4 * 1024 * 1024
        const val BACKUP_SNIFF_BYTES = 4096
        val unsavableFidelity = setOf(EqualizerImportFidelity.DETECT_ONLY, EqualizerImportFidelity.UNSUPPORTED)
    }
}
