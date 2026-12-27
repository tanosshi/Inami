package com.tanos.inami.data

import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** A run over many files, kept on disk so it goes on where it was after the app was ended. */
@Serializable
data class FileWriteRun(
    val id: String,
    /** Null puts the old info back. */
    val request: FileWriteRequest? = null,
    val total: Int = 0,
    val applied: Int = 0,
    val failed: Int = 0,
    val problem: String? = null,
    val failedTitles: List<String> = emptyList(),
    /** The last song that is done; the rest follow in order. */
    val last: String? = null,
    /** The song Android was already asked about, so a file that stays closed can't hold up the others. */
    val asked: String? = null,
    val waitingFor: FileWriteAccess? = null,
    val waitingTitle: String = "",
) {
    val restoring: Boolean get() = request == null
    val completed: Int get() = applied + failed
}

@Singleton
class FileWriteRunStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val file by lazy { File(context.noBackupFilesDir, "file-write-run.json") }
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(): FileWriteRun? = withContext(ioDispatcher) {
        if (file.isFile) runCatching { json.decodeFromString<FileWriteRun>(file.readText()) }.getOrNull() else null
    }

    suspend fun save(run: FileWriteRun) = withContext(ioDispatcher) {
        AtomicFiles.write(file.toPath(), json.encodeToString(run).encodeToByteArray())
    }

    suspend fun clear() {
        withContext(ioDispatcher) { file.delete() }
    }
}
