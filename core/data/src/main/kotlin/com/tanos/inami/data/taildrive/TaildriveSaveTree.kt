package com.tanos.inami.data.taildrive

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException

internal class SaveFolderUnavailableException(message: String) : IOException(message)

internal class LocalWriteException(cause: IOException) : IOException(cause.message, cause)

internal class TaildriveSaveTree private constructor(
    private val context: Context,
    root: DocumentFile,
    private val rootFolder: String,
) {
    private val rootDirectory = Directory(root)
    private val directories = HashMap<List<String>, Directory>()

    fun directory(segments: List<String>): Directory {
        directories[segments]?.let { return it }
        val parent = if (segments.isEmpty()) rootDirectory.child(rootFolder) else directory(segments.dropLast(1))
        val directory = if (segments.isEmpty()) parent else parent.child(TaildriveFiles.safeName(segments.last()))
        directories[segments] = directory
        return directory
    }

    inner class Directory(private val folder: DocumentFile) {
        private val children: MutableMap<String, DocumentFile> by lazy {
            folder.listFiles().associateByTo(HashMap()) { it.name.orEmpty() }
        }

        fun find(name: String): DocumentFile? = children[name]

        fun child(name: String): Directory {
            val existing = children[name]?.takeIf(DocumentFile::isDirectory)
            val created = existing ?: folder.createDirectory(name)
                ?: throw SaveFolderUnavailableException("The download folder refused to create “$name”.")
            children[created.name ?: name] = created
            return Directory(created)
        }

        fun publish(part: File, name: String, tag: String): DocumentFile {
            val temporaryName = ".inami-taildrive-$tag.part"
            children.remove(temporaryName)?.let { runCatching { it.delete() } }
            val temporary = folder.createFile(OCTET_STREAM, temporaryName)
                ?: throw SaveFolderUnavailableException("The download folder refused a new file.")
            try {
                val output = context.contentResolver.openOutputStream(temporary.uri, "w")
                    ?: throw SaveFolderUnavailableException("The download folder refused the file write.")
                try {
                    output.use { stream -> part.inputStream().use { it.copyTo(stream, COPY_BUFFER_BYTES) } }
                } catch (error: IOException) {
                    throw LocalWriteException(error)
                }
                if (!temporary.renameTo(name)) throw LocalWriteException(IOException("Couldn't name the saved file."))
                if (temporary.name != name) {
                    temporary.delete()
                    folder.findFile(name)?.let { existing ->
                        children[name] = existing
                        return existing
                    }
                    throw LocalWriteException(IOException("The saved file was renamed by the storage provider."))
                }
                children[name] = temporary
                return temporary
            } catch (error: Throwable) {
                runCatching { if (temporary.exists() && temporary.name != name) temporary.delete() }
                throw error
            }
        }
    }

    companion object {
        private const val ROOT_FOLDER = "Taildrive"
        private const val OCTET_STREAM = "application/octet-stream"
        private const val COPY_BUFFER_BYTES = 64 * 1024

        /** [rootFolder] is the folder inside the download folder that everything goes into. */
        fun open(context: Context, treeUri: String, rootFolder: String = ROOT_FOLDER): TaildriveSaveTree {
            val root = runCatching { DocumentFile.fromTreeUri(context, Uri.parse(treeUri)) }.getOrNull()
                ?.takeIf { runCatching { it.canWrite() }.getOrDefault(false) }
                ?: throw SaveFolderUnavailableException("Inami can no longer write to the download folder.")
            return TaildriveSaveTree(context, root, TaildriveFiles.safeName(rootFolder))
        }
    }
}
