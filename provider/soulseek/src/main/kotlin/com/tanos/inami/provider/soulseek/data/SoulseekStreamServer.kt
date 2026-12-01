package com.tanos.inami.provider.soulseek.data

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

    /** Read live: a stream's file and size are only settled once an uploader wins the race for the first byte. */
    private class Entry(private val handle: SoulseekStreamHandle) {
        val file: File get() = handle.cacheFile
        val total: Long get() = handle.total
        val watermark: StateFlow<Long> get() = handle.watermark
        val completion: StateFlow<SoulseekStreamCompletion?> get() = handle.completion
    }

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

    fun register(key: String, handle: SoulseekStreamHandle): String {
        val port = ensureStarted()
        entries[key] = Entry(handle)
        return "http://$LOOPBACK:$port/$key"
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
        if (entries[path] == null) {
            writeStatusOnly(output, "404 Not Found")
            return
        }
        if (method != "GET" && method != "HEAD") {
            writeStatusOnly(output, "405 Method Not Allowed")
            return
        }
        val entry = awaitBytesAt(path, rangeStart)
        if (entry == null) {
            writeStatusOnly(output, "503 Service Unavailable")
            return
        }
        serve(output, entry, rangeStart, headOnly = method == "HEAD")
    }

    private fun awaitBytesAt(key: String, start: Long): Entry? {
        while (true) {
            val entry = entries[key] ?: return null
            if (entry.total in 1..start || entry.watermark.value > start) return entry
            if (entry.completion.value?.status == SoulseekStreamStatus.COMPLETED) return entry
            Thread.sleep(POLL_MS)
        }
    }

    private fun serve(output: OutputStream, entry: Entry, rangeStartRaw: Long, headOnly: Boolean) {
        val total = entry.total
        val rangeStart = rangeStartRaw.coerceIn(0L, if (total > 0) total else Long.MAX_VALUE)
        val partial = rangeStart > 0L
        val remaining = if (total > 0) total - rangeStart else -1L

        val statusLine = if (partial) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
        val builder = StringBuilder()
        builder.append(statusLine).append(CRLF)
        builder.append("Accept-Ranges: bytes").append(CRLF)
        builder.append("Content-Type: ").append(contentTypeFor(entry.file.name)).append(CRLF)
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
                raf.seek(position)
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

    private fun availableAt(entry: Entry, position: Long): Long {
        val mark = entry.watermark.value
        return maxOf(mark, position)
    }

    private fun isFinished(entry: Entry, position: Long): Boolean {
        val status = entry.completion.value?.status ?: return false
        if (status == SoulseekStreamStatus.FAILED) return true
        return entry.watermark.value <= position
    }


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
        const val MAX_LINE = 8192
        const val CRLF = "\r\n"
    }
}
