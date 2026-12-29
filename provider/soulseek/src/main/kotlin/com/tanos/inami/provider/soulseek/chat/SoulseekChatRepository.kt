package com.tanos.inami.provider.soulseek.chat

import android.util.Log
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.provider.soulseek.data.internal.SoulseekCredentialStore
import com.tanos.inami.provider.soulseek.network.SoulseekClient
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekCodec
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekNetworkState
import com.tanos.inami.provider.soulseek.network.soulseek.SoulseekServerEvent
import com.tanos.inami.provider.soulseek.share.SoulseekShareSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

internal data class RoomLine(val id: Long, val username: String, val text: String, val at: Long, val own: Boolean)

internal data class JoinedRoomState(
    val name: String,
    val members: Int = 0,
    val lines: List<RoomLine> = emptyList(),
    val unread: Int = 0,
    val joining: Boolean = true,
    val people: List<String> = emptyList(),
)

internal data class RoomsState(
    val joined: Map<String, JoinedRoomState> = emptyMap(),
    val available: List<SoulseekCodec.RoomListing> = emptyList(),
    val listLoading: Boolean = false,
    val error: String? = null,
)

@Singleton
internal class SoulseekChatRepository @Inject constructor(
    private val store: SoulseekChatStore,
    private val client: SoulseekClient,
    private val credentials: SoulseekCredentialStore,
    private val networkState: SoulseekNetworkState,
    private val settings: SoulseekShareSettings,
    private val notifications: SoulseekNotifications,
    @param:ApplicationScope private val appScope: CoroutineScope,
    @param:Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) {
    private val accountFlow = MutableStateFlow<String?>(null)
    private val roomsFlow = MutableStateFlow(RoomsState())
    private val recentUploaders = ConcurrentHashMap<String, Long>()
    private var lineIds = 0L

    @Volatile
    var visiblePeer: String? = null

    @Volatile
    var visibleRoom: String? = null

    val rooms: StateFlow<RoomsState> = roomsFlow.asStateFlow()
    val account: StateFlow<String?> = accountFlow.asStateFlow()

    init {
        appScope.launch(ioDispatcher) { credentials.account.filterNotNull().collect { accountFlow.value = it.username } }
        appScope.launch(ioDispatcher) { networkState.serverEvents.collect(::handle) }
    }

    private fun refreshAccount() {
        accountFlow.value = credentials.get()?.username
    }

    fun noteTransferAttempt(peer: String) {
        recentUploaders[peer.lowercase()] = System.currentTimeMillis()
    }

    fun hasOpenCheck(peer: String): Boolean {
        val account = accountFlow.value ?: return false
        return store.openCheck(account, peer)?.checkState == CheckState.WAITING
    }

    val threads: Flow<List<ChatThread>> = combine(accountFlow, store.version, settings.config) { account, _, config ->
        account to config.blockedUsers
    }
        .map { (account, blocked) -> account?.let { store.threads(it) }.orEmpty().filterNot { it.peer.lowercase() in blocked } }
        .flowOn(ioDispatcher)

    val unreadCount: Flow<Int> = combine(accountFlow, store.version) { account, _ -> account }
        .map { account -> account?.let(store::unread) ?: 0 }
        .distinctUntilChanged()
        .flowOn(ioDispatcher)

    fun messages(peer: String): Flow<List<ChatMessage>> = combine(accountFlow, store.version) { account, _ -> account }
        .map { account -> account?.let { store.messages(it, peer) }.orEmpty() }
        .flowOn(ioDispatcher)

    suspend fun markRead(peer: String) = withContext(ioDispatcher) {
        accountFlow.value?.let { store.markRead(it, peer) }
        notifications.cancel(peer)
    }

    suspend fun clear(peer: String) = withContext(ioDispatcher) {
        accountFlow.value?.let { store.clear(it, peer) }
    }

    fun setBlocked(peer: String, blocked: Boolean) {
        settings.update { config ->
            config.copy(blockedUsers = if (blocked) config.blockedUsers + peer.lowercase() else config.blockedUsers - peer.lowercase())
        }
        if (blocked) {
            roomsFlow.update { state ->
                state.copy(
                    joined = state.joined.mapValues { (_, room) ->
                        room.copy(lines = room.lines.filterNot { it.username.equals(peer, ignoreCase = true) })
                    },
                )
            }
        }
    }

    fun isBlocked(peer: String) = peer.lowercase() in settings.config.value.blockedUsers

    suspend fun send(peer: String, text: String): Boolean = withContext(ioDispatcher) {
        val line = text.replace(NEWLINES, " ").trim().take(MAX_TEXT)
        val login = credentials.get() ?: return@withContext false
        if (line.isEmpty()) return@withContext false
        val id = store.insertOutgoing(login.username, peer, line)
        deliver(id, peer, line)
    }

    suspend fun retry(message: ChatMessage): Boolean = withContext(ioDispatcher) {
        store.setState(message.id, MessageState.SENDING)
        deliver(message.id, message.peer, message.text)
    }

    suspend fun answerCheck(check: ChatMessage, reply: String = check.checkWord.orEmpty()): Boolean {
        val sent = send(check.peer, reply)
        if (sent) withContext(ioDispatcher) { store.setCheckState(check.id, CheckState.ANSWERED) }
        return sent
    }

    private suspend fun deliver(id: Long, peer: String, text: String): Boolean {
        val login = credentials.get() ?: return false.also { store.setState(id, MessageState.FAILED) }
        return try {
            client.sendPrivateMessage(login.username, login.password, peer, text)
            store.setState(id, MessageState.SENT)
            true
        } catch (cancelled: CancellationException) {
            store.setState(id, MessageState.FAILED)
            throw cancelled
        } catch (error: Exception) {
            Log.i(TAG, "message to $peer not sent: ${error.message}")
            store.setState(id, MessageState.FAILED)
            false
        }
    }

    suspend fun refreshRoomList() {
        val login = credentials.get() ?: return
        roomsFlow.update { it.copy(listLoading = true, error = null) }
        runServer { client.requestRoomList(login.username, login.password) }
            ?: roomsFlow.update { it.copy(listLoading = false, error = "Couldn't load rooms. Check the connection.") }
    }

    suspend fun join(room: String) {
        val login = credentials.get() ?: return
        roomsFlow.update { it.copy(joined = it.joined + (room to (it.joined[room] ?: JoinedRoomState(room)))) }
        settings.update { if (room in it.joinedRooms) it else it.copy(joinedRooms = it.joinedRooms + room) }
        runServer { client.joinRoom(login.username, login.password, room) }
            ?: roomsFlow.update { state ->
                state.copy(joined = state.joined - room, error = "Couldn't join $room. Try again.")
            }
    }

    suspend fun leave(room: String) {
        val login = credentials.get()
        roomsFlow.update { it.copy(joined = it.joined - room) }
        settings.update { it.copy(joinedRooms = it.joinedRooms - room) }
        if (login != null) runServer { client.leaveRoom(login.username, login.password, room) }
    }

    suspend fun say(room: String, text: String): Boolean {
        val login = credentials.get() ?: return false
        val line = text.replace(NEWLINES, " ").trim().take(MAX_TEXT)
        if (line.isEmpty()) return false
        return runServer { client.sayInRoom(login.username, login.password, room, line) } != null
    }

    fun markRoomRead(room: String) {
        roomsFlow.update { state ->
            state.joined[room]?.let { state.copy(joined = state.joined + (room to it.copy(unread = 0))) } ?: state
        }
    }

    private suspend fun runServer(block: suspend () -> Unit): Unit? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Log.i(TAG, "room request failed: ${error.message}")
        null
    }

    private suspend fun handle(event: SoulseekServerEvent) {
        when (event) {
            is SoulseekServerEvent.PrivateMessage -> onPrivateMessage(event)
            is SoulseekServerEvent.RoomSaid -> onRoomLine(event.message)
            is SoulseekServerEvent.RoomJoined -> roomsFlow.update { state ->
                val previous = state.joined[event.room.room] ?: JoinedRoomState(event.room.room)
                val people = event.room.users.sortedByDescending { it.files }.take(MAX_PEOPLE).map { it.username }
                state.copy(
                    joined = state.joined + (event.room.room to previous.copy(members = event.room.users.size, joining = false, people = people)),
                )
            }
            is SoulseekServerEvent.RoomLeft -> roomsFlow.update { it.copy(joined = it.joined - event.room) }
            is SoulseekServerEvent.RoomUserJoined -> adjustMembers(event.room, +1, joined = event.user.username)
            is SoulseekServerEvent.RoomUserLeft -> adjustMembers(event.room, -1, left = event.username)
            is SoulseekServerEvent.RoomList -> roomsFlow.update {
                it.copy(available = event.rooms.sortedByDescending { room -> room.users }, listLoading = false, error = null)
            }
            SoulseekServerEvent.Connected -> rejoinRooms()
            else -> Unit
        }
    }

    private fun rejoinRooms() {
        refreshAccount()
        val login = credentials.get() ?: return
        val rooms = settings.config.value.joinedRooms
        if (rooms.isEmpty()) return
        appScope.launch(ioDispatcher) {
            rooms.forEach { room ->
                roomsFlow.update { it.copy(joined = it.joined + (room to (it.joined[room] ?: JoinedRoomState(room)))) }
                runServer { client.joinRoom(login.username, login.password, room) }
            }
        }
    }

    private fun adjustMembers(room: String, delta: Int, joined: String? = null, left: String? = null) = roomsFlow.update { state ->
        val current = state.joined[room] ?: return@update state
        val people = when {
            left != null -> current.people - left
            joined != null && current.people.size < MAX_PEOPLE && joined !in current.people -> current.people + joined
            else -> current.people
        }
        state.copy(joined = state.joined + (room to current.copy(members = (current.members + delta).coerceAtLeast(0), people = people)))
    }

    private fun onRoomLine(message: SoulseekCodec.RoomMessage) {
        if (isBlocked(message.username)) return
        val own = message.username.equals(accountFlow.value, ignoreCase = true)
        roomsFlow.update { state ->
            val joined = state.joined[message.room] ?: return@update state
            val line = RoomLine(++lineIds, message.username, message.text.take(MAX_TEXT), System.currentTimeMillis(), own)
            val unread = if (own || visibleRoom == message.room) joined.unread else joined.unread + 1
            state.copy(
                joined = state.joined + (message.room to joined.copy(lines = (joined.lines + line).takeLast(MAX_ROOM_LINES), unread = unread)),
            )
        }
    }

    private fun onPrivateMessage(event: SoulseekServerEvent.PrivateMessage) {
        val message = event.message
        val account = credentials.get()?.username ?: return
        accountFlow.value = account
        if (isBlocked(message.username)) {
            event.ack()
            return
        }
        val text = message.text.let { if (it.length > MAX_TEXT) it.take(MAX_TEXT) + " [cut]" else it }
        val recent = recentUploaders[message.username.lowercase()]
            ?.let { System.currentTimeMillis() - it < CHECK_WINDOW_MS } == true
        val open = store.openCheck(account, message.username)
        val outcome = if (open?.checkState == CheckState.ANSWERED) SoulseekCheckDetector.outcome(text) else null
        val word = if (outcome == null) SoulseekCheckDetector.findWord(text, transferPending = recent || open != null) else null
        val timestamp = message.timestampSeconds.takeIf { it > 0 }?.times(1000) ?: System.currentTimeMillis()
        val id = store.insertIncoming(account, message.username, message.id, timestamp, text, word)
        event.ack()
        if (id == null) return
        if (outcome != null && open != null) store.setCheckState(open.id, outcome)
        val visible = visiblePeer.equals(message.username, ignoreCase = true)
        if (visible) {
            store.markRead(account, message.username)
            return
        }
        if (word != null) {
            notifications.check(message.username, word)
        } else {
            val unread = store.threads(account).firstOrNull { it.peer == message.username }?.unread ?: 1
            notifications.message(message.username, text, unread)
        }
    }

    private companion object {
        const val TAG = "SoulseekChat"
        const val MAX_TEXT = 4_000
        const val MAX_ROOM_LINES = 300
        const val MAX_PEOPLE = 24
        const val CHECK_WINDOW_MS = 15 * 60_000L
        val NEWLINES = Regex("[\\r\\n]+")
    }
}
