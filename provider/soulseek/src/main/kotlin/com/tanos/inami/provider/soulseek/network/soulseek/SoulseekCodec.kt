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
import java.util.zip.DeflaterOutputStream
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
    const val DISTRIBUTED_CONNECTION = "D"

    const val WATCH_USER = 5
    const val GET_USER_STATUS = 7
    const val SAY_CHATROOM = 13
    const val JOIN_ROOM = 14
    const val LEAVE_ROOM = 15
    const val USER_JOINED_ROOM = 16
    const val USER_LEFT_ROOM = 17
    const val MESSAGE_USER = 22
    const val MESSAGE_ACKED = 23
    const val SET_STATUS = 28
    const val SHARED_FOLDERS_FILES = 35
    const val GET_USER_STATS = 36
    const val ROOM_LIST = 64
    const val PRIVILEGED_USERS = 69
    const val HAVE_NO_PARENT = 71
    const val CHECK_PRIVILEGES = 92
    const val EMBEDDED_MESSAGE = 93
    const val ACCEPT_CHILDREN = 100
    const val POSSIBLE_PARENTS = 102
    const val WISHLIST_SEARCH = 103
    const val WISHLIST_INTERVAL = 104
    const val SEND_UPLOAD_SPEED = 121
    const val BRANCH_LEVEL = 126
    const val BRANCH_ROOT = 127
    const val RESET_DISTRIBUTED = 130
    const val CANT_CONNECT_TO_PEER = 1001

    const val SHARED_FILE_LIST_REQUEST = 4
    const val SHARED_FILE_LIST_RESPONSE = 5
    const val USER_INFO_REQUEST = 15
    const val USER_INFO_RESPONSE = 16
    const val FOLDER_CONTENTS_REQUEST = 36
    const val FOLDER_CONTENTS_RESPONSE = 37
    const val PLACE_IN_QUEUE_REQUEST = 51

    const val DISTRIB_SEARCH = 3
    const val DISTRIB_BRANCH_LEVEL = 4
    const val DISTRIB_BRANCH_ROOT = 5

    const val STATUS_AWAY = 1
    const val STATUS_ONLINE = 2
    const val UPLOAD_PERMISSION_EVERYONE = 1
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
    private const val MAX_ROOM_USERS = 100_000
    private const val MAX_ROOMS = 100_000
    private const val MAX_PRIVILEGED = 1_000_000
    private const val MAX_PARENTS = 64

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

    fun writeRawIntLe(output: OutputStream, value: Int) {
        output.writeIntLe(value)
        output.flush()
    }

    fun readRawLongLe(input: InputStream): Long {
        val low = input.readIntLe().toLong() and 0xffffffffL
        val high = input.readIntLe().toLong() and 0xffffffffL
        return low or (high shl 32)
    }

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

    fun writeMessageUser(output: OutputStream, username: String, text: String) =
        writeServerMessage(output, MESSAGE_USER) {
            writeString(username)
            writeString(text)
        }

    fun writeMessageAcked(output: OutputStream, id: Int) =
        writeServerMessage(output, MESSAGE_ACKED) { writeIntLe(id) }

    fun parseMessageUser(frame: ByteArray): PrivateMessage {
        val reader = Reader(frame, 4)
        val id = reader.readInt()
        val timestamp = reader.readInt().toLong() and 0xffffffffL
        val username = reader.readString()
        val text = reader.readString()
        val isNew = reader.remaining > 0 && reader.readByte() != 0
        return PrivateMessage(id, timestamp, username, text, isNew)
    }

    fun writeSetStatus(output: OutputStream, status: Int) =
        writeServerMessage(output, SET_STATUS) { writeIntLe(status) }

    fun writeSharedFoldersFiles(output: OutputStream, folders: Int, files: Int) =
        writeServerMessage(output, SHARED_FOLDERS_FILES) {
            writeIntLe(folders)
            writeIntLe(files)
        }

    fun writeWatchUser(output: OutputStream, username: String) =
        writeServerMessage(output, WATCH_USER) { writeString(username) }

    fun parseWatchUser(frame: ByteArray): UserStats? {
        val reader = Reader(frame, 4)
        val username = reader.readString()
        if (reader.readByte() == 0) return null
        val status = reader.readInt()
        val speed = reader.readInt().toLong() and 0xffffffffL
        reader.skip(8)
        val files = reader.readInt()
        val folders = reader.readInt()
        return UserStats(username, status, speed, files, folders)
    }

    fun parseUserStatus(frame: ByteArray): UserStatus {
        val reader = Reader(frame, 4)
        val username = reader.readString()
        val status = reader.readInt()
        val privileged = reader.remaining > 0 && reader.readByte() != 0
        return UserStatus(username, status, privileged)
    }

    fun parseUserStats(frame: ByteArray): UserStats {
        val reader = Reader(frame, 4)
        val username = reader.readString()
        val speed = reader.readInt().toLong() and 0xffffffffL
        reader.skip(8)
        return UserStats(username, STATUS_ONLINE, speed, reader.readInt(), reader.readInt())
    }

    fun writeSayChatroom(output: OutputStream, room: String, text: String) =
        writeServerMessage(output, SAY_CHATROOM) {
            writeString(room)
            writeString(text)
        }

    fun parseSayChatroom(frame: ByteArray): RoomMessage {
        val reader = Reader(frame, 4)
        return RoomMessage(reader.readString(), reader.readString(), reader.readString())
    }

    fun writeJoinRoom(output: OutputStream, room: String) =
        writeServerMessage(output, JOIN_ROOM) {
            writeString(room)
            writeIntLe(0)
        }

    fun parseJoinRoom(frame: ByteArray): JoinedRoom {
        val reader = Reader(frame, 4)
        val room = reader.readString()
        val names = List(reader.readCount(MAX_ROOM_USERS, "room user")) { reader.readString() }
        val statuses = List(reader.readCount(MAX_ROOM_USERS, "room status")) { reader.readInt() }
        val stats = List(reader.readCount(MAX_ROOM_USERS, "room stats")) {
            reader.skip(12)
            reader.readInt() to reader.readInt()
        }
        val users = names.mapIndexed { index, name ->
            RoomUser(
                username = name,
                status = statuses.getOrElse(index) { STATUS_ONLINE },
                files = stats.getOrNull(index)?.first ?: 0,
                folders = stats.getOrNull(index)?.second ?: 0,
            )
        }
        return JoinedRoom(room, users)
    }

    fun writeLeaveRoom(output: OutputStream, room: String) =
        writeServerMessage(output, LEAVE_ROOM) { writeString(room) }

    fun parseRoomName(frame: ByteArray): String = Reader(frame, 4).readString()

    fun parseUserJoinedRoom(frame: ByteArray): Pair<String, RoomUser> {
        val reader = Reader(frame, 4)
        val room = reader.readString()
        val username = reader.readString()
        val status = reader.readInt()
        reader.skip(12)
        val files = reader.readInt()
        val folders = reader.readInt()
        return room to RoomUser(username, status, files, folders)
    }

    fun parseUserLeftRoom(frame: ByteArray): Pair<String, String> {
        val reader = Reader(frame, 4)
        return reader.readString() to reader.readString()
    }

    fun writeRoomList(output: OutputStream) = writeServerMessage(output, ROOM_LIST) {}

    fun parseRoomList(frame: ByteArray): List<RoomListing> {
        val reader = Reader(frame, 4)
        fun names() = List(reader.readCount(MAX_ROOMS, "room")) { reader.readString() }
        fun counts() = List(reader.readCount(MAX_ROOMS, "room count")) { reader.readInt() }
        val publicRooms = names().zip(counts()) { name, count -> RoomListing(name, count, private = false) }
        val owned = names().zip(counts()) { name, count -> RoomListing(name, count, private = true) }
        val other = names().zip(counts()) { name, count -> RoomListing(name, count, private = true) }
        return owned + other + publicRooms
    }

    fun parseUsernameList(frame: ByteArray): Set<String> {
        val reader = Reader(frame, 4)
        return HashSet<String>().apply {
            repeat(reader.readCount(MAX_PRIVILEGED, "privileged user")) { add(reader.readString().lowercase()) }
        }
    }

    fun parseUInt(frame: ByteArray): Long = Reader(frame, 4).readInt().toLong() and 0xffffffffL

    fun writeCheckPrivileges(output: OutputStream) = writeServerMessage(output, CHECK_PRIVILEGES) {}

    fun writeWishlistSearch(output: OutputStream, token: Int, query: String) =
        writeServerMessage(output, WISHLIST_SEARCH) {
            writeIntLe(token)
            writeString(query)
        }

    fun writeSendUploadSpeed(output: OutputStream, bytesPerSecond: Int) =
        writeServerMessage(output, SEND_UPLOAD_SPEED) { writeIntLe(bytesPerSecond) }

    fun writeCantConnectToPeer(output: OutputStream, token: Int, username: String) =
        writeServerMessage(output, CANT_CONNECT_TO_PEER) {
            writeIntLe(token)
            writeString(username)
        }

    fun writeHaveNoParent(output: OutputStream, noParent: Boolean) =
        writeServerMessage(output, HAVE_NO_PARENT) { write(if (noParent) 1 else 0) }

    fun writeAcceptChildren(output: OutputStream, accept: Boolean) =
        writeServerMessage(output, ACCEPT_CHILDREN) { write(if (accept) 1 else 0) }

    fun writeBranchLevel(output: OutputStream, level: Int) =
        writeServerMessage(output, BRANCH_LEVEL) { writeIntLe(level) }

    fun writeBranchRoot(output: OutputStream, root: String) =
        writeServerMessage(output, BRANCH_ROOT) { writeString(root) }

    fun parsePossibleParents(frame: ByteArray): List<PeerAddress> {
        val reader = Reader(frame, 4)
        return List(reader.readCount(MAX_PARENTS, "parent")) {
            val username = reader.readString()
            val address = InetAddress.getByAddress(reader.readBytes(4).reversedArray())
            PeerAddress(username, address, reader.readInt())
        }
    }

    fun parseServerSearch(frame: ByteArray): SearchRequest {
        val reader = Reader(frame, 4)
        return SearchRequest(username = reader.readString(), token = reader.readInt(), query = reader.readString())
    }

    fun distributedCode(frame: ByteArray): Int {
        require(frame.isNotEmpty()) { "Soulseek distributed frame is empty" }
        return frame[0].toInt() and 0xff
    }

    fun parseDistribSearch(frame: ByteArray): SearchRequest? {
        val reader = Reader(frame, 1)
        reader.readInt()
        return SearchRequest(username = reader.readString(), token = reader.readInt(), query = reader.readString())
    }

    fun parseDistribBranchLevel(frame: ByteArray): Int = Reader(frame, 1).readInt()

    fun parseDistribBranchRoot(frame: ByteArray): String = Reader(frame, 1).readString()

    fun parseFolderContentsRequest(frame: ByteArray): Pair<Int, String> {
        val reader = Reader(frame, 4)
        return reader.readInt() to reader.readString()
    }

    fun parseFilePath(frame: ByteArray): String = Reader(frame, 4).readString()

    fun parseTransferResponse(frame: ByteArray): TransferResponse {
        val reader = Reader(frame, 4)
        val token = reader.readInt()
        val allowed = reader.readByte() != 0
        val reason = if (!allowed && reader.remaining >= 4) reader.readString() else ""
        return TransferResponse(token, allowed, reason)
    }

    fun writeUploadTransferRequest(output: OutputStream, token: Int, path: String, size: Long) =
        writeServerMessage(output, TRANSFER_REQUEST) {
            writeIntLe(1)
            writeIntLe(token)
            writeString(path)
            writeLongLe(size)
        }

    fun writeTransferDenied(output: OutputStream, token: Int, reason: String) =
        writeServerMessage(output, TRANSFER_RESPONSE) {
            writeIntLe(token)
            write(0)
            writeString(reason)
        }

    fun writePlaceInQueue(output: OutputStream, path: String, place: Int) =
        writeServerMessage(output, PLACE_IN_QUEUE_RESPONSE) {
            writeString(path)
            writeIntLe(place)
        }

    fun writePlaceInQueueRequest(output: OutputStream, path: String) =
        writeServerMessage(output, PLACE_IN_QUEUE_REQUEST) { writeString(path) }

    fun writeUploadFailed(output: OutputStream, path: String) =
        writeServerMessage(output, UPLOAD_FAILED) { writeString(path) }

    fun writeUploadDenied(output: OutputStream, path: String, reason: String) =
        writeServerMessage(output, UPLOAD_DENIED) {
            writeString(path)
            writeString(reason)
        }

    fun writeUserInfoResponse(
        output: OutputStream,
        description: String,
        picture: ByteArray?,
        uploadSlots: Int,
        queuedUploads: Int,
        slotFree: Boolean,
    ) = writeServerMessage(output, USER_INFO_RESPONSE) {
        writeString(description)
        if (picture != null && picture.isNotEmpty()) {
            write(1)
            writeIntLe(picture.size)
            write(picture)
        } else {
            write(0)
        }
        writeIntLe(uploadSlots)
        writeIntLe(queuedUploads)
        write(if (slotFree) 1 else 0)
        writeIntLe(UPLOAD_PERMISSION_EVERYONE)
    }

    fun compressSharedFileList(folders: List<SharedFolder>): ByteArray = deflate {
        writeIntLe(folders.size)
        folders.forEach { writeFolder(it) }
        writeIntLe(0)
        writeIntLe(0)
    }

    fun writeCompressedPeerMessage(output: OutputStream, code: Int, compressed: ByteArray) {
        output.writeIntLe(compressed.size + 4)
        output.writeIntLe(code)
        output.write(compressed)
        output.flush()
    }

    fun writeFolderContentsResponse(output: OutputStream, token: Int, folder: String, folders: List<SharedFolder>) {
        val compressed = deflate {
            writeIntLe(token)
            writeString(folder)
            writeIntLe(folders.size)
            folders.forEach { writeFolder(it) }
        }
        writeCompressedPeerMessage(output, FOLDER_CONTENTS_RESPONSE, compressed)
    }

    fun writeSearchResponse(
        output: OutputStream,
        username: String,
        token: Int,
        results: List<SharedSearchHit>,
        slotFree: Boolean,
        uploadSpeed: Int,
        queueLength: Int,
    ) {
        val compressed = deflate {
            writeString(username)
            writeIntLe(token)
            writeIntLe(results.size)
            results.forEach { hit ->
                write(1)
                writeString(hit.path)
                writeLongLe(hit.file.size)
                writeString("")
                writeAttributes(hit.file.attributes)
            }
            write(if (slotFree) 1 else 0)
            writeIntLe(uploadSpeed)
            writeIntLe(queueLength)
            writeIntLe(0)
            writeIntLe(0)
        }
        writeCompressedPeerMessage(output, PEER_SEARCH_RESPONSE, compressed)
    }

    private fun ByteArrayOutputStream.writeFolder(folder: SharedFolder) {
        writeString(folder.path)
        writeIntLe(folder.files.size)
        folder.files.forEach { file ->
            write(1)
            writeString(file.name)
            writeLongLe(file.size)
            writeString("")
            writeAttributes(file.attributes)
        }
    }

    private fun ByteArrayOutputStream.writeAttributes(attributes: IntArray) {
        writeIntLe(attributes.size / 2)
        attributes.forEach { writeIntLe(it) }
    }

    private fun ByteArrayOutputStream.writeLongLe(value: Long) {
        writeIntLe((value and 0xffffffffL).toInt())
        writeIntLe((value ushr 32).toInt())
    }

    private fun deflate(payload: ByteArrayOutputStream.() -> Unit): ByteArray {
        val raw = ByteArrayOutputStream().apply(payload)
        val compressed = ByteArrayOutputStream(raw.size() / 3 + 64)
        DeflaterOutputStream(compressed).use { raw.writeTo(it) }
        return compressed.toByteArray()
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

    data class PrivateMessage(
        val id: Int,
        val timestampSeconds: Long,
        val username: String,
        val text: String,
        val isNew: Boolean,
    )

    data class RoomMessage(val room: String, val username: String, val text: String)

    data class RoomUser(val username: String, val status: Int, val files: Int, val folders: Int)

    data class JoinedRoom(val room: String, val users: List<RoomUser>)

    data class RoomListing(val name: String, val users: Int, val private: Boolean)

    data class UserStatus(val username: String, val status: Int, val privileged: Boolean)

    data class UserStats(val username: String, val status: Int, val speed: Long, val files: Int, val folders: Int)

    data class SearchRequest(val username: String, val token: Int, val query: String)

    data class TransferResponse(val token: Int, val allowed: Boolean, val reason: String)

    class SharedFile(val name: String, val size: Long, val attributes: IntArray)

    class SharedFolder(val path: String, val files: List<SharedFile>)

    class SharedSearchHit(val path: String, val file: SharedFile)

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

class SoulseekLoginException(message: String) : Exception(message) {
    /** False when the server turned everybody down, for example because it is full. */
    val loginIsWrong: Boolean = listOf("INVALIDPASS", "INVALIDUSERNAME").any { message.contains(it, ignoreCase = true) }
}
