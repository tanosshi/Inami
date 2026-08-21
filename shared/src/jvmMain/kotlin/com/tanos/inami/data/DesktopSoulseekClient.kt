package com.tanos.inami.data

import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

internal class DesktopSoulseekClient {
    suspend fun login(username: String, password: String): SoulseekLoginResult = withContext(Dispatchers.IO) {
        connectAndLogin(username, password).use { it.login.copy(username = username) }
    }

    suspend fun search(username: String, password: String, query: String, limit: Int): SoulseekSearchResult =
        withContext(Dispatchers.IO) {
            require(query.isNotBlank()) { "Enter a Soulseek search query" }
            require(limit in 1..100) { "Search result limit must be between 1 and 100" }
            connectAndLogin(username, password).use { connection ->
                ServerSocket(0).use { listener ->
                    listener.soTimeout = SOCKET_POLL_TIMEOUT_MS
                    DesktopSoulseekCodec.writeSetListenPort(connection.socket.getOutputStream(), listener.localPort)
                    val token = Random.nextInt(1, Int.MAX_VALUE)
                    val items = ConcurrentLinkedQueue<SoulseekSearchItem>()
                    val users = Collections.synchronizedSet(mutableSetOf<String>())
                    coroutineScope {
                        val acceptJob = launch {
                            while (isActive && items.size < limit) {
                                try {
                                    listener.accept().use { readPeerResponses(it, token, items, users, limit) }
                                } catch (_: SocketTimeoutException) {
                                } catch (_: SocketException) {
                                    if (!isActive) break
                                }
                            }
                        }
                        val serverJob = launch {
                            val input = connection.socket.getInputStream()
                            while (isActive && items.size < limit) {
                                val frame = try {
                                    DesktopSoulseekCodec.readFrame(input)
                                } catch (_: SocketTimeoutException) {
                                    continue
                                } catch (_: EOFException) {
                                    break
                                }
                                if (DesktopSoulseekCodec.serverCode(frame) != DesktopSoulseekCodec.CONNECT_TO_PEER) continue
                                val peer = runCatching { DesktopSoulseekCodec.parseConnectToPeer(frame) }.getOrNull()
                                if (peer?.type == PEER_CONNECTION_TYPE) launch {
                                    connectToPeer(peer)?.use { socket ->
                                        DesktopSoulseekCodec.writePierceFirewall(socket.getOutputStream(), peer.token)
                                        readPeerResponses(socket, token, items, users, limit)
                                    }
                                }
                            }
                        }
                        DesktopSoulseekCodec.writeFileSearch(connection.socket.getOutputStream(), token, query.trim())
                        val deadline = System.currentTimeMillis() + SEARCH_WINDOW_MS
                        while (items.size < limit && System.currentTimeMillis() < deadline) delay(100)
                        acceptJob.cancelAndJoin()
                        serverJob.cancelAndJoin()
                        runCatching(listener::close)
                    }
                    SoulseekSearchResult(items.distinctBy { "${it.username}\u0000${it.fileName}" }.take(limit), users.size)
                }
            }
        }

