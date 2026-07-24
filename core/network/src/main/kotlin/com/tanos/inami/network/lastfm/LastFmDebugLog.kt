package com.tanos.inami.network.lastfm

import android.util.Log
import com.tanos.inami.common.ProviderDiagnostics
import java.util.concurrent.atomic.AtomicLong

object LastFmDebugLog {
    private const val TAG = "InamiLastFm"
    private const val MAX_BODY_CHARS = 12_000
    private val sequence = AtomicLong(0L)

    private val sensitiveJsonValue = Regex(
        pattern = """(?i)(\"(?:key|token|api_key|api_sig|sk|password|sharedSecret|sessionKey)\"\s*:\s*\")(.*?)(\")""",
    )
    private val sensitiveQueryValue = Regex(
        pattern = """(?i)([?&](?:token|api_key|api_sig|sk|password)=)([^&]*)""",
    )
    private val apiErrorCode = Regex("""\"error\"\s*:\s*(\d+)""")
    private val apiErrorMessage = Regex("""\"message\"\s*:\s*\"((?:\\.|[^\"])*)\"""")

    data class ApiError(val code: Int, val message: String)

    fun d(stage: String, message: String) {
        runCatching { Log.d(TAG, line(stage, ProviderDiagnostics.redact(message))) }
    }

    fun i(stage: String, message: String) {
        runCatching { Log.i(TAG, line(stage, ProviderDiagnostics.redact(message))) }
    }

    fun w(stage: String, message: String, error: Throwable? = null) {
        runCatching {
            if (error == null) Log.w(TAG, line(stage, ProviderDiagnostics.redact(message)))
            else Log.w(TAG, line(stage, ProviderDiagnostics.redact("$message | ${describe(error)}")))
        }
    }

    fun e(stage: String, message: String, error: Throwable? = null) {
        runCatching {
            if (error == null) Log.e(TAG, line(stage, ProviderDiagnostics.redact(message)))
            else Log.e(TAG, line(stage, ProviderDiagnostics.redact("$message | ${describe(error)}")))
        }
    }

    fun safeParams(params: Map<String, String>): String =
        params.toSortedMap().entries.joinToString(prefix = "{", postfix = "}") { (key, value) ->
            val shown = when (key.lowercase()) {
                "token", "api_sig", "sk", "password" -> redacted(value)
                "api_key" -> fingerprint(value)
                else -> ProviderDiagnostics.redact(value).take(300)
            }
            "$key=$shown"
        }

    fun safeBody(body: String): String {
        val redactedJson = sensitiveJsonValue.replace(body) { match ->
            match.groupValues[1] + "<redacted>" + match.groupValues[3]
        }
        val redactedQuery = sensitiveQueryValue.replace(redactedJson) { match ->
            match.groupValues[1] + "<redacted>"
        }
        val safe = ProviderDiagnostics.redact(redactedQuery)
        return safe.take(MAX_BODY_CHARS).let {
            if (safe.length > MAX_BODY_CHARS) "$it…<truncated>" else it
        }
    }

    fun parseApiError(body: String): ApiError? {
        val code = apiErrorCode.find(body)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return null
        val message = apiErrorMessage.find(body)?.groupValues?.getOrNull(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\n", " ")
            ?.ifBlank { "Unknown Last.fm error" }
            ?: "Unknown Last.fm error"
        return ApiError(code, message)
    }

    fun fingerprint(value: String): String = when {
        value.isBlank() -> "<empty>"
        value.length <= 8 -> "<set len=${value.length}>"
        else -> "<set len=${value.length} …${value.takeLast(4)}>"
    }

    fun redacted(value: String): String =
        if (value.isBlank()) "<empty>" else "<redacted len=${value.length}>"

    fun describe(error: Throwable): String {
        val chain = generateSequence(error) { it.cause }
            .take(5)
            .joinToString(" <- ") { cause ->
                val name = cause::class.java.simpleName.ifBlank { cause::class.java.name }
                val message = cause.message?.replace('\n', ' ')?.take(500)
                if (message.isNullOrBlank()) name else "$name: $message"
            }
        return chain.ifBlank { error::class.java.name }
    }

    private fun line(stage: String, message: String): String {
        val id = sequence.incrementAndGet()
        return "#$id [$stage] [${Thread.currentThread().name}] $message"
    }
}
