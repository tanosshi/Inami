package com.tanos.inami.provider.soulseek.network.soulseek

import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekSearchItem
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.security.MessageDigest
import java.util.zip.InflaterInputStream

internal object SoulseekCodec {
    const val LOGIN = 1
    const val SET_LISTEN_PORT = 2
    const val GET_PEER_ADDRESS = 3
    const val CONNECT_TO_PEER = 18
    const val RELOGGED = 41
    const val FILE_SEARCH = 26
    const val PEER_SEARCH_RESPONSE = 9
    const val PEER_INIT = 1
    const val QUEUE_UPLOAD = 43
    const val TRANSFER_REQUEST = 40
    const val TRANSFER_RESPONSE = 41
    const val PLACE_IN_QUEUE_RESPONSE = 44
    const val UPLOAD_FAILED = 46
    const val UPLOAD_DENIED = 50
    const val PIERCE_FIREWALL = 0
    const val PEER_CONNECTION = "P"
    const val FILE_CONNECTION = "F"
    /**
     * The server shortchanges majors it does not recognise: the login reply drops the hash and searches get
     * almost no peer relays. 170 is the value Inami shipped with before that was noticed.
     */
    const val MAJOR_VERSION = 170
    const val MINOR_VERSION = 260615

    private const val MAX_FRAME_BYTES = 16 * 1024 * 1024
    private const val MAX_INFLATED_BYTES = 64 * 1024 * 1024
    private const val MAX_STRING_BYTES = 4 * 1024 * 1024
    private const val MAX_FILES_PER_RESPONSE = 10_000
    private const val MAX_ATTRIBUTES = 32

    fun writeLogin(output: OutputStream, username: String, password: String) {
        writeServerMessage(output, LOGIN) {
            writeString(username)
            writeString(password)
            writeIntLe(MAJOR_VERSION)
            writeString(md5(username + password))
            writeIntLe(MINOR_VERSION)
        }
    }

    fun writeSetListenPort(output: OutputStream, port: Int) =
        writeServerMessage(output, SET_LISTEN_PORT) { writeIntLe(port) }

    fun writeFileSearch(output: OutputStream, token: Int, query: String) =
        writeServerMessage(output, FILE_SEARCH) {
            writeIntLe(token)
            writeString(query)
        }

    fun writePierceFirewall(output: OutputStream, token: Int) {
        val body = ByteArrayOutputStream().apply {
            write(PIERCE_FIREWALL)
            writeIntLe(token)
        }.toByteArray()
        output.writeIntLe(body.size)
        output.write(body)
        output.flush()
    }

    fun readFrame(input: InputStream): ByteArray {
        val length = input.readIntLe()
        require(length in 1..MAX_FRAME_BYTES) { "Invalid Soulseek frame length: $length" }
        return input.readExactly(length)
    }

    fun serverCode(frame: ByteArray): Int {
        require(frame.size >= 4) { "Soulseek server frame is missing its code" }
        return frame.intLeAt(0)
    }

    fun readRawIntLe(input: InputStream): Int = input.readIntLe()

    fun writeRawLongLe(output: OutputStream, value: Long) {
        output.writeIntLe((value and 0xffffffffL).toInt())
        output.writeIntLe((value ushr 32).toInt())
        output.flush()
    }

    fun parseLogin(frame: ByteArray): SoulseekLoginResult {
        val reader = Reader(frame, 4)
        val success = reader.readByte() != 0
        val message = reader.readString()
        if (!success) throw SoulseekLoginException(message.ifBlank { "Soulseek rejected the login" })
        reader.skip(4)
        if (reader.remaining >= 4) reader.readString()
        return SoulseekLoginResult(username = "", serverMessage = message)
    }

    fun parseConnectToPeer(frame: ByteArray): ConnectToPeer {
        val reader = Reader(frame, 4)
        val username = reader.readString()
        val type = reader.readString()
        val address = InetAddress.getByAddress(reader.readBytes(4).reversedArray())
        val port = reader.readInt()
        val token = reader.readInt()
        return ConnectToPeer(username, type, address, port, token)
    }

    fun writeGetPeerAddress(output: OutputStream, username: String) =
        writeServerMessage(output, GET_PEER_ADDRESS) { writeString(username) }