    suspend fun download(
        username: String,
        password: String,
        item: SoulseekSearchItem,
        destination: File,
        onProgress: (Long, Long) -> Unit,
    ): SoulseekDownloadResult = withContext(Dispatchers.IO) {
        require(item.username.isNotBlank()) { "Soulseek result is missing an uploader" }
        require(item.fileName.isNotBlank()) { "Soulseek result is missing a file name" }
        destination.parentFile?.mkdirs()
        var received = 0L
        var failure: String? = null
        connectAndLogin(username, password).use { connection ->
            ServerSocket(0).use { listener ->
                listener.soTimeout = SOCKET_POLL_TIMEOUT_MS
                val serverOut = connection.socket.getOutputStream()
                DesktopSoulseekCodec.writeSetListenPort(serverOut, listener.localPort)
                val token = Random.nextInt(1, Int.MAX_VALUE)
                val address = resolvePeerAddress(connection, item.username)
                if (address == null) {
                    failure = "Could not resolve ${item.username} on Soulseek"
                    return@use
                }
                val peerSocket = AtomicReference<Socket?>(null)
                val fileSocket = AtomicReference<Socket?>(null)
                try {
                    coroutineScope {
                        val acceptJob = launch {
                            while (isActive) {
                                val incoming = try {
                                    listener.accept()
                                } catch (_: SocketTimeoutException) {
                                    continue
                                } catch (_: SocketException) {
                                    break
                                }
                                incoming.soTimeout = TRANSFER_READ_TIMEOUT_MS
                                incoming.tcpNoDelay = true
                                val init = readPeerInit(incoming)
                                when {
                                    init == null -> incoming.close()
                                    init.type == FILE_CONNECTION_TYPE -> if (!fileSocket.compareAndSet(null, incoming)) incoming.close()
                                    init.type == PEER_CONNECTION_TYPE -> if (!peerSocket.compareAndSet(null, incoming)) incoming.close()
                                    init.token == token -> if (!peerSocket.compareAndSet(null, incoming)) incoming.close()
                                    else -> if (!fileSocket.compareAndSet(null, incoming)) incoming.close()
                                }
                            }
                        }
                        val serverJob = launch {
                            val input = connection.socket.getInputStream()
                            while (isActive) {
                                val frame = try {
                                    DesktopSoulseekCodec.readFrame(input)
                                } catch (_: SocketTimeoutException) {
                                    continue
                                } catch (_: EOFException) {
                                    break
                                }
                                if (DesktopSoulseekCodec.serverCode(frame) != DesktopSoulseekCodec.CONNECT_TO_PEER) continue
                                val peerInfo = runCatching { DesktopSoulseekCodec.parseConnectToPeer(frame) }.getOrNull() ?: continue
                                launch {
                                    val socket = connectToPeer(peerInfo) ?: return@launch
                                    runCatching { DesktopSoulseekCodec.writePierceFirewall(socket.getOutputStream(), peerInfo.token) }
                                    socket.soTimeout = TRANSFER_READ_TIMEOUT_MS
                                    socket.tcpNoDelay = true
                                    val claimed = if (peerInfo.type == PEER_CONNECTION_TYPE) {
                                        peerSocket.compareAndSet(null, socket)
                                    } else fileSocket.compareAndSet(null, socket)
                                    if (!claimed) socket.close()
                                }
                            }
                        }
                        var peer = openDirectPeer(address, username, token)
                        if (peer == null) {
                            DesktopSoulseekCodec.writeConnectToPeer(serverOut, token, item.username, PEER_CONNECTION_TYPE)
                            peer = awaitSocket(peerSocket, PEER_WAIT_MS)
                        }
                        if (peer == null) failure = "Could not open a connection to ${item.username}" else try {
                            DesktopSoulseekCodec.writeQueueUpload(peer.getOutputStream(), item.fileName)
                            val wait = awaitTransferRequest(peer)
                            val request = wait.request
                            if (request == null) failure = wait.reason ?: "Upload was denied or timed out" else {
                                DesktopSoulseekCodec.writeTransferResponse(peer.getOutputStream(), request.token, true)
                                val total = request.filesize.takeIf { it > 0L } ?: item.sizeBytes
                                val transfer = fileSocket.get() ?: awaitSocket(fileSocket, FILE_WAIT_MS)
                                if (transfer == null) failure = "No Soulseek file connection was received" else {
                                    received = receiveFile(transfer, request.token, total, destination, onProgress)
                                    if (received <= 0L) failure = "No bytes were received"
                                    else if (total > 0L && received != total) failure = "Transfer ended early ($received of $total bytes)"
                                }
                            }
                        } catch (error: Throwable) {
                            failure = error.message ?: "Soulseek transfer failed"
                        }
                        serverJob.cancel()
                        acceptJob.cancelAndJoin()
                        runCatching { serverJob.cancelAndJoin() }
                    }
                } finally {
                    runCatching { peerSocket.get()?.close() }
                    runCatching { fileSocket.get()?.close() }
                }
            }
        }
        if (failure != null) {
            runCatching { destination.delete() }
            SoulseekDownloadResult(false, null, received, failure)
        } else SoulseekDownloadResult(true, destination.absolutePath, received, null)
    }

