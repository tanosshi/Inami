package com.tanos.inami.data.internal

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.system.Os
import android.util.Log
import android.webkit.MimeTypeMap
import com.tanos.inami.data.AtomicFiles
import dagger.hilt.android.qualifiers.ApplicationContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.exceptions.CannotReadException
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.images.Artwork
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

internal interface TagWriter {
    fun writeBasicTags(file: File, title: String, artist: String, album: String? = null)

    /**
     * Writes only what differs from the file. [beforeChange] gets what the file holds in the fields that are about
     * to change and isn't called when there is nothing to change.
     */
    fun writeTags(edit: TagEdit, beforeChange: (HeldTags) -> Unit = {}): TagWriteOutcome

    /** Puts [tags] back into the file. */
    fun restoreTags(sourceUri: String, tags: HeldTags): TagWriteOutcome

    /**
     * Finishes files whose writing was cut off because the app was ended. Returns how many can't be reached yet; their
     * finished copies are kept for as long as it takes. Those the user was told about ([stopMentioning]) don't count.
     */
    fun finishInterrupted(): Int

    fun stopMentioning()
}

internal data class TagEdit(
    val sourceUri: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val genre: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val lyrics: String? = null,
    val artworkPath: String? = null,
)

internal enum class TagField(val key: FieldKey) {
    TITLE(FieldKey.TITLE),
    ARTIST(FieldKey.ARTIST),
    ALBUM(FieldKey.ALBUM),
    GENRE(FieldKey.GENRE),
    YEAR(FieldKey.YEAR),
    TRACK(FieldKey.TRACK),
    LYRICS(FieldKey.LYRICS),
}

/** What a file holds. A field with an empty list is empty in the file; a field that isn't listed wasn't looked at. */
internal class HeldTags(val texts: Map<TagField, List<String>>, val covers: List<HeldCover>?)

internal class HeldCover(
    val bytes: ByteArray,
    val mimeType: String,
    val pictureType: Int = FRONT_COVER,
    val description: String = "",
) {
    companion object {
        const val FRONT_COVER = 3
    }
}

internal sealed interface TagWriteOutcome {
    data object Success : TagWriteOutcome
    data class NeedsSafGrant(val hint: String?) : TagWriteOutcome
    data class Failed(val reason: String) : TagWriteOutcome
}

