package com.tanos.inami.remote.diagnostics

import com.tanos.inami.remote.host.RemoteRoute
import com.tanos.inami.remote.protocol.RemoteErrorCode
import kotlin.concurrent.Volatile

/**
 * Remote diagnostics (FOCUS §119). Every entry point takes only safe fields: a device ID prefix, host,
 * port, route template, status, revision, counts, event type and error code. Tokens, headers, secrets,
 * file paths and payloads have no parameter to arrive through. Nothing is written until a platform
 * installs a sink.
 */
object RemoteLog {
    @Volatile private var sink: ((String) -> Unit)? = null

    fun install(sink: ((String) -> Unit)?) {
        this.sink = sink
    }

    /** A session or connection moved to [state], for example `connected` or `lost`. [code] is an error or failure enum. */
    fun connection(deviceId: String?, state: String, host: String? = null, port: Int? = null, code: Enum<*>? = null) = write {
        buildString {
            append("remote ").append(word(state))
            deviceId?.let { append(" device=").append(devicePrefix(it)) }
            host?.let { append(" host=").append(safeHost(it)) }
            port?.let { append(" port=").append(it) }
            code?.let { append(" code=").append(it.name) }
        }
    }

    /** One HTTP exchange. [path] is reduced to a route template, so IDs and queries never reach the log. */
    fun request(method: String, path: List<String>, status: Int?, code: RemoteErrorCode? = null) = write {
        buildString {
            append("remote http ").append(word(method)).append(' ').append(endpoint(path))
            status?.let { append(" status=").append(it) }
            code?.let { append(" code=").append(it.name) }
        }
    }

    /** A request that never got a response; only the exception type is logged, never its message (it names the host). */
    fun failure(method: String, path: List<String>, error: Throwable) = write {
        "remote http " + word(method) + ' ' + endpoint(path) + " failed=" + error.javaClass.simpleName
    }

    /** One Play here source that gave nothing (`none`) or refused (`failed`) for a song. */
    fun source(source: String, outcome: String) = write { "remote source " + word(source) + ' ' + word(outcome) }

    fun event(type: String, revision: Long?) = write {
        "remote event ${word(type)}" + (revision?.let { " revision=$it" } ?: "")
    }

    fun sync(deviceId: String, collection: String, action: String, count: Int? = null, code: RemoteErrorCode? = null) = write {
        buildString {
            append("remote sync ").append(word(collection)).append(' ').append(word(action))
            append(" device=").append(devicePrefix(deviceId))
            count?.let { append(" count=").append(it) }
            code?.let { append(" code=").append(it.name) }
        }
    }

    /** Host side: a client (by ID prefix) connected, disconnected or was refused. */
    fun host(state: String, clientId: String? = null, code: RemoteErrorCode? = null) = write {
        buildString {
            append("remote host ").append(word(state))
            clientId?.let { append(" client=").append(devicePrefix(it)) }
            code?.let { append(" code=").append(it.name) }
        }
    }

    /** Host side: a refused request, by route template only. */
    fun hostRequest(method: String, path: List<String>, status: Int, code: RemoteErrorCode) = write {
        "remote host http ${word(method)} ${endpoint(path)} status=$status code=${code.name}"
    }

    private inline fun write(line: () -> String) {
        val target = sink ?: return
        try { target(line()) } catch (_: Exception) {
            // Diagnostics never break Remote.
        }
    }

    internal fun devicePrefix(id: String): String = id.filter { it.isLetterOrDigit() || it == '-' }.take(8).ifEmpty { "?" }

    /** Keeps words from the route table and replaces everything else, which could be an ID or name, with `{id}`. */
    internal fun endpoint(path: List<String>): String =
        path.take(6).joinToString("/", prefix = "/api/v1/") { segment -> if (segment in ROUTE_WORDS) segment else "{id}" }

    private fun safeHost(value: String): String = value.filter { it.isLetterOrDigit() || it in ".:-[]%" }.take(64)

    private fun word(value: String): String = value.filter { it.isLetterOrDigit() || it in "._-" }.take(48).ifEmpty { "?" }

    private val ROUTE_WORDS: Set<String> by lazy {
        RemoteRoute.entries.flatMap { it.path.split('/') }
            .filter { it.isNotEmpty() && !it.startsWith("{") && it != "api" && it != "v1" }.toSet()
    }
}
