package com.tanos.inami.data

import android.content.Context
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.internal.HeldCover
import com.tanos.inami.data.internal.HeldTags
import com.tanos.inami.data.internal.TagField
import com.tanos.inami.data.internal.TagWriteOutcome
import com.tanos.inami.data.internal.TagWriter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** What one file held before Inami wrote into it, only for the fields it wrote. */
@Serializable
internal data class OldSongTags(
    val sourceUri: String,
    val title: String,
    val texts: Map<TagField, List<String>> = emptyMap(),
    val covers: List<OldCover>? = null,
)

/** [file] is named after its content, so the songs of an album share one copy. */
@Serializable
internal data class OldCover(val file: String, val mimeType: String, val pictureType: Int, val description: String)

/** A full copy of every file would need as much room as the music itself, so only the tags are kept. */
@Singleton
class OldFileInfoRepository @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val tagWriter: TagWriter,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val directory by lazy { File(context.noBackupFilesDir, DIRECTORY) }
    private val coverDirectory by lazy { File(directory, "covers") }
    private val mutableSummary = MutableStateFlow(OldFileInfo())
    private val json = Json { ignoreUnknownKeys = true }

    val summary: StateFlow<OldFileInfo> = mutableSummary.asStateFlow()

    suspend fun refresh() = withContext(ioDispatcher) {
        val records = records()
        val covers = coverDirectory.listFiles().orEmpty()
        mutableSummary.value = OldFileInfo(records.size, records.sumOf(File::length) + covers.sumOf(File::length))
    }

    suspend fun keys(): List<String> = withContext(ioDispatcher) { records().map(File::nameWithoutExtension).sorted() }

    internal suspend fun find(key: String): OldSongTags? = withContext(ioDispatcher) { read(File(directory, key + RECORD)) }

    suspend fun putBack(key: String): TagWriteResult = withContext(ioDispatcher) {
        val record = File(directory, key + RECORD)
        val old = read(record) ?: return@withContext TagWriteResult.Failed("The old info of this song is gone")
        val covers = old.covers?.mapNotNull { cover ->
            File(coverDirectory, cover.file).takeIf(File::isFile)
                ?.let { HeldCover(it.readBytes(), cover.mimeType, cover.pictureType, cover.description) }
        }
        when (val outcome = tagWriter.restoreTags(old.sourceUri, HeldTags(old.texts, covers))) {
            TagWriteOutcome.Success -> {
                record.delete()
                TagWriteResult.Success
            }
            is TagWriteOutcome.NeedsSafGrant -> TagWriteResult.NeedsSafGrant(outcome.hint)
            is TagWriteOutcome.Failed -> TagWriteResult.Failed(outcome.reason)
        }
    }

    suspend fun deleteAll() {
        withContext(ioDispatcher) { directory.deleteRecursively() }
        refresh()
    }

    /** Covers of songs that got their old info back have no other use. */
    suspend fun deleteUnusedCovers() {
        withContext(ioDispatcher) {
            val used = records().flatMapTo(HashSet()) { record -> read(record)?.covers.orEmpty().map(OldCover::file) }
            coverDirectory.listFiles { file -> file.name !in used }?.forEach(File::delete)
        }
        refresh()
    }

    /**
     * Adds what [held] says to what is already known; the first value of a field stays, because that is the one from
     * before Inami. Returns a function that takes this back, for when the file could not be written after all.
     */
    internal fun keep(sourceUri: String, title: String, held: HeldTags): () -> Unit {
        val record = recordOf(sourceUri)
        val before = read(record)
        val covers = before?.covers ?: held.covers?.map(::store)
        write(
            record,
            OldSongTags(sourceUri, before?.title ?: title, held.texts + before?.texts.orEmpty(), covers),
        )
        return { if (before == null) record.delete() else write(record, before) }
    }

    /** What a person typed themselves isn't replaced by the old info. */
    internal fun forget(sourceUri: String, fields: Set<TagField>, cover: Boolean) {
        val record = recordOf(sourceUri)
        val before = read(record) ?: return
        val left = before.copy(texts = before.texts - fields, covers = if (cover) null else before.covers)
        if (left.texts.isEmpty() && left.covers == null) record.delete() else write(record, left)
    }

    private fun records(): List<File> = directory.listFiles { file -> file.name.endsWith(RECORD) }.orEmpty().toList()

    private fun recordOf(sourceUri: String) = File(directory, sha1(sourceUri.encodeToByteArray()) + RECORD)

    private fun read(record: File): OldSongTags? =
        if (record.isFile) runCatching { json.decodeFromString<OldSongTags>(record.readText()) }.getOrNull() else null

    private fun write(record: File, tags: OldSongTags) =
        AtomicFiles.write(record.toPath(), json.encodeToString(tags).encodeToByteArray())

    private fun store(cover: HeldCover): OldCover {
        val name = sha1(cover.bytes)
        val file = File(coverDirectory, name)
        if (!file.isFile) AtomicFiles.write(file.toPath(), cover.bytes)
        return OldCover(name, cover.mimeType, cover.pictureType, cover.description)
    }

    private fun sha1(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        const val DIRECTORY = "old-tags"
        const val RECORD = ".json"
    }
}
