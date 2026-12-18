package com.tanos.inami.data.discord

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * One gateway connection signed in with the OAuth token, the way Discord's own Social SDK connects. An activity lives
 * only as long as its connection, so a killed app never leaves a stale song on the profile. The session never
 * reconnects by itself: the owner reads [closeCode] and decides.
 */
internal class DiscordGatewaySession(
    private val client: OkHttpClient,
    private val accessToken: String,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val ready = CompletableDeferred<Unit>()
    private val closing = AtomicBoolean(false)

    val closeCode = CompletableDeferred<Int>()

    /** The signed-in user as READY describes it. */
    @Volatile var readyUser: JsonObject? = null
        private set

    @Volatile private var socket: WebSocket? = null
    @Volatile private var sequence: Long? = null
    @Volatile private var acked = true
    private var heartbeat: Job? = null

    /** True once Discord said READY; false when the connection failed or Discord never answered. */
    suspend fun open(): Boolean {
        socket = client.newWebSocket(
            Request.Builder().url(DiscordConfig.GATEWAY_URL).header("User-Agent", DiscordConfig.USER_AGENT).build(),
            Listener(),
        )
        val opened = withTimeoutOrNull(READY_TIMEOUT_MS) {
            runCatching { ready.await() }.isSuccess
        } == true
        if (!opened) close(CLOSE_NO_READY)
        return opened
    }

    fun publish(activity: JsonObject?): Boolean {
        if (!ready.isCompleted || closing.get()) return false
        val presence = buildJsonObject {
            put("since", JsonNull)
            put("activities", JsonArray(listOfNotNull(activity)))
            put("status", "online")
            put("afk", false)
        }
        return send(OP_PRESENCE_UPDATE, presence)
    }

    fun close(code: Int = CLOSE_NORMAL) {
        if (!closing.compareAndSet(false, true)) return
        ready.completeExceptionally(IllegalStateException("closed"))
        heartbeat?.cancel()
        socket?.close(1000, null)
        socket = null
        scope.cancel()
        closeCode.complete(code)
    }

    private fun send(op: Int, data: JsonElement): Boolean {
        val frame = buildJsonObject {
            put("op", op)
            put("d", data)
        }
        return socket?.send(frame.toString()) == true
    }

    private fun onFrame(text: String) {
        val frame = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        (frame["s"] as? JsonPrimitive)?.longOrNull?.let { sequence = it }
        when ((frame["op"] as? JsonPrimitive)?.intOrNull) {
            OP_HELLO -> {
                val interval = ((frame["d"] as? JsonObject)?.get("heartbeat_interval") as? JsonPrimitive)?.longOrNull
                startHeartbeat(interval ?: DEFAULT_HEARTBEAT_MS)
                identify()
            }
            OP_HEARTBEAT -> beat()
            OP_HEARTBEAT_ACK -> acked = true
            OP_RECONNECT, OP_INVALID_SESSION -> close(CLOSE_RECONNECT)
            OP_DISPATCH -> if ((frame["t"] as? JsonPrimitive)?.content == "READY") {
                readyUser = (frame["d"] as? JsonObject)?.get("user") as? JsonObject
                ready.complete(Unit)
            }
        }
    }

    private fun identify() {
        send(
            OP_IDENTIFY,
            buildJsonObject {
                put("token", "Bearer $accessToken")
                put("capabilities", CAPABILITIES)
                put("intents", INTENTS)
                put(
                    "properties",
                    buildJsonObject {
                        put("os", "Android")
                        put("browser", "Inami")
                        put("device", "Inami")
                    },
                )
            },
        )
    }

    private fun startHeartbeat(intervalMs: Long) {
        heartbeat?.cancel()
        heartbeat = scope.launch {
            delay((intervalMs * Random.nextDouble()).toLong())
            while (isActive) {
                if (!acked) {
                    close(CLOSE_ZOMBIE)
                    return@launch
                }
                beat()
                delay(intervalMs)
            }
        }
    }

    private fun beat() {
        acked = false
        send(OP_HEARTBEAT, sequence?.let(::JsonPrimitive) ?: JsonNull)
    }

    private inner class Listener : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) = onFrame(text)

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = close(code)

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = close(code)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            response?.close()
            close(CLOSE_NETWORK)
        }
    }

    companion object {
        const val CLOSE_NORMAL = 1000
        const val CLOSE_NETWORK = -1
        const val CLOSE_NO_READY = -2
        const val CLOSE_ZOMBIE = -3
        const val CLOSE_RECONNECT = -4
        const val CLOSE_AUTHENTICATION_FAILED = 4004

        /** Discord turned the connection itself down (bad intents, version or shard): retrying cannot help. */
        fun refuses(code: Int): Boolean = code in 4010..4014

        private const val READY_TIMEOUT_MS = 20_000L
        private const val DEFAULT_HEARTBEAT_MS = 41_250L

        private const val OP_DISPATCH = 0
        private const val OP_HEARTBEAT = 1
        private const val OP_IDENTIFY = 2
        private const val OP_PRESENCE_UPDATE = 3
        private const val OP_RECONNECT = 7
        private const val OP_INVALID_SESSION = 9
        private const val OP_HELLO = 10
        private const val OP_HEARTBEAT_ACK = 11

        // The Social SDK's identify flags, minus friends' presence: Inami never reads it, and it would keep the radio busy.
        private const val CAPABILITIES = (1 shl 4) or (1 shl 5) or (1 shl 12) or (1 shl 16)
        private const val INTENTS = (1 shl 12) or (1 shl 18) or (1 shl 19) or (1 shl 22) or (1 shl 27) or (1 shl 28) or (1 shl 29)
    }
}
