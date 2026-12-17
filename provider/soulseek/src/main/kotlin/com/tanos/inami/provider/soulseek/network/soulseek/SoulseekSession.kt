package com.tanos.inami.provider.soulseek.network.soulseek

import android.util.Log
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import com.tanos.inami.provider.soulseek.share.SoulseekSharePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class SoulseekSessionException(
    message: String,
    cause: Throwable? = null,
    val retryable: Boolean = true,
) : IOException(message, cause)

/**
 * One logged-in server connection shared by every search and download. The Soulseek server
 * allows a single session per account, so opening one per operation kicks the previous one off.
 */
internal class SoulseekSession private constructor(
    val username: String,
    private val password: String,
    val login: SoulseekLoginResult,
    private val server: Socket,
    private val listener: ServerSocket,
    parent: CoroutineScope,
    private val policy: SoulseekSharePolicy,
    private val state: SoulseekNetworkState,
) {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext.job))
    private val hub = SoulseekPeerHub(this, policy, state, scope)
    private val serverOutput = server.getOutputStream()
    private val writeLock = Any()
    private val closedFlag = AtomicBoolean(false)
    private val users = AtomicInteger(0)
    private val searches = ConcurrentHashMap<Int, SoulseekSearch>()
    private val routes = ConcurrentHashMap<String, DownloadRoute>()
    private val downloadLocks = ConcurrentHashMap<String, Mutex>()
    private val addressRequests = ConcurrentHashMap<String, CompletableDeferred<SoulseekCodec.PeerAddress?>>()
    private val addressCache = ConcurrentHashMap<String, CachedAddress>()
    private val inboundSlots = Semaphore(MAX_INBOUND_PEERS)
    private val inboundSockets = SocketRegistry()
    private val peerRequests = AtomicInteger(0)
    private val peerDropped = AtomicInteger(0)
    private val peerResponses = AtomicInteger(0)
    private val serverFrames = AtomicInteger(0)

    @Volatile
    private var lastServerFrameAt = System.nanoTime()

    @Volatile
    private var closeCause: SoulseekSessionException? = null

    val isOpen: Boolean get() = !closedFlag.get()

    val closed = CompletableDeferred<SoulseekSessionException>()
    val activeUsers: Int get() = users.get()

    fun matches(username: String, password: String) = this.username == username && this.password == password

    fun retain() = users.incrementAndGet()

    fun release() = users.decrementAndGet()

    fun peerStats() =
        "peerRequests=${peerRequests.get()} dropped=${peerDropped.get()} responses=${peerResponses.get()}"

    fun send(write: (OutputStream) -> Unit) {
        if (!isOpen) throw closeCause ?: SoulseekSessionException(CLOSED_MESSAGE)
        try {
            synchronized(writeLock) { write(serverOutput) }
        } catch (error: IOException) {
            val lost = SoulseekSessionException("Lost connection to Soulseek", error)
            close(lost)
            throw lost
        }
    }

    fun startSearch(query: String, limit: Int): SoulseekSearch {
        val search = SoulseekSearch(token = Random.nextInt(1, Int.MAX_VALUE), limit = limit)
        searches[search.token] = search
        try {
            send { SoulseekCodec.writeFileSearch(it, search.token, query) }
        } catch (error: Throwable) {
            endSearch(search)
            throw error
        }
        return search
    }

    fun endSearch(search: SoulseekSearch) {
        searches.remove(search.token)
    }

    suspend fun resolvePeerAddress(peerUsername: String): SoulseekCodec.PeerAddress? {
        val key = peerUsername.lowercase()
        cachedAddress(key)?.let { return it }
        val request = addressRequests.computeIfAbsent(key) { CompletableDeferred() }
        send { SoulseekCodec.writeGetPeerAddress(it, peerUsername) }
        val address = withTimeoutOrNull(RESOLVE_WAIT_MS) { request.await() }
        addressRequests.remove(key, request)
        return address
    }

    fun prefetchAddresses(usernames: Collection<String>) {
        usernames.forEach { peerUsername ->
            val key = peerUsername.lowercase()
            if (cachedAddress(key) != null || addressRequests.containsKey(key)) return@forEach
            addressRequests.putIfAbsent(key, CompletableDeferred())
            runCatching { send { SoulseekCodec.writeGetPeerAddress(it, peerUsername) } }
        }
    }

    private fun cachedAddress(key: String): SoulseekCodec.PeerAddress? {
        val cached = addressCache[key] ?: return null
        if (System.nanoTime() - cached.atNanos <= ADDRESS_TTL_NANOS) return cached.address
        addressCache.remove(key, cached)
        return null
    }

    /** A connection quiet for a while may be a dropped NAT mapping, so it is probed before being trusted. */
    suspend fun isResponsive(): Boolean {
        if (!isOpen) return false
        if (System.nanoTime() - lastServerFrameAt < QUIET_PROBE_NANOS) return true
        return verifyAlive()
    }

    /**
     * A dropped mobile/NAT mapping leaves the socket looking open while nothing arrives. The server always
     * answers GetPeerAddress, so silence past the deadline means the connection is dead and gets closed.
     */
    suspend fun verifyAlive(): Boolean {
        val framesBefore = serverFrames.get()
        val key = username.lowercase()
        val request = addressRequests.computeIfAbsent(key) { CompletableDeferred() }
        try {
            send { SoulseekCodec.writeGetPeerAddress(it, username) }
            withTimeoutOrNull(PROBE_WAIT_MS) {
                while (serverFrames.get() == framesBefore && isOpen) delay(PROBE_POLL_MS)
            }
        } catch (_: SoulseekSessionException) {
        } finally {
            addressRequests.remove(key, request)
        }
        val alive = isOpen && serverFrames.get() != framesBefore
        if (!alive) close(SoulseekSessionException("Soulseek server stopped responding"))
        return alive
    }

    /** Serializes downloads per uploader so inbound connections route to exactly one transfer. */
    suspend fun <T> withDownloadRoute(peerUsername: String, block: suspend (DownloadRoute) -> T): T {
        val key = peerUsername.lowercase()
        return downloadLocks.computeIfAbsent(key) { Mutex() }.withLock {
            val route = DownloadRoute(transferToken = Random.nextInt(1, Int.MAX_VALUE))
            routes[key] = route
            closeCause?.let(route::fail)
            try {
                block(route)
            } finally {
                routes.remove(key, route)
                route.sockets.close()
            }
        }
    }

    fun close(cause: SoulseekSessionException? = null) {
        if (!closedFlag.compareAndSet(false, true)) return
        val reason = cause ?: SoulseekSessionException(CLOSED_MESSAGE)
        closeCause = reason
        closed.complete(reason)
        if (cause != null) Log.w(TAG, "session closed: ${cause.message}")
        searches.values.forEach { it.fail(reason) }
        routes.values.forEach { it.fail(reason) }
        addressRequests.values.forEach { it.complete(null) }
        server.closeQuietly()
        listener.closeQuietly()
        inboundSockets.close()
        hub.close()
        scope.cancel()
    }

    private fun start() {
        scope.launch { readServer() }
        scope.launch { acceptPeers() }
        hub.start()
        runCatching {
            send {
                SoulseekCodec.writeSetStatus(it, SoulseekCodec.STATUS_ONLINE)
                SoulseekCodec.writeHaveNoParent(it, true)
                SoulseekCodec.writeAcceptChildren(it, false)
                SoulseekCodec.writeCheckPrivileges(it)
            }
            announceShares()
        }
        state.tryEmit(SoulseekServerEvent.Connected)
        scope.launch {
            delay(PORT_VERDICT_MS)
            if (state.port.value == PortStatus.CHECKING) state.setPort(PortStatus.CLOSED)
        }
    }

    fun announceShares() {
        val (folders, files) = policy.counts()
        send { SoulseekCodec.writeSharedFoldersFiles(it, folders, files) }
        state.updateStats { it.copy(lastAnnouncedFiles = files) }
    }

    fun startWishlistSearch(query: String, limit: Int): SoulseekSearch {
        val search = SoulseekSearch(token = Random.nextInt(1, Int.MAX_VALUE), limit = limit)
        searches[search.token] = search
        try {
            send { SoulseekCodec.writeWishlistSearch(it, search.token, query) }
        } catch (error: Throwable) {
            endSearch(search)
            throw error
        }
        return search
    }

    fun onSearchFrame(frame: ByteArray) {
        val response = try {
            SoulseekCodec.parseSearchResponse(frame)
        } catch (error: Exception) {
            Log.w(TAG, "search parse error (frame=${frame.size}B): ${error.message}")
            null
        } ?: return
        peerResponses.incrementAndGet()
        searches[response.token]?.add(response)
    }

    fun offerLateTransfer(peerUsername: String, request: SoulseekCodec.TransferRequest, socket: Socket): Boolean {
        val route = routes[peerUsername.lowercase()] ?: return false
        return route.offerLate(request, socket)
    }

    private fun readServer() {
        val input = server.getInputStream()
        try {
            while (isOpen) {
                val frame = SoulseekCodec.readFrame(input)
                serverFrames.incrementAndGet()
                lastServerFrameAt = System.nanoTime()
                when (SoulseekCodec.serverCode(frame)) {
                    SoulseekCodec.CONNECT_TO_PEER ->
                        runCatching { SoulseekCodec.parseConnectToPeer(frame) }.getOrNull()?.let(::onConnectToPeer)
                    SoulseekCodec.GET_PEER_ADDRESS ->
                        runCatching { SoulseekCodec.parseGetPeerAddress(frame) }.getOrNull()?.let { address ->
                            val key = address.username.lowercase()
                            if (address.isReachable) addressCache[key] = CachedAddress(address, System.nanoTime())
                            addressRequests.remove(key)?.complete(address)
                        }
                    SoulseekCodec.MESSAGE_USER -> parsed(frame, SoulseekCodec::parseMessageUser)?.let { message ->
                        state.tryEmit(
                            SoulseekServerEvent.PrivateMessage(message) {
                                runCatching { send { out -> SoulseekCodec.writeMessageAcked(out, message.id) } }
                            },
                        )
                    }
                    SoulseekCodec.SAY_CHATROOM -> parsed(frame, SoulseekCodec::parseSayChatroom)
                        ?.let { state.tryEmit(SoulseekServerEvent.RoomSaid(it)) }
                    SoulseekCodec.JOIN_ROOM -> parsed(frame, SoulseekCodec::parseJoinRoom)
                        ?.let { state.tryEmit(SoulseekServerEvent.RoomJoined(it)) }
                    SoulseekCodec.LEAVE_ROOM -> parsed(frame, SoulseekCodec::parseRoomName)
                        ?.let { state.tryEmit(SoulseekServerEvent.RoomLeft(it)) }
                    SoulseekCodec.USER_JOINED_ROOM -> parsed(frame, SoulseekCodec::parseUserJoinedRoom)
                        ?.let { (room, user) -> state.tryEmit(SoulseekServerEvent.RoomUserJoined(room, user)) }
                    SoulseekCodec.USER_LEFT_ROOM -> parsed(frame, SoulseekCodec::parseUserLeftRoom)
                        ?.let { (room, user) -> state.tryEmit(SoulseekServerEvent.RoomUserLeft(room, user)) }
                    SoulseekCodec.ROOM_LIST -> parsed(frame, SoulseekCodec::parseRoomList)
                        ?.let { state.tryEmit(SoulseekServerEvent.RoomList(it)) }
                    SoulseekCodec.WATCH_USER -> parsed(frame, SoulseekCodec::parseWatchUser)
                        ?.let { state.tryEmit(SoulseekServerEvent.PeerStats(it)) }
                    SoulseekCodec.GET_USER_STATS -> parsed(frame, SoulseekCodec::parseUserStats)
                        ?.let { state.tryEmit(SoulseekServerEvent.PeerStats(it)) }
                    SoulseekCodec.GET_USER_STATUS -> parsed(frame, SoulseekCodec::parseUserStatus)
                        ?.let { state.tryEmit(SoulseekServerEvent.PeerStatus(it)) }
                    SoulseekCodec.PRIVILEGED_USERS -> parsed(frame, SoulseekCodec::parseUsernameList)?.let(state::setPrivileged)
                    SoulseekCodec.CHECK_PRIVILEGES -> parsed(frame, SoulseekCodec::parseUInt)?.let(state::setOwnPrivilege)
                    SoulseekCodec.WISHLIST_INTERVAL -> parsed(frame, SoulseekCodec::parseUInt)?.let(state::setWishlistInterval)
                    SoulseekCodec.POSSIBLE_PARENTS -> parsed(frame, SoulseekCodec::parsePossibleParents)?.let(hub::onPossibleParents)
                    SoulseekCodec.FILE_SEARCH -> parsed(frame, SoulseekCodec::parseServerSearch)?.let(hub::answerSearch)
                    SoulseekCodec.EMBEDDED_MESSAGE -> hub.onEmbeddedSearch(frame)
                    SoulseekCodec.RELOGGED -> {
                        close(
                            SoulseekSessionException(
                                "This Soulseek account signed in from another client",
                                retryable = false,
                            ),
                        )
                        return
                    }
                }
            }
        } catch (_: EOFException) {
            close(SoulseekSessionException("Soulseek server closed the connection"))
        } catch (error: Exception) {
            close(SoulseekSessionException("Lost connection to Soulseek", error))
        }
    }

    private inline fun <T> parsed(frame: ByteArray, parse: (ByteArray) -> T): T? =
        try {
            parse(frame)
        } catch (error: Exception) {
            Log.w(TAG, "server message ${SoulseekCodec.serverCode(frame)} unreadable: ${error.message}")
            null
        }

    private fun onConnectToPeer(request: SoulseekCodec.ConnectToPeer) {
        if (request.port <= 0) return
        val route = routes[request.username.lowercase()]
        if (route != null && (request.type == SoulseekCodec.FILE_CONNECTION || !route.peer.isCompleted)) {
            scope.launch { connectBack(route, request) }
            return
        }
        if (request.type != SoulseekCodec.PEER_CONNECTION) return
        peerRequests.incrementAndGet()
        hub.connectBack(request)
    }

    private fun connectBack(route: DownloadRoute, request: SoulseekCodec.ConnectToPeer) {
        val socket = route.sockets.open()
        try {
            socket.connectTo(request.address, request.port, TRANSFER_CONNECT_TIMEOUT_MS)
            SoulseekCodec.writePierceFirewall(socket.getOutputStream(), request.token)
            Log.i(TAG, "outbound pierce connection to ${request.username} type=${request.type}")
            if (request.type == SoulseekCodec.FILE_CONNECTION) route.offerFile(socket) else route.offerPeer(socket)
        } catch (_: Exception) {
            route.sockets.release(socket)
        }
    }

    private fun acceptPeers() {
        while (isOpen) {
            val incoming = try {
                listener.accept()
            } catch (error: IOException) {
                if (isOpen) Log.w(TAG, "peer listener stopped: ${error.message}")
                return
            }
            if (!inboundSlots.tryAcquire()) {
                incoming.closeQuietly()
                continue
            }
            inboundSockets.register(incoming)
            scope.launch {
                try {
                    routeInbound(incoming)
                } finally {
                    inboundSlots.release()
                }
            }
        }
    }

    private fun routeInbound(socket: Socket) {
        val handedOff = try {
            socket.soTimeout = PEER_READ_TIMEOUT_MS
            socket.tcpNoDelay = true
            val frame = SoulseekCodec.readFrame(socket.getInputStream())
            state.setPort(PortStatus.OPEN)
            when (SoulseekCodec.peerInitCode(frame)) {
                SoulseekCodec.PIERCE_FIREWALL -> {
                    val token = SoulseekCodec.parsePierceFirewall(frame)
                    val route = routes.values.firstOrNull { it.transferToken == token }
                    inboundSockets.unregister(socket)
                    route?.offerPeer(socket) ?: hub.claimPierce(token, socket)
                }
                SoulseekCodec.PEER_INIT -> {
                    val init = SoulseekCodec.parsePeerInit(frame)
                    val route = routes[init.username.lowercase()]
                    when {
                        route != null && init.type == SoulseekCodec.FILE_CONNECTION -> {
                            inboundSockets.unregister(socket)
                            route.offerFile(socket)
                        }
                        route != null && init.type == SoulseekCodec.PEER_CONNECTION && !route.peer.isCompleted -> {
                            inboundSockets.unregister(socket)
                            route.offerPeer(socket)
                        }
                        init.type == SoulseekCodec.PEER_CONNECTION -> {
                            inboundSockets.unregister(socket)
                            hub.adopt(socket, init.username)
                            true
                        }
                        else -> false
                    }
                }
                else -> false
            }
        } catch (_: Exception) {
            false
        }
        if (!handedOff) inboundSockets.release(socket)
    }

    companion object {
        fun open(
            username: String,
            password: String,
            parent: CoroutineScope,
            policy: SoulseekSharePolicy,
            state: SoulseekNetworkState,
        ): SoulseekSession {
            val server = Socket()
            var listener: ServerSocket? = null
            try {
                server.connectTo(SERVER_HOST, SERVER_PORT, CONNECT_TIMEOUT_MS)
                server.soTimeout = LOGIN_TIMEOUT_MS
                server.keepAlive = true
                SoulseekCodec.writeLogin(server.getOutputStream(), username, password)
                val input = server.getInputStream()
                val login = generateSequence { SoulseekCodec.readFrame(input) }
                    .first { SoulseekCodec.serverCode(it) == SoulseekCodec.LOGIN }
                    .let(SoulseekCodec::parseLogin)
                server.soTimeout = 0
                val peerListener = ServerSocket(0).also { listener = it }
                SoulseekCodec.writeSetListenPort(server.getOutputStream(), peerListener.localPort)
                Log.i(TAG, "session open listenPort=${peerListener.localPort}")
                return SoulseekSession(
                    username = username,
                    password = password,
                    login = login.copy(username = username),
                    server = server,
                    listener = peerListener,
                    parent = parent,
                    policy = policy,
                    state = state,
                ).also { it.start() }
            } catch (error: Throwable) {
                listener?.closeQuietly()
                server.closeQuietly()
                throw error
            }
        }

        private const val TAG = "Soulseek"
        private const val CLOSED_MESSAGE = "Soulseek session closed"
        private const val SERVER_HOST = "server.slsknet.org"
        private const val SERVER_PORT = 2271
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val LOGIN_TIMEOUT_MS = 10_000
        private const val PEER_READ_TIMEOUT_MS = 3_000
        private const val TRANSFER_CONNECT_TIMEOUT_MS = 8_000
        private const val RESOLVE_WAIT_MS = 10_000L
        private const val PROBE_WAIT_MS = 5_000L
        private const val PROBE_POLL_MS = 50L
        private const val MAX_INBOUND_PEERS = 16
        private const val PORT_VERDICT_MS = 10 * 60_000L
        private const val ADDRESS_TTL_NANOS = 10L * 60 * 1_000_000_000
        private const val QUIET_PROBE_NANOS = 45L * 1_000_000_000
    }
}

