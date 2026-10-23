package com.tanos.inami.feature.shell.settings

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.tanos.inami.model.PlayerLookFile
import com.tanos.inami.model.SavedPlayerLook
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes [saved] as a player look file to the cache and opens the share sheet for it. */
internal suspend fun shareSavedPlayerLook(context: Context, saved: SavedPlayerLook) {
    val uri = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, SHARE_DIRECTORY).apply { mkdirs() }
        directory.listFiles()?.forEach(File::delete)
        val file = File(directory, saved.name.toFileName() + PlayerLookFile.EXTENSION)
        file.writeText(PlayerLookFile.encode(saved))
        FileProvider.getUriForFile(context, "${context.packageName}.shell.files", file)
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Inami player look: ${saved.name}")
        clipData = ClipData.newRawUri(saved.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share “${saved.name}”").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** The player look in the picked file, or null when it can't be read or isn't one. */
internal suspend fun readPlayerLookFile(context: Context, uri: Uri): PlayerLookFile? = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            // A look file is a few kilobytes; anything far larger is not one.
            val bytes = input.readNBytesCompat(MAX_FILE_BYTES + 1)
            if (bytes.size > MAX_FILE_BYTES) null else PlayerLookFile.decode(bytes.decodeToString())
        }
    }.getOrNull()
}

private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val buffer = java.io.ByteArrayOutputStream()
    val chunk = ByteArray(8 * 1024)
    while (buffer.size() < limit) {
        val read = read(chunk, 0, minOf(chunk.size, limit - buffer.size()))
        if (read < 0) break
        buffer.write(chunk, 0, read)
    }
    return buffer.toByteArray()
}

private fun String.toFileName(): String =
    replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(' ', '-').ifEmpty { "player-look" }

private const val SHARE_DIRECTORY = "player-looks"
private const val MAX_FILE_BYTES = 256 * 1024
