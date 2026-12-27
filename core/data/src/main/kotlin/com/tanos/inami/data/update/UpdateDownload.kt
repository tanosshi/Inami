package com.tanos.inami.data.update

import com.tanos.inami.common.InamiConstants
import com.tanos.inami.common.UserFacingException
import com.tanos.inami.data.AppUpdateFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Fetches the update into [target]; what a broken connection left behind is continued. */
internal class UpdateDownload(private val client: OkHttpClient) {
    /** Blocks until the file is complete. */
    fun fetch(file: AppUpdateFile, target: File, onProgress: (bytes: Long, total: Long) -> Unit) {
        if (target.exists()) {
            if (file.sizeBytes <= 0 || target.length() == file.sizeBytes) return
            target.delete()
        }
        val part = File(target.path + PART)
        if (file.sizeBytes > 0 && part.length() > file.sizeBytes) part.delete()
        if (file.sizeBytes <= 0 || part.length() < file.sizeBytes) receive(file, part, onProgress)
        if (!part.renameTo(target)) throw IOException("Couldn't rename ${part.name}")
    }

    private fun receive(file: AppUpdateFile, part: File, onProgress: (Long, Long) -> Unit) {
        val have = part.length()
        val request = Request.Builder()
            .url(file.url)
            .header("User-Agent", InamiConstants.USER_AGENT)
            .header("Accept-Encoding", "identity")
            .apply { if (have > 0) header("Range", "bytes=$have-") }
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == RANGE_NOT_SATISFIABLE) part.delete()
            if (!response.isSuccessful) throw UserFacingException("GitHub answered with HTTP ${response.code}. Try again later.")
            val body = response.body ?: throw IOException("Empty answer")
            val start = if (response.continuesAt(have)) have else 0L
            val total = file.sizeBytes.takeIf { it > 0 } ?: body.contentLength().let { if (it > 0) start + it else 0L }
            var bytes = start
            onProgress(bytes, total)
            FileOutputStream(part, start > 0).use { output ->
                val buffer = ByteArray(BUFFER)
                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        bytes += read
                        onProgress(bytes, total)
                    }
                }
                output.fd.sync()
            }
            if (total > 0 && bytes != total) {
                if (bytes > total) part.delete()
                throw IOException("Received $bytes of $total bytes")
            }
        }
    }

    private fun Response.continuesAt(have: Long): Boolean =
        have > 0 && code == PARTIAL_CONTENT && header("Content-Range")?.startsWith("bytes $have-") == true

    companion object {
        const val PART = ".part"
        private const val PARTIAL_CONTENT = 206
        private const val RANGE_NOT_SATISFIABLE = 416
        private const val BUFFER = 64 * 1024
    }
}
