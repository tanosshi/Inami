package com.tanos.inami.data

import com.tanos.inami.data.internal.LrcParser
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.feature.shell.settings.LyricsExportUiState
import com.tanos.inami.model.Lyrics
import com.tanos.inami.platform.FilePicker
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DesktopLyricsExportService(
    private val metadataCacheDao: MetadataCacheDao,
    private val filePicker: FilePicker,
) : LyricsExportService {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow<LyricsExportUiState>(LyricsExportUiState.Idle)
    override val state = mutableState.asStateFlow()
    private var job: Job? = null

    override fun exportSyncedLyrics() {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                val destination = filePicker.pickDirectory() ?: return@launch
                val directory = Path.of(destination.value)
                require(Files.isDirectory(directory) && Files.isWritable(directory)) { "The selected folder is not writable." }
                mutableState.value = LyricsExportUiState.Exporting
                val synced = metadataCacheDao.cachedLyricsForExport().filter {
                    LrcParser.parse(it.lyrics, process = false) is Lyrics.Synced
                }
                var exported = 0
                val failures = mutableListOf<String>()
                synced.forEach { row ->
                    try {
                        val base = row.displayName.substringBeforeLast('.').safeFileName().ifBlank { "lyrics-${row.songId}" }
                        val target = uniqueTarget(directory, base)
                        Files.writeString(target, row.lyrics.trim() + "\n")
                        exported++
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        failures += "${row.displayName}: ${error.message ?: "write failed"}"
                    }
                }
                mutableState.value = if (failures.isEmpty()) {
                    LyricsExportUiState.Success("Exported $exported synchronized ${if (exported == 1) "lyric" else "lyrics"}.")
                } else {
                    LyricsExportUiState.Failed("Exported $exported of ${synced.size}. ${failures.size} files failed.")
                }
            } catch (cancelled: CancellationException) {
                mutableState.value = LyricsExportUiState.Failed("Lyrics export cancelled. Existing files were preserved.")
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = LyricsExportUiState.Failed(error.message ?: "Lyrics export failed.")
            } finally {
                job = null
            }
        }
    }

    override fun cancel() {
        job?.cancel()
    }

    override fun close() = scope.cancel()

    private fun uniqueTarget(directory: Path, base: String): Path {
        var target = directory.resolve("$base.lrc")
        var suffix = 2
        while (Files.exists(target)) target = directory.resolve("$base ($suffix).lrc").also { suffix++ }
        return target
    }

    private fun String.safeFileName(): String = replace(Regex("[<>:\"/\\|?*\\p{Cc}]"), "_").trim().trimEnd('.')
}
