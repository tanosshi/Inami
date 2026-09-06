package com.tanos.inami.network.soulseek

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import com.tanos.inami.network.SoulseekClient
import com.tanos.inami.network.http.NetworkAccessPolicy
import kotlinx.coroutines.CoroutineDispatcher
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
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RealSoulseekClient @Inject constructor(
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val networkAccessPolicy: NetworkAccessPolicy,
) : SoulseekClient {

    override suspend fun login(username: String, password: String): SoulseekLoginResult =
        withContext(ioDispatcher) {
            connectAndLogin(username, password).use { connection ->
                connection.login.copy(username = username)
            }
        }

    override suspend fun demoSearch(
        username: String,
        password: String,
        query: String,
        limit: Int,
    ): SoulseekSearchResult = withContext(ioDispatcher) {
        require(query.isNotBlank()) { "Enter a Soulseek search query" }
        require(limit in 1..100) { "Search result limit must be between 1 and 100" }

        connectAndLogin(username, password).use { connection ->
            ServerSocket(0).use { listener ->
                listener.soTimeout = SOCKET_POLL_TIMEOUT_MS
                SoulseekCodec.writeSetListenPort(connection.socket.getOutputStream(), listener.localPort)
                val token = Random.nextInt(1, Int.MAX_VALUE)
                Log.i(TAG, "search start listenPort=${listener.localPort} limit=$limit")
                val items = ConcurrentLinkedQueue<SoulseekSearchItem>()
                val users = Collections.synchronizedSet(mutableSetOf<String>())

                coroutineScope {
                    val acceptJob = launch {
                        while (isActive && items.size < limit) {
                            try {
                                listener.accept().use { peer ->
                                    Log.i(TAG, "search inbound peer ${peer.inetAddress?.hostAddress}")
                                    runCatching { readPeerResponses(peer, token, items, users, limit) }
                                }
                            } catch (_: SocketTimeoutException) {
                            } catch (error: SocketException) {
                                if (isActive) Log.w(TAG, "search accept error: ${error.message}")
                            }
                        }
                    }
                    val serverJob = launch {
                        val input = connection.socket.getInputStream()
                        while (isActive && items.size < limit) {
                            val frame = try {
                                SoulseekCodec.readFrame(input)
                            } catch (_: SocketTimeoutException) {
                                continue
                            } catch (_: EOFException) {
                                break
                            }
                            if (SoulseekCodec.serverCode(frame) == SoulseekCodec.CONNECT_TO_PEER) {
                                val peer = runCatching { SoulseekCodec.parseConnectToPeer(frame) }.getOrNull()
                                if (peer?.type == PEER_CONNECTION_TYPE) {
                                    Log.i(TAG, "search indirect ConnectToPeer from=${peer.username}")
                                    launch {
                                        runCatching {
                                            connectToPeer(peer)?.use { socket ->
                                                SoulseekCodec.writePierceFirewall(
                                                    socket.getOutputStream(),
                                                    peer.token,
                                                )
                                                readPeerResponses(socket, token, items, users, limit)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    SoulseekCodec.writeFileSearch(connection.socket.getOutputStream(), token, query.trim())
                    val deadline = System.currentTimeMillis() + SEARCH_WINDOW_MS
                    while (items.size < limit && System.currentTimeMillis() < deadline) delay(100)
                    acceptJob.cancelAndJoin()
                    serverJob.cancelAndJoin()
                    listener.close()
                    connection.socket.close()
                }

                val result = SoulseekSearchResult(
                    items = items.distinctBy { "${it.username} ${it.fileName}" }.take(limit),
                    userCount = users.size,
                )
                Log.i(TAG, "search done respondingUsers=${users.size} items=${result.items.size}")
                result
            }
        }
    }

    override suspend fun download(
        username: String,
        password: String,
        item: SoulseekSearchItem,
        destFile: File,
        onProgress: (bytes: Long, total: Long) -> Unit,
    ): SoulseekDownloadResult = withContext(ioDispatcher) {
        require(item.username.isNotBlank()) { "Soulseek result is missing an uploader" }
        require(item.fileName.isNotBlank()) { "Soulseek result is missing a file name" }
        Log.i(TAG, "download start user=${item.username} file=${item.fileName} size=${item.sizeBytes}")

        var received = 0L
        var failure: String? = null
        connectAndLogin(username, password).use { connection ->
            ServerSocket(0).use { listener ->
                listener.soTimeout = SOCKET_POLL_TIMEOUT_MS
                val serverOut = connection.socket.getOutputStream()
                SoulseekCodec.writeSetListenPort(serverOut, listener.localPort)
                val transferToken = Random.nextInt(1, Int.MAX_VALUE)
                Log.i(TAG, "listening for Soulseek transfer on ${listener.localPort}")

                val address = resolvePeerAddress(connection, item.username)
                if (address == null) {
                    failure = "Could not resolve ${item.username} on Soulseek (offline or firewalled)"
                    Log.w(TAG, failure!!)
                    return@use
                }
                Log.i(TAG, "resolved ${item.username} -> ${address.address.hostAddress}:${address.port}")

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
                                } catch (error: SocketException) {
                                    if (isActive) throw error else break
                                }
                                incoming.soTimeout = TRANSFER_READ_TIMEOUT_MS
                                incoming.tcpNoDelay = true
                                val init = readPeerInit(incoming)
                                Log.i(TAG, "inbound connection init=$init")
                                when {
                                    init == null -> incoming.close()
                                    init.type == FILE_CONNECTION_TYPE ->
                                        if (!fileSocket.compareAndSet(null, incoming)) incoming.close()
                                    init.type == PEER_CONNECTION_TYPE ->
                                        if (!peerSocket.compareAndSet(null, incoming)) incoming.close()
                                    init.token == transferToken ->
                                        if (!peerSocket.compareAndSet(null, incoming)) incoming.close()
                                    else ->
                                        if (!fileSocket.compareAndSet(null, incoming)) incoming.close()
                                }
                            }
                        }

                        // When the uploader cannot reach this (firewalled/NAT) device, the server asks US
                        // to connect out; we must keep reading the server socket to receive that request.
                        val serverJob = launch {
                            val input = connection.socket.getInputStream()
                            while (isActive) {
                                val frame = try {
                                    SoulseekCodec.readFrame(input)
                                } catch (_: SocketTimeoutException) {
                                    continue
                                } catch (_: EOFException) {
                                    break
                                }
                                if (SoulseekCodec.serverCode(frame) != SoulseekCodec.CONNECT_TO_PEER) continue
                                val peerInfo = runCatching { SoulseekCodec.parseConnectToPeer(frame) }.getOrNull()
                                    ?: continue
                                Log.i(TAG, "server CONNECT_TO_PEER type=${peerInfo.type}")
                                launch {
                                    val out = connectToPeer(peerInfo) ?: return@launch
                                    runCatching { SoulseekCodec.writePierceFirewall(out.getOutputStream(), peerInfo.token) }
                                    out.soTimeout = TRANSFER_READ_TIMEOUT_MS
                                    out.tcpNoDelay = true
                                    val claimed = when (peerInfo.type) {
                                        PEER_CONNECTION_TYPE -> peerSocket.compareAndSet(null, out)
                                        else -> fileSocket.compareAndSet(null, out)
                                    }
                                    if (claimed) {
                                        Log.i(TAG, "outbound pierce connection established type=${peerInfo.type}")
                                    } else {
                                        out.close()
                                    }
                                }
                            }
                        }

                        var peer = openDirectPeer(address, username, transferToken)
                        if (peer == null) {
                            Log.i(TAG, "direct peer connect failed; requesting indirect ConnectToPeer")
                            SoulseekCodec.writeConnectToPeer(serverOut, transferToken, item.username, PEER_CONNECTION_TYPE)
                            peer = awaitSocket(peerSocket, PEER_WAIT_MS)
                        }
                        if (peer == null) {
                            failure = "Could not open a connection to ${item.username}"
                            Log.w(TAG, failure!!)
                        } else {
                            try {
                                Log.i(TAG, "peer connected; sending QueueUpload for ${item.fileName}")
                                SoulseekCodec.writeQueueUpload(peer.getOutputStream(), item.fileName)
                                val wait = awaitTransferRequest(peer)
                                val request = wait.request
                                if (request == null) {
                                    failure = wait.reason ?: "Upload was denied or timed out"
                                    Log.w(TAG, "transfer not granted: $failure")
                                } else {
                                    Log.i(TAG, "TransferRequest size=${request.filesize}; accepting")
                                    SoulseekCodec.writeTransferResponse(peer.getOutputStream(), request.token, allowed = true)
                                    val total = if (request.filesize > 0) request.filesize else item.sizeBytes
                                    val transfer = fileSocket.get() ?: awaitSocket(fileSocket, FILE_WAIT_MS)
                                    if (transfer == null) {
                                        failure = "No file connection (uploader could not reach this device)"
                                        Log.w(TAG, failure!!)
                                    } else {
                                        Log.i(TAG, "file connection ready; receiving up to $total bytes")
                                        received = receiveFile(transfer, request.token, total, destFile, onProgress)
                                        Log.i(TAG, "received $received bytes")
                                        if (received <= 0L) failure = "No bytes were received"
                                    }
                                }
                            } catch (error: Throwable) {
                                failure = error.message ?: "Soulseek transfer failed"
                                Log.w(TAG, "transfer error", error)
                            }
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
            runCatching { if (destFile.exists()) destFile.delete() }
            Log.w(TAG, "download failed: $failure")
            SoulseekDownloadResult(ok = false, localFile = null, receivedBytes = received, message = failure)
        } else {
            Log.i(TAG, "download ok: ${destFile.absolutePath} ($received bytes)")
            SoulseekDownloadResult(ok = true, localFile = destFile.absolutePath, receivedBytes = received, message = null)
        }
    }

    private fun resolvePeerAddress(
        connection: ServerConnection,
        peerUsername: String,
    ): SoulseekCodec.PeerAddress? {
        val serverOut = connection.socket.getOutputStream()
        val input = connection.socket.getInputStream()
        SoulseekCodec.writeGetPeerAddress(serverOut, peerUsername)
        val deadline = System.currentTimeMillis() + RESOLVE_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            val frame = try {
                SoulseekCodec.readFrame(input)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: EOFException) {
                return null
            }
            if (SoulseekCodec.serverCode(frame) == SoulseekCodec.GET_PEER_ADDRESS) {
                val parsed = runCatching { SoulseekCodec.parseGetPeerAddress(frame) }.getOrNull() ?: continue
                if (!parsed.username.equals(peerUsername, ignoreCase = true)) continue
                if (parsed.port <= 0 || parsed.address.isAnyLocalAddress) return null
                return parsed
            }
        }
        return null
    }

    private fun openDirectPeer(
        address: SoulseekCodec.PeerAddress,
        myUsername: String,
        token: Int,
    ): Socket? = runCatching {
        Socket().apply {
            connect(InetSocketAddress(address.address, address.port), TRANSFER_CONNECT_TIMEOUT_MS)
            soTimeout = TRANSFER_READ_TIMEOUT_MS
            tcpNoDelay = true
        }.also { SoulseekCodec.writePeerInit(it.getOutputStream(), myUsername, PEER_CONNECTION_TYPE, token) }
    }.getOrNull()

    private fun readPeerInit(socket: Socket): IncomingInit? = runCatching {
        socket.soTimeout = TRANSFER_READ_TIMEOUT_MS
        val frame = SoulseekCodec.readFrame(socket.getInputStream())
        when (SoulseekCodec.peerInitCode(frame)) {
            SoulseekCodec.PIERCE_FIREWALL ->
                IncomingInit(type = null, token = SoulseekCodec.parsePierceFirewall(frame))
            SoulseekCodec.PEER_INIT ->
                SoulseekCodec.parsePeerInit(frame).let { IncomingInit(type = it.type, token = it.token) }
            else -> null
        }
    }.getOrNull()

    private suspend fun awaitSocket(reference: AtomicReference<Socket?>, timeoutMs: Long): Socket? {
        val deadline = System.currentTimeMillis() + timeoutMs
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
                SoulseekCodec.readFrame(input)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: EOFException) {
                return TransferWait(null, "Connection closed by uploader")
            }
            when (SoulseekCodec.peerCode(frame)) {
                SoulseekCodec.TRANSFER_REQUEST -> {
                    val request = runCatching { SoulseekCodec.parseTransferRequest(frame) }.getOrNull() ?: continue
                    if (request.direction == 1) return TransferWait(request, null)
                }
                SoulseekCodec.UPLOAD_DENIED -> {
                    val denied = runCatching { SoulseekCodec.parseUploadDenied(frame) }.getOrNull()
                    return TransferWait(null, "Uploader denied: ${denied?.reason?.ifBlank { "no reason" } ?: "no reason"}")
                }
                SoulseekCodec.UPLOAD_FAILED -> return TransferWait(null, "Uploader reported the upload failed")
                SoulseekCodec.PLACE_IN_QUEUE_RESPONSE -> {
                    val place = runCatching { SoulseekCodec.parsePlaceInQueue(frame) }.getOrNull() ?: -1
                    return TransferWait(null, "Queued by uploader (position $place) — no free upload slot")
                }
            }
        }
        return TransferWait(null, "Uploader did not start the transfer in time")
    }

    private fun receiveFile(
        socket: Socket,
        uploadToken: Int,
        total: Long,
        destFile: File,
        onProgress: (bytes: Long, total: Long) -> Unit,
    ): Long {
        socket.soTimeout = TRANSFER_READ_TIMEOUT_MS
        val input = socket.getInputStream()
        val downloadToken = runCatching { SoulseekCodec.readRawIntLe(input) }.getOrNull() ?: return 0L
        if (downloadToken != uploadToken) {
            Log.w(TAG, "Soulseek file transfer token mismatch")
            return 0L
        }
        SoulseekCodec.writeRawLongLe(socket.getOutputStream(), 0L)
        var received = 0L
        destFile.outputStream().buffered().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (total <= 0L || received < total) {
                val toRead = if (total <= 0L) buffer.size else minOf(buffer.size.toLong(), total - received).toInt()
                val read = input.read(buffer, 0, toRead)
                if (read < 0) break
                if (read == 0) continue
                out.write(buffer, 0, read)
                received += read
                onProgress(received, total)
            }
            out.flush()
        }
        return received
    }

    private fun connectAndLogin(username: String, password: String): ServerConnection {
        networkAccessPolicy.requireOnline()
        require(username.isNotBlank()) { "Enter your Soulseek username" }
        require(password.isNotEmpty()) { "Enter your Soulseek password" }
        val socket = Socket().apply {
            connect(InetSocketAddress(SERVER_HOST, SERVER_PORT), CONNECT_TIMEOUT_MS)
            soTimeout = LOGIN_TIMEOUT_MS
            tcpNoDelay = true
        }
        return try {
            SoulseekCodec.writeLogin(socket.getOutputStream(), username, password)
            var login: SoulseekLoginResult? = null
            while (login == null) {
                val frame = SoulseekCodec.readFrame(socket.getInputStream())
                if (SoulseekCodec.serverCode(frame) == SoulseekCodec.LOGIN) {
                    login = SoulseekCodec.parseLogin(frame).copy(username = username)
                }
            }
            socket.soTimeout = SOCKET_POLL_TIMEOUT_MS
            ServerConnection(socket, login)
        } catch (error: Throwable) {
            socket.close()
            throw error
        }
    }

    private fun connectToPeer(peer: SoulseekCodec.ConnectToPeer): Socket? =
        runCatching {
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
                SoulseekCodec.readFrame(input)
            } catch (_: SocketTimeoutException) {
                break
            } catch (_: EOFException) {
                break
            }
            val parsed = runCatching { SoulseekCodec.parseSearchResponse(frame, token) }
            val response = parsed.getOrNull()
            if (response == null) {
                if (parsed.isFailure) {
                    Log.w(TAG, "search parse error (frame=${frame.size}B): ${parsed.exceptionOrNull()?.message}")
                }
                continue
            }
            users += response.username
            response.items.forEach { item ->
                if (items.size < limit) items += item
            }
            Log.i(TAG, "search response user=${response.username} files=${response.items.size}")
        }
    }

    private data class ServerConnection(
        val socket: Socket,
        val login: SoulseekLoginResult,
    ) : AutoCloseable {
        override fun close() = socket.close()
    }

    private data class IncomingInit(
        val type: String?,
        val token: Int,
    )

    private data class TransferWait(
        val request: SoulseekCodec.TransferRequest?,
        val reason: String?,
    )

    private companion object {
        const val TAG = "Soulseek"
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
