package com.tanos.inami.data

import android.util.Log
import kotlinx.coroutines.flow.StateFlow
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.thread

@Singleton
class SoulseekStreamServer @Inject constructor() {

    private data class Entry(
        val file: File,
        val total: Long,
        val watermark: StateFlow<Long>,
        val completion: StateFlow<SoulseekStreamCompletion?>,
        val contentType: String,
    )

    private val entries = ConcurrentHashMap<String, Entry>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var boundPort: Int = -1

    @Synchronized
    private fun ensureStarted(): Int {
        val existing = serverSocket
        if (existing != null && !existing.isClosed) return boundPort
        val loopback = InetAddress.getByName(LOOPBACK)
        val socket = ServerSocket(0, BACKLOG, loopback)
        serverSocket = socket
        boundPort = socket.localPort
        thread(name = "SoulseekStreamServer", isDaemon = true) { acceptLoop(socket) }
        Log.i(TAG, "stream server listening on $LOOPBACK:$boundPort")
        return boundPort
    }

    fun register(handle: SoulseekStreamHandle): String {
        val port = ensureStarted()
        entries[handle.id] = Entry(
            file = handle.cacheFile,
            total = handle.total,
            watermark = handle.watermark,
            completion = handle.completion,
            contentType = contentTypeFor(handle.cacheFile.name),
        )
        return "http://$LOOPBACK:$port/${handle.id}"
    }

    fun unregister(id: String) {
        entries.remove(id)
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (error: Exception) {
                if (socket.isClosed) break else continue
            }
            thread(name = "SoulseekStreamConn", isDaemon = true) {
                runCatching { handleConnection(client) }
                runCatching { client.close() }
            }
        }
    }

    private fun handleConnection(client: Socket) {
        client.tcpNoDelay = true
        val input = client.getInputStream()
        val output = BufferedOutputStream(client.getOutputStream())
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) {
            writeStatusOnly(output, "400 Bad Request")
            return
        }
        val method = parts[0]
        val path = parts[1].trimStart('/').substringBefore('?')
        var rangeStart = 0L
        while (true) {
            val header = readLine(input) ?: break
            if (header.isEmpty()) break
            val lower = header.lowercase()
            if (lower.startsWith("range:")) {
                rangeStart = parseRangeStart(header)
            }
        }
        val entry = entries[path]
        if (entry == null) {
            writeStatusOnly(output, "404 Not Found")
            return
        }
        if (method != "GET" && method != "HEAD") {
            writeStatusOnly(output, "405 Method Not Allowed")
            return
        }
        serve(output, entry, rangeStart, headOnly = method == "HEAD")
    }

    private fun serve(output: OutputStream, entry: Entry, rangeStartRaw: Long, headOnly: Boolean) {
        val total = entry.total
        val rangeStart = rangeStartRaw.coerceIn(0L, if (total > 0) total else Long.MAX_VALUE)
        val partial = rangeStart > 0L
        val remaining = if (total > 0) total - rangeStart else -1L

        awaitReadable(entry, rangeStart)

        val statusLine = if (partial) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
        val builder = StringBuilder()
        builder.append(statusLine).append(CRLF)
        builder.append("Accept-Ranges: bytes").append(CRLF)
        builder.append("Content-Type: ").append(entry.contentType).append(CRLF)
        builder.append("Connection: close").append(CRLF)
        if (total > 0) {
            builder.append("Content-Length: ").append(remaining).append(CRLF)
            if (partial) {
                builder.append("Content-Range: bytes ")
                    .append(rangeStart).append('-').append(total - 1).append('/').append(total)
                    .append(CRLF)
            }
        }
        builder.append(CRLF)
        output.write(builder.toString().toByteArray(Charsets.US_ASCII))
        output.flush()
        if (headOnly || (total in 0..rangeStart)) {
            return
        }
        streamBody(output, entry, rangeStart)
    }

    private fun streamBody(output: OutputStream, entry: Entry, start: Long) {
        val total = entry.total
        val buffer = ByteArray(CHUNK)
        var position = start
        RandomAccessFile(entry.file, "r").use { raf ->
            while (total <= 0L || position < total) {
                val available = availableAt(entry, position)
                if (available <= position) {
                    if (isFinished(entry, position)) break
                    Thread.sleep(POLL_MS)
                    continue
                }
                raf.seek(position)
                val want = if (total > 0) {
                    minOf(buffer.size.toLong(), total - position, available - position).toInt()
                } else {
                    minOf(buffer.size.toLong(), available - position).toInt()
                }
                if (want <= 0) {
                    if (isFinished(entry, position)) break
                    Thread.sleep(POLL_MS)
                    continue
                }
                val read = raf.read(buffer, 0, want)
                if (read <= 0) {
                    if (isFinished(entry, position)) break
                    Thread.sleep(POLL_MS)
                    continue
                }
                try {
                    output.write(buffer, 0, read)
                    output.flush()
                } catch (error: Exception) {
                    return
                }
                position += read
            }
        }
    }

    private fun awaitReadable(entry: Entry, start: Long) {
        val target = start + PREBUFFER_BYTES
        while (true) {
            val available = availableAt(entry, start)
            if (available >= target) return
            val total = entry.total
            if (total in 1..available) return
            if (isFinished(entry, start) && available > start) return
            if (isFailed(entry)) return
            Thread.sleep(POLL_MS)
        }
    }

    private fun availableAt(entry: Entry, position: Long): Long {
        val mark = entry.watermark.value
        return maxOf(mark, position)
    }

    private fun isFinished(entry: Entry, position: Long): Boolean {
        val status = entry.completion.value?.status ?: return false
        if (status == SoulseekStreamStatus.FAILED) return true
        return entry.watermark.value <= position
    }

    private fun isFailed(entry: Entry): Boolean =
        entry.completion.value?.status == SoulseekStreamStatus.FAILED

    private fun parseRangeStart(header: String): Long {
        val spec = header.substringAfter(':').trim()
        val value = spec.removePrefix("bytes=").substringBefore('-').trim()
        return value.toLongOrNull() ?: 0L
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) {
                if (prev == '\r'.code && sb.isNotEmpty()) sb.setLength(sb.length - 1)
                return sb.toString()
            }
            sb.append(b.toChar())
            prev = b
            if (sb.length > MAX_LINE) return sb.toString()
        }
    }

    private fun writeStatusOnly(output: OutputStream, status: String) {
        val response = "HTTP/1.1 $status${CRLF}Content-Length: 0${CRLF}Connection: close$CRLF$CRLF"
        runCatching {
            output.write(response.toByteArray(Charsets.US_ASCII))
            output.flush()
        }
    }

    private fun contentTypeFor(name: String): String =
        when (name.substringAfterLast('.', "").lowercase()) {
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "ogg", "oga" -> "audio/ogg"
            "m4a", "aac" -> "audio/mp4"
            else -> "audio/mpeg"
        }

    private companion object {
        const val TAG = "SoulseekStream"
        const val LOOPBACK = "127.0.0.1"
        const val BACKLOG = 8
        const val CHUNK = 64 * 1024
        const val POLL_MS = 50L
        const val PREBUFFER_BYTES = 96L * 1024L
        const val MAX_LINE = 8192
        const val CRLF = "\r\n"
    }
}
