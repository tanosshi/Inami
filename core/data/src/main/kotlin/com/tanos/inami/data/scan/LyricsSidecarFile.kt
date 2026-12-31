package com.tanos.inami.data.scan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import com.tanos.inami.data.FileWriteAccess
import com.tanos.inami.data.LyricsSidecar
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads and writes the `.lrc` file with the same name as a song, in the song's own folder. Android lets an app make
 * such a file only in a folder the person picked, except on old versions.
 */
@Singleton
internal class LyricsSidecarFile @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val songFiles: LocalLyricsReader,
) {
    fun describe(sourceUri: String): LyricsSidecar? = place(sourceUri)?.let { place ->
        LyricsSidecar(
            fileName = place.name,
            folder = place.folderName,
            exists = place.access == null && place.read() != null,
            access = place.access,
        )
    }

    /** The file exactly as it is, so putting it back later doesn't change how it was written. */
    fun read(sourceUri: String): ByteArray? = place(sourceUri)?.read()

    fun write(sourceUri: String, lyrics: String): Boolean = write(sourceUri, lyrics.toByteArray())

    fun write(sourceUri: String, content: ByteArray): Boolean =
        runCatching { place(sourceUri)?.takeIf { it.access == null }?.write(content) == true }.getOrDefault(false)

    fun delete(sourceUri: String): Boolean =
        runCatching { place(sourceUri)?.takeIf { it.access == null }?.delete() == true }.getOrDefault(false)

    private interface Place {
        val name: String
        val folderName: String
        val access: FileWriteAccess?
        fun read(): ByteArray?
        fun write(content: ByteArray): Boolean
        fun delete(): Boolean
    }

    private fun place(sourceUri: String): Place? {
        val uri = runCatching { Uri.parse(sourceUri) }.getOrNull() ?: return null
        documentPlace(uri)?.let { return it }
        val song = runCatching { songFiles.resolveFile(sourceUri) }.getOrNull() ?: return null
        val folder = song.parentFile ?: return null
        val file = File(folder, sidecarName(song.name))
        return when {
            folder.isInami() || isOpenFolder(folder) -> FilePlace(file, access = null)
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> FilePlace(file, FileWriteAccess.PhoneStorage.takeUnless { mayWriteStorage() })
            else -> pickedFolderPlace(file) ?: FilePlace(file, FileWriteAccess.Folder)
        }
    }

    private fun documentPlace(uri: Uri): Place? = runCatching {
        if (!DocumentsContract.isTreeUri(uri) || !DocumentsContract.isDocumentUri(context, uri)) return null
        val songId = DocumentsContract.getDocumentId(uri)
        val separator = songId.lastIndexOf('/')
        if (separator < 0) return null
        val folder = songId.substring(0, separator)
        val tree = DocumentsContract.getTreeDocumentId(uri)
        val writable = context.contentResolver.persistedUriPermissions.any {
            it.isWritePermission && DocumentsContract.isTreeUri(it.uri) && it.uri.authority == uri.authority &&
                DocumentsContract.getTreeDocumentId(it.uri) == tree
        }
        DocumentPlace(uri, folder, sidecarName(songId.substring(separator + 1)), FileWriteAccess.Folder.takeUnless { writable })
    }.getOrNull()

    /** The folder of a song from the phone's media library, reached through a folder the person picked before. */
    private fun pickedFolderPlace(file: File): Place? {
        val folder = file.parentFile?.storageDocumentId() ?: return null
        val picked = context.contentResolver.persistedUriPermissions.firstOrNull {
            it.isWritePermission && it.uri.authority == STORAGE_AUTHORITY && DocumentsContract.isTreeUri(it.uri) &&
                holds(DocumentsContract.getTreeDocumentId(it.uri), folder)
        } ?: return null
        return DocumentPlace(picked.uri, folder, file.name, access = null)
    }

    private fun mayWriteStorage(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun File.isInami(): Boolean =
        listOfNotNull(context.filesDir, context.getExternalFilesDir(null)).any { path == it.path || path.startsWith("${it.path}/") }

    /** Folders where every app may put any kind of file from Android 11 on. */
    private fun isOpenFolder(folder: File): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        listOf(Environment.DIRECTORY_DOWNLOADS, Environment.DIRECTORY_DOCUMENTS).any { name ->
            @Suppress("DEPRECATION")
            val open = Environment.getExternalStoragePublicDirectory(name).path
            folder.path == open || folder.path.startsWith("$open/")
        }

    private class FilePlace(private val file: File, override val access: FileWriteAccess?) : Place {
        override val name: String get() = file.name
        override val folderName: String get() = file.parentFile?.name.orEmpty()
        override fun read(): ByteArray? = runCatching { file.takeIf(File::exists)?.readBytes() }.getOrNull()
        override fun write(content: ByteArray): Boolean {
            val part = File(file.path + ".part")
            return try {
                part.writeBytes(content)
                part.renameTo(file)
            } finally {
                part.delete()
            }
        }
        override fun delete(): Boolean = !file.exists() || file.delete()
    }

    private inner class DocumentPlace(
        tree: Uri,
        folderId: String,
        override val name: String,
        override val access: FileWriteAccess?,
    ) : Place {
        private val folder = DocumentsContract.buildDocumentUriUsingTree(tree, folderId)
        private val file = DocumentsContract.buildDocumentUriUsingTree(tree, "$folderId/$name")
        override val folderName = folderId.substringAfterLast('/').substringAfterLast(':')

        override fun read(): ByteArray? = try {
            context.contentResolver.openInputStream(file)?.use { it.readBytes() }
        } catch (_: FileNotFoundException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }

        override fun write(content: ByteArray): Boolean {
            val before = read()
            // A plain text type makes some file apps add a second ending to the name.
            val target = if (before != null) file else {
                DocumentsContract.createDocument(context.contentResolver, folder, "application/octet-stream", name) ?: return false
            }
            return try {
                replace(target, content)
            } catch (error: IOException) {
                if (before != null) runCatching { replace(target, before) } else DocumentsContract.deleteDocument(context.contentResolver, target)
                throw error
            }
        }

        private fun replace(target: Uri, content: ByteArray): Boolean =
            context.contentResolver.openOutputStream(target, "wt")?.use { it.write(content); true } ?: false

        override fun delete(): Boolean = read() == null || DocumentsContract.deleteDocument(context.contentResolver, file)
    }

    internal companion object {
        private const val STORAGE_AUTHORITY = "com.android.externalstorage.documents"

        fun sidecarName(songFileName: String): String = "${File(songFileName).nameWithoutExtension}.lrc"

        /** The name Android's own file picker has for a folder on the phone or on a memory card. */
        fun File.storageDocumentId(): String? {
            val parts = invariantSeparatorsPath.removePrefix("/").split('/')
            if (parts.firstOrNull() != "storage") return null
            return if (parts.getOrNull(1) == "emulated") {
                if (parts.getOrNull(2) != "0") null else "primary:" + parts.drop(3).joinToString("/")
            } else {
                parts.getOrNull(1)?.let { volume -> "$volume:" + parts.drop(2).joinToString("/") }
            }
        }

        fun holds(tree: String, folder: String): Boolean =
            folder == tree || folder.startsWith(if (tree.endsWith(':')) tree else "$tree/")
    }
}