    fun parseGetPeerAddress(frame: ByteArray): PeerAddress {
        val reader = Reader(frame, 4)
        val username = reader.readString()
        val address = InetAddress.getByAddress(reader.readBytes(4).reversedArray())
        val port = reader.readInt()
        return PeerAddress(username, address, port)
    }

    fun writeConnectToPeer(output: OutputStream, token: Int, username: String, type: String) =
        writeServerMessage(output, CONNECT_TO_PEER) {
            writeIntLe(token)
            writeString(username)
            writeString(type)
        }

    fun writePeerInit(output: OutputStream, myUsername: String, type: String, token: Int) {
        val body = ByteArrayOutputStream().apply {
            write(PEER_INIT)
            writeString(myUsername)
            writeString(type)
            writeIntLe(token)
        }.toByteArray()
        output.writeIntLe(body.size)
        output.write(body)
        output.flush()
    }

    fun writeQueueUpload(output: OutputStream, filename: String) =
        writeServerMessage(output, QUEUE_UPLOAD) { writeString(filename) }

    fun parseTransferRequest(frame: ByteArray): TransferRequest {
        val reader = Reader(frame, 4)
        val direction = reader.readInt()
        val token = reader.readInt()
        val filename = reader.readString()
        val filesize = if (direction == 1) reader.readLong() else 0L
        return TransferRequest(direction, token, filename, filesize)
    }

    fun writeTransferResponse(output: OutputStream, token: Int, allowed: Boolean) =
        writeServerMessage(output, TRANSFER_RESPONSE) {
            writeIntLe(token)
            write(if (allowed) 1 else 0)
        }

    fun parseUploadDenied(frame: ByteArray): UploadDenied {
        val reader = Reader(frame, 4)
        val filename = reader.readString()
        val reason = if (reader.remaining > 0) reader.readString() else ""
        return UploadDenied(filename, reason)
    }

    fun parseUploadFailed(frame: ByteArray): String = Reader(frame, 4).readString()

    fun parsePlaceInQueue(frame: ByteArray): Int {
        val reader = Reader(frame, 4)
        reader.readString()
        return if (reader.remaining >= 4) reader.readInt() else -1
    }

    fun peerCode(frame: ByteArray): Int = serverCode(frame)

    fun peerInitCode(frame: ByteArray): Int {
        require(frame.isNotEmpty()) { "Soulseek peer-init frame is empty" }
        return frame[0].toInt() and 0xff
    }

    fun parsePierceFirewall(frame: ByteArray): Int = Reader(frame, 1).readInt()

    fun parsePeerInit(frame: ByteArray): PeerInit {
        val reader = Reader(frame, 1)
        val username = reader.readString()
        val type = reader.readString()
        val token = if (reader.remaining >= 4) reader.readInt() else 0
        return PeerInit(username, type, token)
    }

    fun parseSearchResponse(frame: ByteArray): ParsedSearchResponse? {
        if (frame.size < 5 || frame.intLeAt(0) != PEER_SEARCH_RESPONSE) return null
        val inflated = InflaterInputStream(ByteArrayInputStream(frame, 4, frame.size - 4)).use {
            it.readLimitedBytes(MAX_INFLATED_BYTES)
        }
        val reader = Reader(inflated)
        val username = reader.readString()
        val token = reader.readInt()
        val fileCount = reader.readCount(MAX_FILES_PER_RESPONSE, "file")
        val items = ArrayList<SoulseekSearchItem>(minOf(fileCount, 100))
        repeat(fileCount) {
            reader.readByte()
            val fileName = reader.readString()
            val size = reader.readLong()
            reader.readString()
            val attributeCount = reader.readCount(MAX_ATTRIBUTES, "attribute")
            var bitrate: Int? = null
            var duration: Int? = null
            repeat(attributeCount) {
                when (reader.readInt()) {
                    0 -> bitrate = reader.readInt()
                    1 -> duration = reader.readInt()
                    else -> reader.readInt()
                }
            }
            if (fileName.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS) {
                items += SoulseekSearchItem(
                    username = username,
                    fileName = fileName,
                    sizeBytes = size,
                    bitrateKbps = bitrate,
                    durationSeconds = duration,
                )
            }
        }
        val freeUploadSlot = reader.remaining > 0 && reader.readByte() != 0
        val uploadSpeed = if (reader.remaining >= 4) reader.readInt().toLong() and 0xFFFFFFFFL else 0L
        val queueLength = if (reader.remaining >= 4) reader.readInt().coerceAtLeast(0) else 0
        return ParsedSearchResponse(
            username = username,
            token = token,
            items = items.map {
                it.copy(
                    freeUploadSlot = freeUploadSlot,
                    uploadSpeedBytesPerSecond = uploadSpeed,
                    queueLength = queueLength,
                )
            },
        )
    }

