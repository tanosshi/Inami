package com.tanos.inami.provider.soulseek.network.soulseek

import android.util.Log
import com.tanos.inami.provider.soulseek.share.RepeatRequestLimiter
import com.tanos.inami.provider.soulseek.share.SoulseekSharePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

internal class SoulseekPeerHub(
    private val session: SoulseekSession,
    private val policy: SoulseekSharePolicy,
    private val state: SoulseekNetworkState,
    private val scope: CoroutineScope,
) {
    private val connections = ConcurrentHashMap<String, PeerConnection>()
    private val pendingPierces = ConcurrentHashMap<Int, CompletableDeferred<Socket>>()
    private val pendingTransfers = ConcurrentHashMap<Int, CompletableDeferred<SoulseekCodec.TransferResponse>>()
    private val searchWorkers = Semaphore(MAX_SEARCH_ANSWERS)
    private val connectBackSlots = Semaphore(MAX_CONNECT_BACKS)
    private val queue = ArrayList<QueuedUpload>()
    private val queueLock = Any()
    private val repeats = RepeatRequestLimiter()
    private val queueSignal = Channel<Unit>(Channel.CONFLATED)
    private val activePeers: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val dailyBytes = DailyBytes()
    private val servedPeers: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val uploadIds = AtomicLong(0)
    private val hasParent = AtomicBoolean(false)
    private var parentJob: Job? = null

    fun start() {
        scope.launch { runQueue() }
    }

    fun close() {
        connections.values.forEach { it.close() }
        connections.clear()
        pendingPierces.values.forEach { it.cancel() }
        pendingTransfers.values.forEach { it.cancel() }
        parentJob?.cancel()
        state.sessionEnded()
    }

    fun claimPierce(token: Int, socket: Socket): Boolean = pendingPierces.remove(token)?.complete(socket) == true

    fun adopt(socket: Socket, username: String) {
        val connection = PeerConnection(username, socket)
        connections.put(username.lowercase(), connection)?.takeIf { it !== connection }?.close()
        if (connections.size > MAX_CONNECTIONS) evictIdle()
        scope.launch { read(connection) }
    }

    fun connectBack(request: SoulseekCodec.ConnectToPeer) {
        if (!connectBackSlots.tryAcquire()) return
        scope.launch {
            val socket = Socket()
            try {
                socket.connectTo(request.address, request.port, CONNECT_TIMEOUT_MS)
                SoulseekCodec.writePierceFirewall(socket.getOutputStream(), request.token)
                adopt(socket, request.username)
            } catch (error: IOException) {
                socket.closeQuietly()
                runCatching { session.send { SoulseekCodec.writeCantConnectToPeer(it, request.token, request.username) } }
            } finally {
                connectBackSlots.release()
            }
        }
    }

    private suspend fun connectionTo(username: String): PeerConnection? {
        connections[username.lowercase()]?.takeIf { it.isOpen }?.let { return it }
        val socket = openSocket(username, SoulseekCodec.PEER_CONNECTION) ?: return null
        return PeerConnection(username, socket).also { connection ->
            connections.put(username.lowercase(), connection)?.close()
            scope.launch { read(connection) }
        }
    }

    /** Direct and indirect routes race, as for downloads: behind NAT the connect-back is often the only one. */
    private suspend fun openSocket(username: String, type: String): Socket? {
        val token = Random.nextInt(1, Int.MAX_VALUE)
        val pierce = CompletableDeferred<Socket>()
        pendingPierces[token] = pierce
        try {
            session.send { SoulseekCodec.writeConnectToPeer(it, token, username, type) }
            val direct = scope.launch {
                val address = session.resolvePeerAddress(username)?.takeIf { it.isReachable } ?: return@launch
                val socket = Socket()
                try {
                    socket.connectTo(address.address, address.port, CONNECT_TIMEOUT_MS)
                    SoulseekCodec.writePeerInit(socket.getOutputStream(), session.username, type, 0)
                    if (!pierce.complete(socket)) socket.closeQuietly()
                } catch (_: IOException) {
                    socket.closeQuietly()
                }
            }
            val socket = withTimeoutOrNull(OPEN_WAIT_MS) { pierce.await() }
            direct.cancel()
            return socket
        } catch (_: SoulseekSessionException) {
            return null
        } finally {
            pendingPierces.remove(token)
        }
    }

    private fun evictIdle() {
        connections.values.sortedBy { it.lastActivity }.take(connections.size - MAX_CONNECTIONS).forEach { stale ->
            connections.remove(stale.username.lowercase(), stale)
            stale.close()
        }
    }

    private fun read(connection: PeerConnection) {
        val input = runCatching { connection.socket.getInputStream() }.getOrNull() ?: return connection.close()
        try {
            connection.socket.soTimeout = IDLE_TIMEOUT_MS
            while (connection.isOpen) {
                val frame = SoulseekCodec.readFrame(input)
                connection.touch()
                runCatching { dispatch(connection, frame) }
                    .onFailure { Log.w(TAG, "peer ${connection.username} message failed: ${it.message}") }
            }
        } catch (_: SocketTimeoutException) {
        } catch (_: EOFException) {
        } catch (_: IOException) {
        } catch (_: IllegalArgumentException) {
        } finally {
            connection.close()
            connections.remove(connection.username.lowercase(), connection)
        }
    }

    private fun dispatch(connection: PeerConnection, frame: ByteArray) {
        val username = connection.username
        when (SoulseekCodec.peerCode(frame)) {
            SoulseekCodec.PEER_SEARCH_RESPONSE -> session.onSearchFrame(frame)
            SoulseekCodec.SHARED_FILE_LIST_REQUEST -> {
                val list = policy.activeSnapshot()?.takeUnless { policy.isBlocked(username) }?.compressedFileList ?: EMPTY_LIST
                connection.send { SoulseekCodec.writeCompressedPeerMessage(it, SoulseekCodec.SHARED_FILE_LIST_RESPONSE, list) }
                state.updateStats { it.copy(browses = it.browses + 1) }
                Log.i(TAG, "served browse to $username (${list.size} B)")
            }
            SoulseekCodec.USER_INFO_REQUEST -> connection.send {
                SoulseekCodec.writeUserInfoResponse(
                    it,
                    description = policy.description(),
                    picture = null,
                    uploadSlots = policy.configuredSlots,
                    queuedUploads = synchronized(queueLock) { queue.size },
                    slotFree = activePeers.size < policy.uploadSlots,
                )
            }
            SoulseekCodec.FOLDER_CONTENTS_REQUEST -> {
                val (token, folder) = SoulseekCodec.parseFolderContentsRequest(frame)
                val folders = policy.activeSnapshot()?.takeUnless { policy.isBlocked(username) }?.folder(folder).orEmpty()
                connection.send { SoulseekCodec.writeFolderContentsResponse(it, token, folder, folders) }
            }
            SoulseekCodec.QUEUE_UPLOAD -> enqueue(connection, SoulseekCodec.parseFilePath(frame))
            SoulseekCodec.PLACE_IN_QUEUE_REQUEST -> {
                val path = SoulseekCodec.parseFilePath(frame)
                val place = placeOf(username, path)
                if (place != null) connection.send { SoulseekCodec.writePlaceInQueue(it, path, place) }
            }
            SoulseekCodec.TRANSFER_REQUEST -> {
                val request = SoulseekCodec.parseTransferRequest(frame)
                if (request.direction != 1 || !session.offerLateTransfer(username, request, connection.socket)) {
                    connection.send { SoulseekCodec.writeTransferDenied(it, request.token, "Cancelled") }
                }
            }
            SoulseekCodec.TRANSFER_RESPONSE -> {
                val response = SoulseekCodec.parseTransferResponse(frame)
                pendingTransfers.remove(response.token)?.complete(response)
            }
        }
    }

    private fun enqueue(connection: PeerConnection, path: String) {
        val peer = connection.username
        val entry = policy.activeSnapshot()?.find(path)
        val denial = when {
            policy.isBlocked(peer) || policy.isBot(peer) -> "Banned"
            entry == null -> "File not shared."
            dailyBytes.of(peer) + entry.size > DAILY_BYTES_PER_PEER -> "Too many megabytes"
            else -> null
        }
        if (denial != null) {
            if (denial == "Banned" && !policy.isBlocked(peer)) Log.i(TAG, "turned away $peer: name looks like a bot")
            connection.send { SoulseekCodec.writeUploadDenied(it, path, denial) }
            return
        }
        val place = synchronized(queueLock) {
            if (queue.any { it.peer.equals(peer, true) && it.path.equals(path, true) }) return@synchronized placeOf(peer, path)
            if (queue.count { it.peer.equals(peer, true) } >= MAX_QUEUED_PER_PEER) return@synchronized -1
            if (policy.limitsRepeats && !repeats.allow(peer, entry!!.virtualPath)) return@synchronized -2
            val upload = QueuedUpload(uploadIds.incrementAndGet(), peer, entry!!.virtualPath, entry.size, state.isPrivileged(peer))
            queue += upload
            state.updateUploads { it + SoulseekUpload(upload.id, peer, upload.path, upload.size) }
            placeOf(peer, path)
        }
        if (place == -1 || place == -2) {
            if (place == -2) Log.i(TAG, "turned away $peer: same file asked for too often")
            connection.send { SoulseekCodec.writeUploadDenied(it, path, "Too many files") }
            return
        }
        queueSignal.trySend(Unit)
        if (place != null && place > 0) connection.send { SoulseekCodec.writePlaceInQueue(it, path, place) }
    }

    private fun ordered(): List<QueuedUpload> = queue.sortedWith(compareByDescending<QueuedUpload> { it.privileged }.thenBy { it.id })

    private fun placeOf(peer: String, path: String): Int? = synchronized(queueLock) {
        val index = ordered().indexOfFirst { it.peer.equals(peer, true) && it.path.equals(path, true) }
        if (index < 0) null else index + 1
    }

    private suspend fun runQueue() {
        while (scope.isActive) {
            withTimeoutOrNull(QUEUE_TICK_MS) { queueSignal.receive() }
            while (true) {
                val next = synchronized(queueLock) {
                    if (activePeers.size >= policy.uploadSlots) return@synchronized null
                    ordered().firstOrNull { it.peer.lowercase() !in activePeers }?.also { picked ->
                        queue.remove(picked)
                        activePeers += picked.peer.lowercase()
                    }
                } ?: break
                scope.launch {
                    try {
                        upload(next)
                    } finally {
                        activePeers -= next.peer.lowercase()
                        queueSignal.trySend(Unit)
                    }
                }
            }
        }
    }

    private suspend fun upload(item: QueuedUpload) {
        val entry = policy.activeSnapshot()?.find(item.path)
        setPhase(item.id, UploadPhase.CONNECTING)
        var connection: PeerConnection? = null
        try {
            if (entry == null || policy.currentSize(entry) != entry.size) {
                connectionTo(item.peer)?.send { SoulseekCodec.writeUploadFailed(it, item.path) }
                return finish(item, UploadPhase.FAILED)
            }
            connection = connectionTo(item.peer) ?: return finish(item, UploadPhase.FAILED)
            val token = Random.nextInt(1, Int.MAX_VALUE)
            val response = CompletableDeferred<SoulseekCodec.TransferResponse>()
            pendingTransfers[token] = response
            connection.send { SoulseekCodec.writeUploadTransferRequest(it, token, entry.virtualPath, entry.size) }
            val answer = withTimeoutOrNull(RESPONSE_WAIT_MS) { response.await() }
            pendingTransfers.remove(token)
            if (answer?.allowed != true) return finish(item, UploadPhase.FAILED)

            val fileSocket = openSocket(item.peer, SoulseekCodec.FILE_CONNECTION) ?: return finish(item, UploadPhase.FAILED)
            val started = System.nanoTime()
            val sent = try {
                fileSocket.soTimeout = FILE_TIMEOUT_MS
                SoulseekCodec.writeRawIntLe(fileSocket.getOutputStream(), token)
                val offset = SoulseekCodec.readRawLongLe(fileSocket.getInputStream())
                if (offset !in 0..entry.size) throw IOException("Offset past the end of the file")
                setPhase(item.id, UploadPhase.SENDING, offset)
                stream(item, entry, offset, fileSocket.getOutputStream())
            } finally {
                fileSocket.closeQuietly()
            }
            val seconds = ((System.nanoTime() - started) / 1_000_000_000.0).coerceAtLeast(0.001)
            runCatching { session.send { SoulseekCodec.writeSendUploadSpeed(it, (sent / seconds).toInt()) } }
            dailyBytes.add(item.peer, sent)
            val firstTime = servedPeers.add(item.peer.lowercase())
            state.updateStats {
                it.copy(
                    uploadedFiles = it.uploadedFiles + 1,
                    uploadedBytes = it.uploadedBytes + sent,
                    peersServed = it.peersServed + if (firstTime) 1 else 0,
                )
            }
            finish(item, UploadPhase.DONE)
            Log.i(TAG, "upload done peer=${item.peer} bytes=$sent")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.i(TAG, "upload to ${item.peer} failed: ${error.message}")
            connection?.send { SoulseekCodec.writeUploadFailed(it, item.path) }
            finish(item, UploadPhase.FAILED)
        }
    }

    private suspend fun stream(item: QueuedUpload, entry: com.tanos.inami.provider.soulseek.share.ShareEntry, offset: Long, output: OutputStream): Long {
        val limit = policy.speedLimitBytes
        val buffer = ByteArray(CHUNK_BYTES)
        var sent = 0L
        var windowStart = System.nanoTime()
        var windowBytes = 0L
        var lastReport = 0L
        policy.open(entry, offset).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                sent += read
                windowBytes += read
                if (limit > 0) {
                    val elapsedMs = (System.nanoTime() - windowStart) / 1_000_000
                    val dueMs = windowBytes * 1000 / limit
                    if (dueMs > elapsedMs) delay(dueMs - elapsedMs)
                    if (elapsedMs > THROTTLE_WINDOW_MS) {
                        windowStart = System.nanoTime()
                        windowBytes = 0L
                    }
                }
                val now = System.nanoTime()
                if (now - lastReport > REPORT_INTERVAL_NANOS) {
                    lastReport = now
                    setPhase(item.id, UploadPhase.SENDING, offset + sent)
                }
            }
            output.flush()
        }
        if (offset + sent < entry.size) throw IOException("File ended early")
        return sent
    }

    private fun setPhase(id: Long, phase: UploadPhase, sent: Long? = null) = state.updateUploads { list ->
        list.map { if (it.id == id) it.copy(phase = phase, sent = sent ?: it.sent) else it }
    }

    private fun finish(item: QueuedUpload, phase: UploadPhase) {
        setPhase(item.id, phase)
        scope.launch {
            delay(FINISHED_LINGER_MS)
            state.updateUploads { list -> list.filterNot { it.id == item.id } }
        }
    }

    fun answerSearch(request: SoulseekCodec.SearchRequest) {
        if (request.username.equals(session.username, ignoreCase = true)) return
        if (policy.isBlocked(request.username)) return
        val snapshot = policy.activeSnapshot() ?: return
        if (!searchWorkers.tryAcquire()) return
        scope.launch {
            try {
                val hits = snapshot.search(request.query, MAX_SEARCH_HITS)
                if (hits.isEmpty()) return@launch
                val connection = connectionTo(request.username) ?: return@launch
                connection.send {
                    SoulseekCodec.writeSearchResponse(
                        it,
                        username = session.username,
                        token = request.token,
                        results = hits,
                        slotFree = activePeers.size < policy.uploadSlots,
                        uploadSpeed = policy.speedLimitBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                        queueLength = synchronized(queueLock) { queue.size },
                    )
                }
                state.updateStats { it.copy(searchesAnswered = it.searchesAnswered + 1) }
            } finally {
                searchWorkers.release()
            }
        }
    }

    fun onPossibleParents(parents: List<SoulseekCodec.PeerAddress>) {
        if (hasParent.get() || parentJob?.isActive == true) return
        parentJob = scope.launch {
            for (parent in parents) {
                if (!parent.isReachable || parent.username.equals(session.username, true)) continue
                val socket = Socket()
                try {
                    socket.connectTo(parent.address, parent.port, CONNECT_TIMEOUT_MS)
                    SoulseekCodec.writePeerInit(socket.getOutputStream(), session.username, SoulseekCodec.DISTRIBUTED_CONNECTION, 0)
                    followParent(socket, parent.username)
                } catch (cancelled: CancellationException) {
                    socket.closeQuietly()
                    throw cancelled
                } catch (_: Exception) {
                    socket.closeQuietly()
                }
                if (hasParent.getAndSet(false)) {
                    runCatching { session.send { SoulseekCodec.writeHaveNoParent(it, true) } }
                    return@launch
                }
            }
        }
    }

    private fun followParent(socket: Socket, parentName: String) {
        socket.soTimeout = PARENT_TIMEOUT_MS
        val input = socket.getInputStream()
        var level: Int? = null
        var root: String? = null
        while (true) {
            val frame = SoulseekCodec.readFrame(input)
            when (SoulseekCodec.distributedCode(frame)) {
                SoulseekCodec.DISTRIB_BRANCH_LEVEL -> level = SoulseekCodec.parseDistribBranchLevel(frame)
                SoulseekCodec.DISTRIB_BRANCH_ROOT -> root = SoulseekCodec.parseDistribBranchRoot(frame)
                SoulseekCodec.DISTRIB_SEARCH -> {
                    if (!hasParent.get() && level != null) {
                        hasParent.set(true)
                        session.send {
                            SoulseekCodec.writeHaveNoParent(it, false)
                            SoulseekCodec.writeBranchRoot(it, root ?: parentName)
                            SoulseekCodec.writeBranchLevel(it, level + 1)
                        }
                        Log.i(TAG, "distributed parent $parentName level=${level + 1}")
                    }
                    SoulseekCodec.parseDistribSearch(frame)?.let(::answerSearch)
                }
            }
        }
    }

    fun onEmbeddedSearch(frame: ByteArray) {
        val reader = frame.copyOfRange(4, frame.size)
        if (reader.isEmpty() || (reader[0].toInt() and 0xff) != SoulseekCodec.DISTRIB_SEARCH) return
        runCatching { SoulseekCodec.parseDistribSearch(reader) }.getOrNull()?.let(::answerSearch)
    }

    private inner class PeerConnection(val username: String, val socket: Socket) {
        private val closed = AtomicBoolean(false)
        private val writeLock = Any()

        @Volatile
        var lastActivity = System.nanoTime()
            private set

        val isOpen: Boolean get() = !closed.get() && !socket.isClosed

        fun touch() {
            lastActivity = System.nanoTime()
        }

        fun send(write: (OutputStream) -> Unit) {
            if (!isOpen) return
            try {
                synchronized(writeLock) { write(socket.getOutputStream()) }
                touch()
            } catch (_: IOException) {
                close()
            }
        }

        fun close() {
            if (closed.compareAndSet(false, true)) socket.closeQuietly()
        }
    }

    private class QueuedUpload(val id: Long, val peer: String, val path: String, val size: Long, val privileged: Boolean)

    private companion object {
        const val TAG = "SoulseekPeers"
        const val MAX_CONNECTIONS = 32
        const val CONNECT_TIMEOUT_MS = 8_000
        const val IDLE_TIMEOUT_MS = 60_000
        const val FILE_TIMEOUT_MS = 30_000
        const val PARENT_TIMEOUT_MS = 5 * 60_000
        const val OPEN_WAIT_MS = 20_000L
        const val RESPONSE_WAIT_MS = 60_000L
        const val QUEUE_TICK_MS = 15_000L
        const val FINISHED_LINGER_MS = 30_000L
        const val MAX_QUEUED_PER_PEER = 10
        const val DAILY_BYTES_PER_PEER = 2L * 1024 * 1024 * 1024
        const val MAX_SEARCH_ANSWERS = 4
        const val MAX_CONNECT_BACKS = 24
        const val MAX_SEARCH_HITS = 50
        const val CHUNK_BYTES = 64 * 1024
        const val THROTTLE_WINDOW_MS = 2_000L
        const val REPORT_INTERVAL_NANOS = 250_000_000L
        val EMPTY_LIST: ByteArray by lazy { SoulseekCodec.compressSharedFileList(emptyList()) }
    }
}
