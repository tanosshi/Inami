package com.tanos.inami.data.scan

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.tanos.inami.common.LyricsFileMatching
import com.tanos.inami.common.TtmlLyrics
import dagger.hilt.android.qualifiers.ApplicationContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import com.tanos.inami.data.internal.LegacyText

@Singleton
class LocalLyricsReader @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    data class LocalLyrics(val text: String, val origin: Origin) {
        enum class Origin { SIDECAR, EMBEDDED }
    }

    fun read(sourceUri: String?): LocalLyrics? = read(sourceUri, title = null, artist = null, looseMatch = false)

    fun read(sourceUri: String?, title: String?, artist: String?, looseMatch: Boolean): LocalLyrics? =
        readRaw(sourceUri, title, artist, looseMatch)?.let { it.copy(text = it.text.asLyricsText()) }

    private fun readRaw(sourceUri: String?, title: String?, artist: String?, looseMatch: Boolean): LocalLyrics? {
        if (sourceUri.isNullOrBlank()) return null
        val uri = runCatching { Uri.parse(sourceUri) }.getOrNull()
        val sidecar = uri?.let(::readContentSidecar)
        if (!sidecar.isNullOrBlank()) return LocalLyrics(sidecar, LocalLyrics.Origin.SIDECAR)
        val file = runCatching { resolveFile(sourceUri) }.getOrNull()
        file?.let(::readSidecar)?.let { return LocalLyrics(it, LocalLyrics.Origin.SIDECAR) }
        if (looseMatch && !title.isNullOrBlank()) {
            readLooseSidecar(uri, file, title, artist)?.let { return LocalLyrics(it, LocalLyrics.Origin.SIDECAR) }
        }
        return file?.let(::readEmbedded)?.let { LocalLyrics(it, LocalLyrics.Origin.EMBEDDED) }
    }

    private fun readLooseSidecar(uri: Uri?, file: File?, title: String, artist: String?): String? {
        val folder = when {
            file != null -> fileFolder(file)
            uri != null && uri.scheme == "content" -> documentFolder(uri) ?: mediaStoreFolder(uri)
            else -> null
        } ?: return null
        val match = LyricsFileMatching.bestMatch(folder.files.keys.toList(), title, artist, folder.audioName)
            ?: return null
        return folder.files[match]?.let(::readText)?.takeIf { it.isNotBlank() }
    }

    private fun fileFolder(file: File): LyricFolder? = runCatching {
        val parent = file.parentFile ?: return@runCatching null
        val files = cachedListing("file:${parent.absolutePath}:${parent.lastModified()}") {
            parent.listFiles { candidate -> candidate.isFile && candidate.extension.lowercase() in SIDECAR_EXTENSIONS }
                .orEmpty()
                .associate { it.name to Uri.fromFile(it) }
        }
        LyricFolder(file.name, files)
    }.getOrNull()

    private fun documentFolder(uri: Uri): LyricFolder? = runCatching {
        if (!DocumentsContract.isDocumentUri(context, uri)) return@runCatching null
        val documentId = DocumentsContract.getDocumentId(uri)
        val separator = documentId.lastIndexOf('/')
        if (separator < 0) return@runCatching null
        val parentId = documentId.substring(0, separator)
        val files = cachedListing("document:${uri.authority}:$parentId") {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, parentId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            )
            context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
                buildMap {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(1) ?: continue
                        if (name.substringAfterLast('.', "").lowercase() !in SIDECAR_EXTENSIONS) continue
                        put(name, DocumentsContract.buildDocumentUriUsingTree(uri, cursor.getString(0)))
                    }
                }
            }.orEmpty()
        }
        LyricFolder(documentId.substring(separator + 1), files)
    }.getOrNull()

    private fun mediaStoreFolder(uri: Uri): LyricFolder? = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || uri.authority != MediaStore.AUTHORITY) {
            return@runCatching null
        }
        val projection = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.VOLUME_NAME,
        )
        val (audioName, relativePath, volume) = context.contentResolver.query(uri, projection, null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2))
            } ?: return@runCatching null
        if (relativePath == null || volume == null) return@runCatching null
        val collection = MediaStore.Files.getContentUri(volume)
        val files = cachedListing("media:$volume:$relativePath") {
            val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND (" +
                SIDECAR_EXTENSIONS.joinToString(" OR ") { "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?" } + ")"
            val args = arrayOf(relativePath) + SIDECAR_EXTENSIONS.map { "%.$it" }
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                selection,
                args,
                null,
            )?.use { cursor ->
                buildMap {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(1) ?: continue
                        put(name, android.content.ContentUris.withAppendedId(collection, cursor.getLong(0)))
                    }
                }
            }.orEmpty()
        }
        LyricFolder(audioName, files)
    }.getOrNull()

    private fun cachedListing(key: String, load: () -> Map<String, Uri>): Map<String, Uri> {
        val now = SystemClock.elapsedRealtime()
        synchronized(listings) {
            listings[key]?.takeIf { now - it.listedAtMs < LISTING_TTL_MS }?.let { return it.files }
        }
        val files = load()
        synchronized(listings) { listings[key] = CachedListing(files, now) }
        return files
    }

    private val listings = object : LinkedHashMap<String, CachedListing>(MAX_CACHED_LISTINGS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedListing>?): Boolean =
            size > MAX_CACHED_LISTINGS
    }

    private class CachedListing(val files: Map<String, Uri>, val listedAtMs: Long)

    private class LyricFolder(val audioName: String?, val files: Map<String, Uri>)

    private fun readContentSidecar(uri: Uri): String? {
        if (uri.scheme != "content") return null
        return readDocumentSidecar(uri) ?: readMediaStoreSidecar(uri)
    }

    private fun readDocumentSidecar(uri: Uri): String? = runCatching {
        if (!DocumentsContract.isDocumentUri(context, uri)) return@runCatching null
        val documentId = DocumentsContract.getDocumentId(uri)
        val separator = documentId.lastIndexOf('/')
        if (separator < 0) return@runCatching null
        val parentId = documentId.substring(0, separator)
        val audioName = documentId.substring(separator + 1)
        val baseName = File(audioName).nameWithoutExtension
        for (extension in SIDECAR_EXTENSIONS) {
            val sibling = DocumentsContract.buildDocumentUriUsingTree(
                uri,
                "$parentId/$baseName.$extension",
            )
            readText(sibling)?.takeIf { it.isNotBlank() }?.let { return@runCatching it }
        }
        null
    }.getOrNull()

    private fun readMediaStoreSidecar(uri: Uri): String? = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || uri.authority != MediaStore.AUTHORITY) {
            return@runCatching null
        }
        val projection = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.VOLUME_NAME,
        )
        val details = context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            Triple(
                cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)),
                cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)),
                cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME)),
            )
        } ?: return@runCatching null
        val baseName = File(details.first).nameWithoutExtension
        val files = MediaStore.Files.getContentUri(details.third)
        for (extension in SIDECAR_EXTENSIONS) {
            val candidateName = "$baseName.$extension"
            val candidate = context.contentResolver.query(
                files,
                arrayOf(MediaStore.Files.FileColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(details.second, candidateName),
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) null
                else android.content.ContentUris.withAppendedId(files, cursor.getLong(0))
            }
            candidate?.let(::readText)?.takeIf { it.isNotBlank() }?.let { return@runCatching it }
        }
        null
    }.getOrNull()

    private fun readText(uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { LegacyText.decode(it.readBytes()) }
    }.getOrNull()

    private fun readSidecar(file: File): String? = runCatching {
        val base = file.nameWithoutExtension
        val parent = file.parentFile ?: return@runCatching null
        for (ext in SIDECAR_EXTENSIONS) {
            val candidate = File(parent, "$base.$ext")
            if (candidate.exists() && candidate.canRead()) {
                val text = LegacyText.decode(candidate.readBytes())
                if (text.isNotBlank()) return@runCatching text
            }
        }
        null
    }.getOrNull()

    private fun readEmbedded(file: File): String? = runCatching {
        if (!file.exists() || !file.canRead()) return@runCatching null
        val tag = AudioFileIO.read(file).tag ?: return@runCatching null
        val lyrics = runCatching { tag.getFirst(FieldKey.LYRICS) }.getOrNull()?.trim()
        lyrics?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    internal fun resolveFile(sourceUri: String): File? {
        val uri = runCatching { Uri.parse(sourceUri) }.getOrNull() ?: return null
        when (uri.scheme) {
            "file" -> uri.path?.let { return File(it).takeIf(File::exists) }
            "content" -> {
                @Suppress("DEPRECATION")
                val projection = arrayOf(MediaStore.Audio.Media.DATA)
                runCatching {
                    context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            @Suppress("DEPRECATION")
                            val path = cursor.getString(
                                cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA),
                            )
                            if (!path.isNullOrBlank()) return File(path).takeIf(File::exists)
                        }
                    }
                }
            }
            null -> return File(sourceUri).takeIf(File::exists)
        }
        return null
    }

    private companion object {
        val SIDECAR_EXTENSIONS = listOf("ttml", "lrc", "txt")
        val TTML_ROOT = Regex("""<tt[\s>]""", RegexOption.IGNORE_CASE)

        fun String.asLyricsText(): String =
            if (TTML_ROOT.containsMatchIn(this)) TtmlLyrics.toEnhancedLrc(this)?.lyrics?.takeIf(String::isNotBlank) ?: this
            else this
        const val LISTING_TTL_MS = 30_000L
        const val MAX_CACHED_LISTINGS = 16
    }
}