    private fun writeServerMessage(
        output: OutputStream,
        code: Int,
        payload: ByteArrayOutputStream.() -> Unit,
    ) {
        val body = ByteArrayOutputStream().apply {
            writeIntLe(code)
            payload()
        }.toByteArray()
        output.writeIntLe(body.size)
        output.write(body)
        output.flush()
    }

    private fun ByteArrayOutputStream.writeString(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeIntLe(bytes.size)
        write(bytes)
    }

    private fun md5(value: String): String =
        MessageDigest.getInstance("MD5")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }

    private fun OutputStream.writeIntLe(value: Int) {
        write(value and 0xff)
        write(value ushr 8 and 0xff)
        write(value ushr 16 and 0xff)
        write(value ushr 24 and 0xff)
    }

    private fun InputStream.readIntLe(): Int {
        val bytes = readExactly(4)
        return bytes.intLeAt(0)
    }

    private fun InputStream.readExactly(count: Int): ByteArray {
        val bytes = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = read(bytes, offset, count - offset)
            if (read < 0) throw EOFException("Unexpected end of Soulseek stream")
            offset += read
        }
        return bytes
    }

    private fun InputStream.readLimitedBytes(maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            require(output.size() + read <= maxBytes) { "Soulseek message expands beyond $maxBytes bytes" }
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun ByteArray.intLeAt(offset: Int): Int =
        (this[offset].toInt() and 0xff) or
            ((this[offset + 1].toInt() and 0xff) shl 8) or
            ((this[offset + 2].toInt() and 0xff) shl 16) or
            ((this[offset + 3].toInt() and 0xff) shl 24)

    data class ConnectToPeer(
        val username: String,
        val type: String,
        val address: InetAddress,
        val port: Int,
        val token: Int,
    )

    data class PeerAddress(
        val username: String,
        val address: InetAddress,
        val port: Int,
    )

    data class TransferRequest(
        val direction: Int,
        val token: Int,
        val filename: String,
        val filesize: Long,
    )

    data class UploadDenied(
        val filename: String,
        val reason: String,
    )

    data class PeerInit(
        val username: String,
        val type: String,
        val token: Int,
    )

    data class ParsedSearchResponse(
        val username: String,
        val token: Int,
        val items: List<SoulseekSearchItem>,
    )

    private class Reader(
        private val bytes: ByteArray,
        private var position: Int = 0,
    ) {
        val remaining: Int get() = bytes.size - position

        fun readByte(): Int {
            requireAvailable(1)
            return bytes[position++].toInt() and 0xff
        }

        fun readInt(): Int {
            requireAvailable(4)
            return bytes.intLeAt(position).also { position += 4 }
        }

        fun readLong(): Long {
            val low = readInt().toLong() and 0xffffffffL
            val high = readInt().toLong() and 0xffffffffL
            return low or (high shl 32)
        }

        fun readString(): String {
            val length = readInt()
            require(length in 0..MAX_STRING_BYTES) { "Invalid Soulseek string length: $length" }
            return readBytes(length).toString(Charsets.UTF_8)
        }

        fun readBytes(count: Int): ByteArray {
            requireAvailable(count)
            return bytes.copyOfRange(position, position + count).also { position += count }
        }

        fun readCount(max: Int, label: String): Int =
            readInt().also { require(it in 0..max) { "Invalid Soulseek $label count: $it" } }

        fun skip(count: Int) {
            requireAvailable(count)
            position += count
        }

        private fun requireAvailable(count: Int) {
            require(count >= 0 && position + count <= bytes.size) { "Truncated Soulseek message" }
        }
    }

    private val AUDIO_EXTENSIONS = setOf("aac", "flac", "m4a", "mp3", "ogg", "opus", "wav", "wma")
}

class SoulseekLoginException(message: String) : Exception(message)
