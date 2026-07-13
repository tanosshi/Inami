package com.tanos.inami.data.internal

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.images.ArtworkFactory
import java.io.File
import javax.inject.Inject

internal interface TagWriter {
    fun writeBasicTags(file: File, title: String, artist: String, album: String? = null)

    fun writeTags(edit: TagEdit): TagWriteOutcome
}

internal data class TagEdit(
    val sourceUri: String,
    val isSafSourced: Boolean,
    val title: String?,
    val artist: String?,
    val album: String?,
    val genre: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val lyrics: String? = null,
    val artworkPath: String? = null,
)

internal sealed interface TagWriteOutcome {
    data object Success : TagWriteOutcome
    data class NeedsSafGrant(val hint: String?) : TagWriteOutcome
    data class Failed(val reason: String) : TagWriteOutcome
}

internal class JAudioTaggerTagWriter @Inject constructor(
    @ApplicationContext private val context: Context,
) : TagWriter {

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

    override fun writeTags(edit: TagEdit): TagWriteOutcome {
        val uri = runCatching { Uri.parse(edit.sourceUri) }.getOrNull()
            ?: return TagWriteOutcome.Failed("Unparseable source uri")
        return when (uri.scheme) {
            "file" -> writeToFile(File(uri.path ?: return TagWriteOutcome.Failed("No file path")), edit)
            "content" -> writeToSaf(uri, edit)
            else -> TagWriteOutcome.Failed("Unsupported uri scheme: ${uri.scheme}")
        }
    }

    private fun writeToFile(file: File, edit: TagEdit): TagWriteOutcome {
        if (!file.exists()) return TagWriteOutcome.Failed("File does not exist")
        if (!file.canWrite()) return TagWriteOutcome.NeedsSafGrant(file.parent)
        return runCatching {
            val audioFile = AudioFileIO.read(file)
            applyFields(audioFile.tagOrCreateAndSetDefault, edit)
            AudioFileIO.write(audioFile)
            reindexPath(file.absolutePath)
            TagWriteOutcome.Success as TagWriteOutcome
        }.getOrElse { TagWriteOutcome.Failed(it.message ?: "Tag write failed") }
    }

    private fun writeToSaf(uri: Uri, edit: TagEdit): TagWriteOutcome {
        val resolver = context.contentResolver
        val ext = edit.sourceUri.substringAfterLast('.', "").substringBefore('?').ifBlank { "mp3" }
        val temp = File.createTempFile("tagedit_", ".$ext", context.cacheDir)
        return try {
            resolver.openInputStream(uri)?.use { input -> temp.outputStream().use { input.copyTo(it) } }
                ?: return TagWriteOutcome.NeedsSafGrant(null)

            val audioFile = AudioFileIO.read(temp)
            applyFields(audioFile.tagOrCreateAndSetDefault, edit)
            AudioFileIO.write(audioFile)

            val wrote = resolver.openOutputStream(uri, "wt")?.use { out ->
                temp.inputStream().use { it.copyTo(out) }; true
            } ?: false
            if (!wrote) return TagWriteOutcome.NeedsSafGrant(null)

            uri.path?.let { reindexPath(it) }
            TagWriteOutcome.Success
        } catch (se: SecurityException) {
            TagWriteOutcome.NeedsSafGrant(uri.toString())
        } catch (t: Throwable) {
            TagWriteOutcome.Failed(t.message ?: "SAF tag write failed")
        } finally {
            runCatching { temp.delete() }
        }
    }

    private fun applyFields(tag: org.jaudiotagger.tag.Tag, edit: TagEdit) {
        edit.title?.takeIf { it.isNotBlank() }?.let { tag.setField(FieldKey.TITLE, it) }
        edit.artist?.takeIf { it.isNotBlank() }?.let { tag.setField(FieldKey.ARTIST, it) }
        edit.album?.takeIf { it.isNotBlank() }?.let { tag.setField(FieldKey.ALBUM, it) }
        edit.genre?.takeIf { it.isNotBlank() }?.let { tag.setField(FieldKey.GENRE, it) }
        edit.year?.takeIf { it > 0 }?.let { tag.setField(FieldKey.YEAR, it.toString()) }
        edit.trackNumber?.takeIf { it > 0 }?.let { tag.setField(FieldKey.TRACK, it.toString()) }
        edit.lyrics?.takeIf { it.isNotBlank() }?.let { tag.setField(FieldKey.LYRICS, it) }
        edit.artworkPath
            ?.let(::File)
            ?.takeIf(File::isFile)
            ?.let { artworkFile ->
                tag.deleteArtworkField()
                tag.setField(ArtworkFactory.createArtworkFromFile(artworkFile))
            }
    }

    private fun reindexPath(path: String) {
        runCatching { MediaScannerConnection.scanFile(context, arrayOf(path), null, null) }
    }
}