@Singleton
internal class JAudioTaggerTagWriter @Inject constructor(
    @ApplicationContext private val context: Context,
) : TagWriter {
    private val workDirectory by lazy { File(context.noBackupFilesDir, "tag-writes").apply { mkdirs() } }
    private val documentLock = Any()
    private val notes by lazy { context.getSharedPreferences(NOTES, Context.MODE_PRIVATE) }

    override fun writeBasicTags(file: File, title: String, artist: String, album: String?) {
        if (!file.exists()) return
        runCatching {
            val audioFile = AudioFileIO.read(file)
            val tag = audioFile.tagOrCreateAndSetDefault
            if (title.isNotBlank()) tag.setField(FieldKey.TITLE, title)
            if (artist.isNotBlank()) tag.setField(FieldKey.ARTIST, artist)
            album?.takeIf(String::isNotBlank)?.let { tag.setField(FieldKey.ALBUM, it) }
            AudioFileIO.write(audioFile)
        }
    }

    override fun writeTags(edit: TagEdit, beforeChange: (HeldTags) -> Unit): TagWriteOutcome =
        change(edit.sourceUri) { file ->
            val audioFile = AudioFileIO.read(file)
            val tag = audioFile.tagOrCreateAndSetDefault
            val texts = edit.texts().filterNot { (field, value) -> tag.holds(field, value) }
            val cover = edit.artworkPath?.let(::File)?.takeIf(File::isFile)?.let(::readCover)
                ?.takeUnless { new -> tag.artworkList.orEmpty().singleOrNull()?.binaryData.contentEquals(new.bytes) }
            if (texts.isEmpty() && cover == null) return@change false
            beforeChange(
                HeldTags(
                    texts = texts.keys.associateWith(tag::values),
                    covers = if (cover == null) null else tag.artworkList.orEmpty().mapNotNull { it.toHeldCover() },
                ),
            )
            texts.forEach { (field, value) -> tag.setField(field.key, value) }
            if (cover != null) tag.replaceCovers(listOf(cover))
            AudioFileIO.write(audioFile)
            true
        }

    override fun restoreTags(sourceUri: String, tags: HeldTags): TagWriteOutcome = change(sourceUri) { file ->
        val audioFile = AudioFileIO.read(file)
        val tag = audioFile.tagOrCreateAndSetDefault
        tags.texts.forEach { (field, values) ->
            tag.deleteField(field.key)
            values.forEachIndexed { index, value ->
                if (index == 0) tag.setField(field.key, value) else tag.addField(field.key, value)
            }
        }
        tags.covers?.let(tag::replaceCovers)
        AudioFileIO.write(audioFile)
        true
    }

    override fun finishInterrupted(): Int = synchronized(documentLock) {
        val waiting = tickets().filterNot(::finish).mapTo(HashSet()) { it.name }
        // A copy without a ticket never got as far as the song itself.
        val now = System.currentTimeMillis()
        workDirectory.listFiles().orEmpty()
            .filter { !it.name.endsWith(TICKET) && it.name + TICKET !in waiting && it.lastModified() < now - STALE_COPY_MS }
            .forEach(File::delete)
        waiting.count { it !in notes.getStringSet(KEY_MENTIONED, null).orEmpty() }
    }

    override fun stopMentioning() = synchronized(documentLock) {
        notes.edit().putStringSet(KEY_MENTIONED, tickets().mapTo(HashSet()) { it.name }).apply()
    }

    private fun tickets(): List<File> = workDirectory.listFiles().orEmpty().filter { it.name.endsWith(TICKET) }

    /** [edit] returns false when the file already is as it should be. */
    private fun change(sourceUri: String, edit: (File) -> Boolean): TagWriteOutcome {
        val uri = Uri.parse(sourceUri)
        return try {
            when (uri.scheme) {
                ContentResolver.SCHEME_FILE -> changeFile(File(uri.path.orEmpty()), edit)
                ContentResolver.SCHEME_CONTENT -> synchronized(documentLock) { changeDocument(uri, edit) }
                else -> TagWriteOutcome.Failed("This song isn't a file on your phone")
            }
        } catch (_: SecurityException) {
            TagWriteOutcome.NeedsSafGrant(sourceUri)
        } catch (error: Throwable) {
            Log.w(TAG, "Couldn't write tags into a ${uri.scheme} file", error)
            TagWriteOutcome.Failed(error.reason())
        }
    }

    private fun changeFile(file: File, edit: (File) -> Boolean): TagWriteOutcome {
        if (!file.exists()) return TagWriteOutcome.Failed(GONE)
        if (!file.canWrite()) return TagWriteOutcome.NeedsSafGrant(file.parent)
        if (edit(file)) reindexPath(file.absolutePath)
        return TagWriteOutcome.Success
    }

    private fun changeDocument(uri: Uri, edit: (File) -> Boolean): TagWriteOutcome {
        ticketFor(uri)?.let { ticket -> if (!finish(ticket)) return TagWriteOutcome.NeedsSafGrant(uri.toString()) }
        // Asked first, so a song Inami may not change isn't copied for nothing.
        val free = freeBytes(uri)
        val copy = File(workDirectory, "${UUID.randomUUID()}.${extensionOf(uri)}")
        try {
            val sizeBefore = context.contentResolver.openInputStream(uri)?.use { input -> copy.outputStream().use(input::copyTo) }
                ?: return TagWriteOutcome.Failed(GONE)
            if (!edit(copy)) return TagWriteOutcome.Success
            if (free != null && copy.length() - sizeBefore > free - SPARE_BYTES) return TagWriteOutcome.Failed("Your phone is full")
            publish(uri, copy)
            uri.path?.let(::reindexPath)
            return TagWriteOutcome.Success
        } finally {
            if (!ticketOf(copy).exists()) copy.delete()
        }
    }

    /**
     * Replaces the song by [finished]. The ticket stays until every byte is written, so a file that is cut off half
     * way is written again from the finished copy instead of staying broken.
     */
    private fun publish(uri: Uri, finished: File) {
        val ticket = ticketOf(finished)
        AtomicFiles.write(ticket.toPath(), uri.toString().encodeToByteArray())
        val output = try {
            context.contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException()
        } catch (error: Exception) {
            // Nothing was cut off: the song wasn't opened.
            ticket.delete()
            throw error
        }
        output.use { out -> finished.inputStream().use { it.copyTo(out) } }
        ticket.delete()
    }

    /** False when the song can't be written to right now, for example because Android has to be asked again. */
    private fun finish(ticket: File): Boolean {
        val copy = File(ticket.path.removeSuffix(TICKET))
        try {
            val uri = Uri.parse(ticket.readText())
            if (copy.isFile && !wasReplaced(uri, copy)) {
                val output = context.contentResolver.openOutputStream(uri, "wt") ?: return false
                output.use { out -> copy.inputStream().use { it.copyTo(out) } }
            }
        } catch (error: Exception) {
            Log.w(TAG, "Couldn't finish a song file yet", error)
            return false
        }
        ticket.delete()
        copy.delete()
        return true
    }

    /** Whether a whole other file took the song's place since, which an old copy must not overwrite. */
    private fun wasReplaced(uri: Uri, finished: File): Boolean {
        val held = File(workDirectory, "${UUID.randomUUID()}.${finished.extension}")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()
            input.use { from -> held.outputStream().use(from::copyTo) }
            return !held.isStartOf(finished) && runCatching { AudioFileIO.read(held) }.isSuccess
        } finally {
            held.delete()
        }
    }

    private fun File.isStartOf(whole: File): Boolean {
        if (length() > whole.length()) return false
        inputStream().buffered().use { start ->
            whole.inputStream().buffered().use { all ->
                while (true) {
                    val byte = start.read()
                    if (byte < 0) return true
                    if (byte != all.read()) return false
                }
            }
        }
    }

    private fun ticketOf(copy: File) = File(copy.path + TICKET)

    private fun ticketFor(uri: Uri): File? {
        val target = uri.toString()
        return workDirectory.listFiles { file -> file.name.endsWith(TICKET) }
            ?.firstOrNull { runCatching { it.readText() }.getOrNull() == target }
    }

    /** Throws [SecurityException] when Inami may not change the file; null when the storage doesn't tell. */
    private fun freeBytes(uri: Uri): Long? = try {
        context.contentResolver.openFileDescriptor(uri, "rw")?.use { descriptor: ParcelFileDescriptor ->
            Os.fstatvfs(descriptor.fileDescriptor).let { it.f_bavail * it.f_frsize }.takeIf { it > 0 }
        }
    } catch (error: SecurityException) {
        throw error
    } catch (_: Exception) {
        null
    }

    /** The tag library picks its reader by this, and the URI of a song in the phone's media library holds no name. */
    private fun extensionOf(uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return listOfNotNull(name, uri.lastPathSegment).firstNotNullOfOrNull { it.extension() }
            ?: context.contentResolver.getType(uri)?.let(MimeTypeMap.getSingleton()::getExtensionFromMimeType)
            ?: "mp3"
    }

    private fun String.extension(): String? =
        substringAfterLast('.', "").lowercase().takeIf { it.length in 2..5 && it.all(Char::isLetterOrDigit) }

    private fun TagEdit.texts(): Map<TagField, String> = buildMap {
        fun put(field: TagField, value: String?) {
            if (!value.isNullOrBlank()) this[field] = value
        }
        put(TagField.TITLE, title)
        put(TagField.ARTIST, artist)
        put(TagField.ALBUM, album)
        put(TagField.GENRE, genre)
        put(TagField.YEAR, year?.takeIf { it > 0 }?.toString())
        put(TagField.TRACK, trackNumber?.takeIf { it > 0 }?.toString())
        put(TagField.LYRICS, lyrics)
    }

    private fun Tag.holds(field: TagField, value: String): Boolean {
        val held = values(field)
        return when (field) {
            TagField.GENRE -> held.joinToString(", ") == value
            // A full date says more than the year alone.
            TagField.YEAR -> held.firstOrNull()?.startsWith(value) == true
            else -> held.singleOrNull() == value
        }
    }

    /** Players only show JPEG and PNG covers, while sources also send WebP. */
    private fun readCover(file: File): HeldCover? {
        val bytes = file.readBytes()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val mimeType = bounds.outMimeType ?: return null
        if (mimeType == JPEG || mimeType == "image/png") return HeldCover(bytes, mimeType)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val converted = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, COVER_QUALITY, it) }
        bitmap.recycle()
        return HeldCover(converted.toByteArray(), JPEG)
    }

    private fun reindexPath(path: String) {
        runCatching { MediaScannerConnection.scanFile(context, arrayOf(path), null, null) }
    }

    private fun Throwable.reason(): String = when {
        this is FileNotFoundException -> GONE
        this is CannotReadException && message?.contains("No Reader") == true -> "This type of file can't hold song info"
        else -> "This file couldn't be changed"
    }

    private companion object {
        const val TAG = "TagWriter"
        const val TICKET = ".target"
        const val JPEG = "image/jpeg"
        const val COVER_QUALITY = 92
        const val GONE = "The file isn't there any more"
        const val SPARE_BYTES = 1_000_000L
        const val STALE_COPY_MS = 3_600_000L
        const val NOTES = "tag_writes"
        const val KEY_MENTIONED = "mentioned"
    }
}

private fun Tag.values(field: TagField): List<String> =
    runCatching { getAll(field.key) }.getOrNull().orEmpty().filter(String::isNotBlank)

private fun Tag.replaceCovers(covers: List<HeldCover>) {
    deleteArtworkField()
    covers.forEachIndexed { index, cover -> if (index == 0) setField(cover.toArtwork()) else addField(cover.toArtwork()) }
}

private fun Artwork.toHeldCover(): HeldCover? {
    val bytes = binaryData?.takeIf { it.isNotEmpty() } ?: return null
    return HeldCover(bytes, mimeType.orEmpty(), pictureType, description.orEmpty())
}

private fun HeldCover.toArtwork(): Artwork = CoverArtwork().also {
    it.binaryData = bytes
    it.mimeType = mimeType
    it.pictureType = pictureType
    it.description = description
}

/** The library's own artwork class needs desktop image classes, and its Android one decodes the whole picture. */
private class CoverArtwork : AndroidArtwork() {
    override fun setImageFromData(): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(binaryData, 0, binaryData.size, bounds)
        width = bounds.outWidth.coerceAtLeast(0)
        height = bounds.outHeight.coerceAtLeast(0)
        return true
    }
}