    private fun resolvePeerAddress(connection: ServerConnection, username: String): DesktopSoulseekCodec.PeerAddress? {
        DesktopSoulseekCodec.writeGetPeerAddress(connection.socket.getOutputStream(), username)
        val input = connection.socket.getInputStream()
        val deadline = System.currentTimeMillis() + RESOLVE_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            val frame = try {
                DesktopSoulseekCodec.readFrame(input)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: EOFException) {
                return null
            }
            if (DesktopSoulseekCodec.serverCode(frame) == DesktopSoulseekCodec.GET_PEER_ADDRESS) {
                val parsed = runCatching { DesktopSoulseekCodec.parseGetPeerAddress(frame) }.getOrNull() ?: continue
                if (parsed.username.equals(username, true) && parsed.port > 0 && !parsed.address.isAnyLocalAddress) return parsed
            }
        }
        return null
    }

    private fun openDirectPeer(address: DesktopSoulseekCodec.PeerAddress, username: String, token: Int): Socket? = runCatching {
        Socket().apply {
            connect(InetSocketAddress(address.address, address.port), TRANSFER_CONNECT_TIMEOUT_MS)
            soTimeout = TRANSFER_READ_TIMEOUT_MS
            tcpNoDelay = true
            DesktopSoulseekCodec.writePeerInit(getOutputStream(), username, PEER_CONNECTION_TYPE, token)
        }
    }.getOrNull()

    private fun readPeerInit(socket: Socket): IncomingInit? = runCatching {
        val frame = DesktopSoulseekCodec.readFrame(socket.getInputStream())
        when (DesktopSoulseekCodec.peerInitCode(frame)) {
            DesktopSoulseekCodec.PIERCE_FIREWALL -> IncomingInit(null, DesktopSoulseekCodec.parsePierceFirewall(frame))
            DesktopSoulseekCodec.PEER_INIT -> DesktopSoulseekCodec.parsePeerInit(frame).let { IncomingInit(it.type, it.token) }
            else -> null
        }
    }.getOrNull()

    private suspend fun awaitSocket(reference: AtomicReference<Socket?>, timeout: Long): Socket? {
        val deadline = System.currentTimeMillis() + timeout
        while (System.currentTimeMillis() < deadline) {
            reference.get()?.let { return it }
            delay(100)
        }
        return reference.get()
    }

    private fun awaitTransferRequest(peer: Socket): TransferWait {
        peer.soTimeout = SOCKET_POLL_TIMEOUT_MS
        val input = peer.getInputStream()
        val deadline = System.currentTimeMillis() + QUEUE_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            val frame = try {
                DesktopSoulseekCodec.readFrame(input)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: EOFException) {
                return TransferWait(null, "Connection closed by uploader")
            }
            when (DesktopSoulseekCodec.peerCode(frame)) {
                DesktopSoulseekCodec.TRANSFER_REQUEST -> {
                    val request = runCatching { DesktopSoulseekCodec.parseTransferRequest(frame) }.getOrNull() ?: continue
                    if (request.direction == 1) return TransferWait(request, null)
                }
                DesktopSoulseekCodec.UPLOAD_DENIED -> {
                    val denied = runCatching { DesktopSoulseekCodec.parseUploadDenied(frame) }.getOrNull()
                    return TransferWait(null, "Uploader denied: ${denied?.reason?.ifBlank { "no reason" } ?: "no reason"}")
                }
                DesktopSoulseekCodec.UPLOAD_FAILED -> return TransferWait(null, "Uploader reported that upload failed")
                DesktopSoulseekCodec.PLACE_IN_QUEUE_RESPONSE -> {
                    val place = runCatching { DesktopSoulseekCodec.parsePlaceInQueue(frame) }.getOrDefault(-1)
                    return TransferWait(null, "Queued by uploader (position $place)")
                }
            }
        }
        return TransferWait(null, "Uploader did not start the transfer in time")
    }

    private fun receiveFile(socket: Socket, token: Int, total: Long, destination: File, onProgress: (Long, Long) -> Unit): Long {
        socket.soTimeout = TRANSFER_READ_TIMEOUT_MS
        val input = socket.getInputStream()
        if (runCatching { DesktopSoulseekCodec.readRawIntLe(input) }.getOrNull() != token) return 0L
        DesktopSoulseekCodec.writeRawLongLe(socket.getOutputStream(), 0L)
        var received = 0L
        destination.outputStream().buffered().use { output ->
            val buffer = ByteArray(64 * 1024)
            while (total <= 0L || received < total) {
                val request = if (total <= 0L) buffer.size else minOf(buffer.size.toLong(), total - received).toInt()
                val count = input.read(buffer, 0, request)
                if (count < 0) break
                if (count == 0) continue
                output.write(buffer, 0, count)
                received += count
                onProgress(received, total)
            }
        }
        return received
    }

    private fun connectAndLogin(username: String, password: String): ServerConnection {
        require(username.isNotBlank()) { "Enter your Soulseek username" }
        require(password.isNotEmpty()) { "Enter your Soulseek password" }
        val socket = Socket().apply {
            connect(InetSocketAddress(SERVER_HOST, SERVER_PORT), CONNECT_TIMEOUT_MS)
            soTimeout = LOGIN_TIMEOUT_MS
            tcpNoDelay = true
        }
        return try {
            DesktopSoulseekCodec.writeLogin(socket.getOutputStream(), username, password)
            var login: SoulseekLoginResult? = null
            while (login == null) {
                val frame = DesktopSoulseekCodec.readFrame(socket.getInputStream())
                if (DesktopSoulseekCodec.serverCode(frame) == DesktopSoulseekCodec.LOGIN) {
                    login = DesktopSoulseekCodec.parseLogin(frame).copy(username = username)
                }
            }
            socket.soTimeout = SOCKET_POLL_TIMEOUT_MS
            ServerConnection(socket, login)
        } catch (error: Throwable) {
            socket.close()
            throw error
        }
    }

    private fun connectToPeer(peer: DesktopSoulseekCodec.ConnectToPeer): Socket? = runCatching {
        Socket().apply {
            connect(InetSocketAddress(peer.address, peer.port), PEER_CONNECT_TIMEOUT_MS)
            soTimeout = PEER_READ_TIMEOUT_MS
            tcpNoDelay = true
        }
    }.getOrNull()

    private fun readPeerResponses(
        socket: Socket,
        token: Int,
        items: ConcurrentLinkedQueue<SoulseekSearchItem>,
        users: MutableSet<String>,
        limit: Int,
    ) {
        socket.soTimeout = PEER_READ_TIMEOUT_MS
        val input = socket.getInputStream()
        while (items.size < limit) {
            val frame = try {
                DesktopSoulseekCodec.readFrame(input)
            } catch (_: SocketTimeoutException) {
                break
            } catch (_: EOFException) {
                break
            }
            val response = runCatching { DesktopSoulseekCodec.parseSearchResponse(frame, token) }.getOrNull() ?: continue
            users += response.username
            response.items.forEach { if (items.size < limit) items += it }
        }
    }

    private data class ServerConnection(val socket: Socket, val login: SoulseekLoginResult) : AutoCloseable {
        override fun close() = socket.close()
    }
    private data class IncomingInit(val type: String?, val token: Int)
    private data class TransferWait(val request: DesktopSoulseekCodec.TransferRequest?, val reason: String?)

    private companion object {
        const val SERVER_HOST = "server.slsknet.org"
        const val SERVER_PORT = 2271
        const val PEER_CONNECTION_TYPE = "P"
        const val FILE_CONNECTION_TYPE = "F"
        const val CONNECT_TIMEOUT_MS = 8_000
        const val LOGIN_TIMEOUT_MS = 10_000
        const val PEER_CONNECT_TIMEOUT_MS = 3_000
        const val PEER_READ_TIMEOUT_MS = 2_000
        const val SOCKET_POLL_TIMEOUT_MS = 500
        const val SEARCH_WINDOW_MS = 15_000L
        const val TRANSFER_CONNECT_TIMEOUT_MS = 8_000
        const val TRANSFER_READ_TIMEOUT_MS = 30_000
        const val RESOLVE_WAIT_MS = 10_000L
        const val PEER_WAIT_MS = 15_000L
        const val QUEUE_WAIT_MS = 20_000L
        const val FILE_WAIT_MS = 30_000L
    }
}