private class CachedAddress(val address: SoulseekCodec.PeerAddress, val atNanos: Long)

internal val SoulseekCodec.PeerAddress.isReachable: Boolean
    get() = port > 0 && !address.isAnyLocalAddress

internal class SoulseekSearch(val token: Int, private val limit: Int) {
    private val perUserLimit = (limit / PER_USER_DIVISOR).coerceAtLeast(MIN_PER_USER)
    private val lock = Any()
    private val items = ArrayList<SoulseekSearchItem>()
    private val seen = HashSet<String>()
    private val users = HashSet<String>()
    private val updates = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    var failure: SoulseekSessionException? = null
        private set

    val isFull: Boolean get() = synchronized(lock) { items.size >= limit }

    fun add(response: SoulseekCodec.ParsedSearchResponse) {
        val changed = synchronized(lock) {
            users += response.username
            var added = 0
            for (item in response.items) {
                if (items.size >= limit || added >= perUserLimit) break
                if (seen.add("${item.username}\u0000${item.fileName}")) {
                    items += item
                    added++
                }
            }
            added > 0
        }
        if (changed) updates.trySend(Unit)
    }

    fun snapshot(): SoulseekSearchResult = synchronized(lock) {
        SoulseekSearchResult(items = items.toList(), userCount = users.size)
    }

