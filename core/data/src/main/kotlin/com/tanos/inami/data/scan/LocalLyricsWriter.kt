package com.tanos.inami.data.scan

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.tanos.inami.common.toUserMessage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

internal sealed interface LyricsWriteOutcome {
    data object Success : LyricsWriteOutcome
    /** Another song has the same file name, and one folder holds only one of them. */
    data class Skipped(val reason: String) : LyricsWriteOutcome
    data class Failed(val reason: String) : LyricsWriteOutcome
}

internal data class LyricsExportFile(
    val fileName: String,
    val lyrics: String,
)

@Singleton
internal class LocalLyricsWriter @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    suspend fun writeAll(
        destinationTreeUri: String,
        files: List<LyricsExportFile>,
    ): List<LyricsWriteOutcome> = coroutineScope {
        if (files.isEmpty()) return@coroutineScope emptyList()
        val uri = runCatching { Uri.parse(destinationTreeUri) }.getOrNull()
            ?: return@coroutineScope files.map { LyricsWriteOutcome.Failed("Invalid export folder") }
        try {
            val folder = DocumentFile.fromTreeUri(context, uri)
                ?: return@coroutineScope files.map { LyricsWriteOutcome.Failed("Export folder is unavailable") }
            if (!folder.isDirectory || !folder.canWrite()) {
                return@coroutineScope files.map { LyricsWriteOutcome.Failed("Export folder is read-only") }
            }
            val existingFiles = folder.listFiles().associateByTo(ConcurrentHashMap()) {
                it.name.orEmpty().lowercase()
            }
            val permits = Semaphore(MAX_PARALLEL_WRITES)
            val claimedNames = ConcurrentHashMap.newKeySet<String>()
            files.map { file ->
                async(Dispatchers.IO) {
                    val outputName = file.fileName.safeFileName().lowercase()
                    if (!claimedNames.add(outputName)) {
                        LyricsWriteOutcome.Skipped("Duplicate source filename: ${file.fileName}")
                    } else {
                        permits.withPermit { writeFile(folder, existingFiles, file) }
                    }
                }
            }.awaitAll()
        } catch (error: SecurityException) {
            files.map { LyricsWriteOutcome.Failed("Access to the export folder was denied") }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            files.map { LyricsWriteOutcome.Failed(error.toUserMessage("Could not write LRC files")) }
        }
    }

    private fun writeFile(
        folder: DocumentFile,
        existingFiles: MutableMap<String, DocumentFile>,
        file: LyricsExportFile,
    ): LyricsWriteOutcome {
        val safeFileName = file.fileName.safeFileName()
        return try {
            val key = safeFileName.lowercase()
            val legacyKey = "$key.txt"
            val existing = existingFiles[key]
            val legacyTxt = existingFiles[legacyKey]
            val renamedLegacy = legacyTxt?.takeIf { it.renameTo(safeFileName) }?.also {
                existingFiles.remove(legacyKey)
                existingFiles[key] = it
            }
            val target = existing ?: renamedLegacy
                ?: folder.createFile(LRC_MIME_TYPE, safeFileName)?.also { existingFiles[key] = it }
                ?: return LyricsWriteOutcome.Failed("Could not create $safeFileName")
            if (writeUri(target.uri, file.lyrics)) LyricsWriteOutcome.Success
            else LyricsWriteOutcome.Failed("Could not write $safeFileName")
        } catch (error: SecurityException) {
            LyricsWriteOutcome.Failed("Access to $safeFileName was denied")
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            LyricsWriteOutcome.Failed(error.toUserMessage("Could not write $safeFileName"))
        }
    }

    private fun String.safeFileName(): String = map { character ->
        if (character in INVALID_FILE_NAME_CHARACTERS || character.code < 32) '_' else character
    }.joinToString("").trim().ifBlank { "lyrics.lrc" }

    private fun writeUri(uri: Uri, lyrics: String): Boolean = runCatching {
        context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { writer ->
            writer.write(lyrics)
            true
        } ?: false
    }.getOrDefault(false)

    private companion object {
        // text/plain makes some document providers append a second `.txt` extension.
        const val LRC_MIME_TYPE = "application/octet-stream"
        const val MAX_PARALLEL_WRITES = 8
        val INVALID_FILE_NAME_CHARACTERS = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')
    }
}
