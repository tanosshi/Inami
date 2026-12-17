@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.tanos.inami.provider.soulseek.network.soulseek

import android.util.Log
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import com.tanos.inami.provider.soulseek.network.SoulseekClient
import com.tanos.inami.network.http.NetworkAccessPolicy
import com.tanos.inami.provider.soulseek.share.SoulseekSharePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.EOFException
import java.io.File
import java.io.DataInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.io.IOException
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Singleton
internal class RealSoulseekClient @Inject constructor(
    @Dispatcher(InamiDispatcher.IO) ioDispatcher: CoroutineDispatcher,
    private val networkAccessPolicy: NetworkAccessPolicy,
    private val sharePolicy: SoulseekSharePolicy,
    private val networkState: SoulseekNetworkState,
) : SoulseekClient {

    private val socketDispatcher = ioDispatcher.limitedParallelism(SOCKET_PARALLELISM)
    private val scope = CoroutineScope(SupervisorJob() + socketDispatcher)
    private val sessionMutex = Mutex()
    private var session: SoulseekSession? = null
    private val idleClose = AtomicReference<Job?>(null)

    override suspend fun login(username: String, password: String): SoulseekLoginResult =
        withContext(socketDispatcher) {
            withSession(username, password) { it.login.copy(username = username) }
        }

    override suspend fun warmUp(username: String, password: String) = withContext(socketDispatcher) {
        val responsive = withSession(username, password) { it.isResponsive() }
        if (!responsive) withSession(username, password) { }
    }

    override suspend fun disconnect() {
        sessionMutex.withLock {
            idleClose.getAndSet(null)?.cancel()
            session?.close()
            session = null
        }
    }

    override suspend fun stayOnline(username: String, password: String, onOnline: () -> Unit): Unit =
        withContext(socketDispatcher) {
            throw withSession(username, password) { session ->
                onOnline()
                session.closed.await()
            }
        }

    override fun announceShares() {
        val open = session?.takeIf { it.isOpen } ?: return
        scope.launch { runCatching { open.announceShares() } }
    }

    override suspend fun sendPrivateMessage(username: String, password: String, peer: String, text: String) =
        serverCall(username, password) { SoulseekCodec.writeMessageUser(it, peer, text) }

    override suspend fun joinRoom(username: String, password: String, room: String) =
        serverCall(username, password) { SoulseekCodec.writeJoinRoom(it, room) }

    override suspend fun leaveRoom(username: String, password: String, room: String) =
        serverCall(username, password) { SoulseekCodec.writeLeaveRoom(it, room) }

    override suspend fun sayInRoom(username: String, password: String, room: String, text: String) =
        serverCall(username, password) { SoulseekCodec.writeSayChatroom(it, room, text) }

    override suspend fun requestRoomList(username: String, password: String) =
        serverCall(username, password) { SoulseekCodec.writeRoomList(it) }

    override suspend fun watchUser(username: String, password: String, peer: String) =
        serverCall(username, password) { SoulseekCodec.writeWatchUser(it, peer) }

    private suspend fun serverCall(username: String, password: String, write: (java.io.OutputStream) -> Unit) =
        withContext(socketDispatcher) { withSession(username, password) { it.send(write) } }

    override fun wishlistSearch(username: String, password: String, query: String, limit: Int): Flow<SoulseekSearchResult> =
        channelFlow {
            withSession(username, password) { session ->
                val search = session.startWishlistSearch(query.trim(), limit)
                val started = TimeSource.Monotonic.markNow()
                var sent = -1
                try {
                    while (!search.isFull) {
                        val remaining = SEARCH_WINDOW - started.elapsedNow()
                        if (!remaining.isPositive()) break
                        withTimeoutOrNull(remaining) { search.awaitUpdate() } ?: break
                        search.failure?.let { if (sent <= 0) throw it else return@withSession }
                        val snapshot = search.snapshot()
                        if (snapshot.items.size != sent) {
                            send(snapshot)
                            sent = snapshot.items.size
                        }
                    }
                    search.snapshot().takeIf { it.items.size != sent }?.let { send(it) }
                } finally {
                    session.endSearch(search)
                }
            }
        }.flowOn(socketDispatcher)

    override fun search(
        username: String,
        password: String,
        query: String,
        limit: Int,
    ): Flow<SoulseekSearchResult> = channelFlow {
        val trimmed = query.trim()
        require(trimmed.isNotBlank()) { "Enter a Soulseek search query" }
        require(limit in 1..100) { "Search result limit must be between 1 and 100" }
        var attempt = 1
        while (true) {
            try {
                withSession(username, password) { session -> runSearch(session, trimmed, limit) }
                break
            } catch (error: SoulseekSessionException) {
                if (!error.retryable || attempt >= SEARCH_ATTEMPTS) throw error
                Log.w(TAG, "search retry on fresh session: ${error.message}")
                attempt++
            }
        }
    }.flowOn(socketDispatcher)

    private suspend fun ProducerScope<SoulseekSearchResult>.runSearch(
        session: SoulseekSession,
        query: String,
        limit: Int,
    ) {
        val started = TimeSource.Monotonic.markNow()
        val search = session.startSearch(query, limit)
        Log.i(TAG, "search start token=${search.token} query=\"$query\" limit=$limit")
        val watchdog = launch { session.verifyAlive() }
        val prefetched = HashSet<String>()
        var sentCount = -1
        try {
            while (!search.isFull) {
                val remaining = SEARCH_WINDOW - started.elapsedNow()
                if (!remaining.isPositive()) break
                withTimeoutOrNull(remaining) { search.awaitUpdate() } ?: break
                val failure = search.failure
                if (failure != null) {
                    if (sentCount <= 0) throw failure
                    break
                }
                val snapshot = search.snapshot()
                if (snapshot.items.size != sentCount) {
                    send(snapshot)
                    sentCount = snapshot.items.size
                    prefetchPeers(session, snapshot, prefetched)
                }
                delay(EMIT_INTERVAL)
            }
            search.failure?.let { if (sentCount <= 0) throw it }
            val final = search.snapshot()
            if (final.items.size != sentCount) {
                send(final)
                prefetchPeers(session, final, prefetched)
            }
            Log.i(
                TAG,
                "search done token=${search.token} users=${final.userCount} items=${final.items.size} " +
                    "elapsed=${started.elapsedNow().inWholeMilliseconds}ms ${session.peerStats()}",
            )
        } finally {
            watchdog.cancel()
            session.endSearch(search)
        }
    }

    private fun prefetchPeers(session: SoulseekSession, result: SoulseekSearchResult, prefetched: MutableSet<String>) {
        val room = PREFETCH_PEERS - prefetched.size
        if (room <= 0) return
        val fresh = result.items
            .sortedByDescending { it.freeUploadSlot }
            .asSequence()
            .map { it.username }
            .filter { it.isNotBlank() && it !in prefetched }
            .distinct()
            .take(room)
            .toList()
        if (fresh.isEmpty()) return
        prefetched += fresh
        session.prefetchAddresses(fresh)
    }

    override suspend fun demoSearch(
        username: String,
        password: String,
        query: String,
        limit: Int,
    ): SoulseekSearchResult = search(username, password, query, limit).last()

    override suspend fun download(
        username: String,
        password: String,
        item: SoulseekSearchItem,
        destFile: File,
        offset: Long,
        keepPartial: Boolean,
        waitInQueue: Boolean,
        onProgress: (bytes: Long, total: Long) -> Unit,
    ): SoulseekDownloadResult = withContext(socketDispatcher) {
        require(item.username.isNotBlank()) { "Soulseek result is missing an uploader" }
        require(item.fileName.isNotBlank()) { "Soulseek result is missing a file name" }
        require(offset >= 0L && (offset == 0L || destFile.length() >= offset)) { "Resume offset is past the received data" }
        Log.i(TAG, "download start user=${item.username} file=${item.fileName} size=${item.sizeBytes} offset=$offset")

        var received = offset
        val report = { bytes: Long, total: Long ->
            received = bytes
            onProgress(bytes, total)
        }
        val failure = withSession(username, password) { session ->
            try {
                received = session.withDownloadRoute(item.username) { route ->
                    transfer(session, route, username, item, destFile, offset, waitInQueue, report)
                }
                null
            } catch (error: CancellationException) {
                if (!keepPartial) runCatching { if (destFile.exists()) destFile.delete() }
                throw error
            } catch (error: Exception) {
                error.message ?: "Soulseek transfer failed"
            }
        }

        if (failure != null) {
            if (!keepPartial) runCatching { if (destFile.exists()) destFile.delete() }
            Log.w(TAG, "download failed: $failure")
            SoulseekDownloadResult(ok = false, localFile = null, receivedBytes = received, message = failure)
        } else {
            Log.i(TAG, "download ok: ${destFile.absolutePath} ($received bytes)")
            SoulseekDownloadResult(ok = true, localFile = destFile.absolutePath, receivedBytes = received, message = null)
        }
    }

    private suspend fun transfer(
        session: SoulseekSession,
        route: DownloadRoute,
        myUsername: String,
        item: SoulseekSearchItem,
        destFile: File,
        offset: Long,
        waitInQueue: Boolean,
        onProgress: (bytes: Long, total: Long) -> Unit,
    ): Long {
        // Direct and indirect routes race: behind NAT the uploader's connect-back is often the only one that
        // works, and asking for it only after the direct attempt timed out cost seconds on every such peer.
        session.send {
            SoulseekCodec.writeConnectToPeer(it, route.transferToken, item.username, SoulseekCodec.PEER_CONNECTION)
        }
        val direct = scope.launch {
            try {
                connectDirect(session, route, myUsername, item.username)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.i(TAG, "direct route to ${item.username} unavailable: ${error.message}")
            }
        }
        val peer = try {
            withTimeoutOrNull(PEER_WAIT_MS) { route.peer.await() }
        } finally {
            direct.cancel()
        } ?: throw SoulseekTransferException("Could not open a connection to ${item.username}")

        Log.i(TAG, "peer connected; sending QueueUpload for ${item.fileName}")
        route.expectedFile = item.fileName
        val (request, answerOn) = route.sockets.blocking {
            peer.soTimeout = SOCKET_POLL_TIMEOUT_MS
            SoulseekCodec.writeQueueUpload(peer.getOutputStream(), item.fileName)
            awaitTransferRequest(peer, route, item.fileName, waitInQueue)
        }
        Log.i(TAG, "TransferRequest size=${request.filesize}; accepting")
        route.sockets.blocking {
            SoulseekCodec.writeTransferResponse(answerOn.getOutputStream(), request.token, allowed = true)
        }

        val total = if (request.filesize > 0) request.filesize else item.sizeBytes
        val fileSocket = withTimeoutOrNull(FILE_WAIT_MS) { route.file.await() }
            ?: throw SoulseekTransferException("No file connection (uploader could not reach this device)")
        Log.i(TAG, "file connection ready; receiving up to $total bytes")

        val received = route.sockets.blocking {
            receiveFile(fileSocket, request.token, total, destFile, offset, onProgress)
        }
        Log.i(TAG, "received ${received - offset} bytes from offset $offset")
        if (received <= offset) throw SoulseekTransferException("No bytes were received")
        if (total > 0L && received < total) {
            throw SoulseekTransferException("Transfer interrupted after $received of $total bytes")
        }
        return received
    }

    private suspend fun connectDirect(
        session: SoulseekSession,
        route: DownloadRoute,
        myUsername: String,
        peerUsername: String,
    ) {
        val address = session.resolvePeerAddress(peerUsername) ?: return
        if (!address.isReachable) {
            if (address.address.isAnyLocalAddress) {
                route.peer.completeExceptionally(SoulseekTransferException("$peerUsername is offline"))
            }
            return
        }
        Log.i(TAG, "resolved $peerUsername -> ${address.address.hostAddress}:${address.port}")
        openDirectPeer(route, address, myUsername)?.let(route::offerPeer)
    }

    private fun openDirectPeer(
        route: DownloadRoute,
        address: SoulseekCodec.PeerAddress,
        myUsername: String,
    ): Socket? {
        val socket = route.sockets.open()
        return try {
            socket.connectTo(address.address, address.port, TRANSFER_CONNECT_TIMEOUT_MS)
            socket.soTimeout = TRANSFER_READ_TIMEOUT_MS
            SoulseekCodec.writePeerInit(
                socket.getOutputStream(),
                myUsername,
                SoulseekCodec.PEER_CONNECTION,
                route.transferToken,
            )
            socket
        } catch (_: IOException) {
            route.sockets.release(socket)
            null
        }
    }

    private fun awaitTransferRequest(
        peer: Socket,
        route: DownloadRoute,
        fileName: String,
        waitInQueue: Boolean,
    ): Pair<SoulseekCodec.TransferRequest, Socket> {
        val input = peer.getInputStream()
        val started = System.currentTimeMillis()
        var deadline = started + QUEUE_WAIT_MS
        var lastPlace = Int.MAX_VALUE
        var lastAsk = started
        while (System.currentTimeMillis() < deadline) {
            if (route.lateOffer.isCompleted) {
                val offer = route.lateOffer.getCompleted()
                return offer.request to offer.socket
            }
            if (waitInQueue && lastPlace != Int.MAX_VALUE && System.currentTimeMillis() - lastAsk > PLACE_ASK_MS) {
                lastAsk = System.currentTimeMillis()
                runCatching { SoulseekCodec.writePlaceInQueueRequest(peer.getOutputStream(), fileName) }
            }
            val frame = try {
                SoulseekCodec.readFrame(input)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: EOFException) {
                if (waitInQueue && lastPlace != Int.MAX_VALUE) return awaitLateOffer(route, deadline)
                throw SoulseekTransferException("Connection closed by uploader")
            }
            when (SoulseekCodec.peerCode(frame)) {
                SoulseekCodec.TRANSFER_REQUEST -> {
                    val request = runCatching { SoulseekCodec.parseTransferRequest(frame) }.getOrNull() ?: continue
                    if (request.direction == 1) return request to peer
                }
                SoulseekCodec.UPLOAD_DENIED -> {
                    val reason = runCatching { SoulseekCodec.parseUploadDenied(frame) }.getOrNull()?.reason.orEmpty()
                    throw SoulseekTransferException(denialMessage(reason))
                }
                SoulseekCodec.UPLOAD_FAILED ->
                    throw SoulseekTransferException("Their file couldn't be read")
                SoulseekCodec.PLACE_IN_QUEUE_RESPONSE -> {
                    val place = runCatching { SoulseekCodec.parsePlaceInQueue(frame) }.getOrNull() ?: -1
                    if (place in 0..NEXT_IN_QUEUE) continue
                    if (!waitInQueue) throw SoulseekTransferException("Waiting in their queue (place $place)")
                    if (place < lastPlace) {
                        lastPlace = place
                        deadline = minOf(System.currentTimeMillis() + QUEUE_STALL_MS, started + QUEUE_MAX_MS)
                        Log.i(TAG, "queued at place $place; waiting while it moves")
                    }
                }
            }
        }
        throw SoulseekTransferException(
            if (lastPlace != Int.MAX_VALUE) "Their queue stopped moving (place $lastPlace)" else "Uploader did not start the transfer in time",
        )
    }

    private fun awaitLateOffer(route: DownloadRoute, deadline: Long): Pair<SoulseekCodec.TransferRequest, Socket> {
        while (System.currentTimeMillis() < deadline) {
            if (route.lateOffer.isCompleted) {
                val offer = route.lateOffer.getCompleted()
                return offer.request to offer.socket
            }
            Thread.sleep(SOCKET_POLL_TIMEOUT_MS.toLong())
        }
        throw SoulseekTransferException("Their queue stopped moving")
    }

    private fun denialMessage(reason: String): String = when {
        reason.equals("Banned", true) -> "This uploader blocks your account"
        reason.startsWith("File not shared", true) -> "This file is no longer shared"
        reason.equals("Queued", true) -> "Waiting in their queue"
        reason.startsWith("Too many", true) -> "Their limit is reached"
        reason.startsWith("File read error", true) -> "Their file couldn't be read"
        reason.startsWith("Pending shutdown", true) -> "The uploader is going offline"
        reason.isBlank() -> "The uploader declined"
        else -> "The uploader declined: $reason"
    }

    private fun receiveFile(
        socket: Socket,
        uploadToken: Int,
        total: Long,
        destFile: File,
        offset: Long,
        onProgress: (bytes: Long, total: Long) -> Unit,
    ): Long {
        socket.soTimeout = TRANSFER_READ_TIMEOUT_MS
        val input = socket.getInputStream()
        val downloadToken = runCatching { SoulseekCodec.readRawIntLe(input) }
            .onFailure { Log.w(TAG, "file transfer init not received", it) }
            .getOrNull() ?: return offset
        if (downloadToken != uploadToken) {
            Log.w(TAG, "Soulseek file transfer token mismatch")
            return offset
        }
        val start = (offset - RESUME_OVERLAP_BYTES).coerceAtLeast(0L)
        SoulseekCodec.writeRawLongLe(socket.getOutputStream(), start)
        if (offset > 0L) {
            verifyOverlap(input, destFile, start, offset)
            RandomAccessFile(destFile, "rw").use { it.setLength(offset) }
        }
        var received = offset
        FileOutputStream(destFile, offset > 0L).use { out ->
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
        }
        return received
    }

    /**
     * Files of equal size from different uploaders can still hold different bytes (another rip, other tags), so a
     * resume asks again for some bytes before [offset] and continues only if they match the ones already kept.
     */
    private fun verifyOverlap(input: InputStream, destFile: File, start: Long, offset: Long) {
        val expected = ByteArray((offset - start).toInt())
        RandomAccessFile(destFile, "r").use { file ->
            file.seek(start)
            file.readFully(expected)
        }
        val actual = ByteArray(expected.size)
        DataInputStream(input).readFully(actual)
        if (!actual.contentEquals(expected)) {
            throw SoulseekTransferException("This uploader's copy differs from the part already received")
        }
    }

    private suspend fun <T> withSession(
        username: String,
        password: String,
        block: suspend (SoulseekSession) -> T,
    ): T {
        val active = acquireSession(username, password)
        try {
            return block(active)
        } finally {
            releaseSession(active)
        }
    }

    /** Must run on [socketDispatcher]: opening a session blocks on the login handshake. */
    private suspend fun acquireSession(username: String, password: String): SoulseekSession =
        sessionMutex.withLock {
            idleClose.getAndSet(null)?.cancel()
            session?.takeIf { it.isOpen && it.matches(username, password) }?.let { reused ->
                reused.retain()
                return@withLock reused
            }
            session?.close()
            session = null
            networkAccessPolicy.requireOnline()
            require(username.isNotBlank()) { "Enter your Soulseek username" }
            require(password.isNotEmpty()) { "Enter your Soulseek password" }
            SoulseekSession.open(username, password, scope, sharePolicy, networkState).also { opened ->
                opened.retain()
                session = opened
            }
        }

    private fun releaseSession(released: SoulseekSession) {
        if (released.release() > 0) return
        val closer = scope.launch {
            delay(IDLE_CLOSE)
            sessionMutex.withLock {
                if (session === released && released.activeUsers == 0) {
                    released.close()
                    session = null
                    Log.i(TAG, "session closed after idle")
                }
            }
        }
        idleClose.getAndSet(closer)?.cancel()
    }

    private class SoulseekTransferException(message: String) : IOException(message)

    private companion object {
        const val TAG = "Soulseek"
        const val SOCKET_PARALLELISM = 96
        const val SOCKET_POLL_TIMEOUT_MS = 500
        const val TRANSFER_CONNECT_TIMEOUT_MS = 8_000
        const val TRANSFER_READ_TIMEOUT_MS = 30_000
        const val PEER_WAIT_MS = 15_000L
        const val QUEUE_WAIT_MS = 20_000L
        const val QUEUE_STALL_MS = 90_000L
        const val QUEUE_MAX_MS = 15 * 60_000L
        const val PLACE_ASK_MS = 30_000L
        const val PREFETCH_PEERS = 24
        const val RESUME_OVERLAP_BYTES = 64 * 1024L
        const val NEXT_IN_QUEUE = 1
        const val FILE_WAIT_MS = 30_000L
        const val SEARCH_ATTEMPTS = 2
        val SEARCH_WINDOW = 12.seconds
        val EMIT_INTERVAL = 400.milliseconds
        val IDLE_CLOSE = 300.seconds
    }
}