    suspend fun awaitUpdate() = updates.receive()

    fun fail(error: SoulseekSessionException) {
        failure = error
        updates.trySend(Unit)
    }

    private companion object {
        const val PER_USER_DIVISOR = 4
        const val MIN_PER_USER = 2
    }
}

internal class DownloadRoute(val transferToken: Int) {
    val sockets = SocketRegistry()
    val peer = CompletableDeferred<Socket>()
    val file = CompletableDeferred<Socket>()
    val lateOffer = CompletableDeferred<LateOffer>()

    @Volatile
    var expectedFile: String? = null

    fun offerLate(request: SoulseekCodec.TransferRequest, socket: Socket): Boolean {
        val expected = expectedFile ?: return false
        if (!request.filename.equals(expected, ignoreCase = true)) return false
        return lateOffer.complete(LateOffer(request, socket))
    }

    fun offerPeer(socket: Socket) = offer(peer, socket)

    fun offerFile(socket: Socket) = offer(file, socket)

    fun fail(error: Throwable) {
        peer.completeExceptionally(error)
        file.completeExceptionally(error)
        sockets.close()
    }

    private fun offer(target: CompletableDeferred<Socket>, socket: Socket): Boolean {
        sockets.register(socket)
        if (target.complete(socket)) return true
        sockets.release(socket)
        return false
    }
}

internal class LateOffer(val request: SoulseekCodec.TransferRequest, val socket: Socket)

/** Tracks sockets so blocked reads/connects can be aborted by closing them. */
internal class SocketRegistry : Closeable {
    private val sockets: MutableSet<Socket> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var sealed = false

    fun open(): Socket = register(Socket())

    fun register(socket: Socket): Socket {
        sockets += socket
        if (sealed) socket.closeQuietly()
        return socket
    }

    fun unregister(socket: Socket) {
        sockets -= socket
    }

    fun release(socket: Socket) {
        sockets -= socket
        socket.closeQuietly()
    }

    fun closeAll() {
        sockets.toList().forEach(::release)
    }

    override fun close() {
        sealed = true
        closeAll()
    }

    /** Runs blocking socket I/O; cancellation closes the tracked sockets so the call returns at once. */
    suspend fun <T> blocking(block: () -> T): T = coroutineScope {
        // runCatching keeps the socket error from the forced close out of the scope, so cancellation wins.
        val work = async { runCatching(block) }
        try {
            work.await()
        } catch (error: CancellationException) {
            closeAll()
            throw error
        }
    }.getOrThrow()
}

internal fun Socket.connectTo(address: InetAddress, port: Int, timeoutMs: Int) {
    connect(InetSocketAddress(address, port), timeoutMs)
    tcpNoDelay = true
}

internal fun Socket.connectTo(host: String, port: Int, timeoutMs: Int) {
    connect(InetSocketAddress(host, port), timeoutMs)
    tcpNoDelay = true
}

internal fun Closeable.closeQuietly() {
    try {
        close()
    } catch (_: IOException) {
    }
}
