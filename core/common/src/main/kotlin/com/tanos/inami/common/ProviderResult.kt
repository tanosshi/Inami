package com.tanos.inami.common

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.Locale
import kotlinx.coroutines.CancellationException

sealed interface ProviderResult<out T> {
    data class Success<T>(
        val data: T,
        val provider: String,
        val operation: String,
        val fromCache: Boolean = false,
        val durationMs: Long? = null,
    ) : ProviderResult<T>

    data class Empty(
        val provider: String,
        val operation: String,
        val userMessage: String = "No matching result was found.",
        val diagnosticCode: String = "EMPTY",
    ) : ProviderResult<Nothing>

    data class Failure(val details: ProviderFailure) : ProviderResult<Nothing>

    data class Cancelled(
        val provider: String,
        val operation: String,
        val diagnosticCode: String = "CANCELLED",
    ) : ProviderResult<Nothing>
}

enum class ProviderFailureType {
    OFFLINE,
    TIMEOUT,
    RATE_LIMITED,
    AUTHENTICATION_REQUIRED,
    PERMISSION_REQUIRED,
    PROVIDER_UNAVAILABLE,
    INVALID_PROVIDER_RESPONSE,
    INVALID_USER_CONFIGURATION,
    PERMANENT_FAILURE,
    RECOVERABLE_FAILURE,
}

enum class ProviderUserAction {
    RETRY,
    RECONNECT,
    GRANT_PERMISSION,
    CHECK_CONFIGURATION,
    NONE,
}

data class ProviderFailure(
    val provider: String,
    val operation: String,
    val type: ProviderFailureType,
    val retrySafe: Boolean,
    val retryAfterMillis: Long? = null,
    val diagnosticCode: String,
    val userMessage: String,
    val userAction: ProviderUserAction,
    val attempt: Int = 1,
    val maxAttempts: Int = 1,
    val nextRetryAtMillis: Long? = null,
) {
    init {
        require(provider.isNotBlank())
        require(operation.isNotBlank())
        require(retryAfterMillis == null || retryAfterMillis >= 0L)
        require(attempt in 1..maxAttempts)
        require(nextRetryAtMillis == null || retrySafe)
        require(diagnosticCode.matches(DIAGNOSTIC_CODE_PATTERN))
        require(userMessage.isNotBlank())
    }

    private companion object {
        val DIAGNOSTIC_CODE_PATTERN = Regex("[A-Z0-9_]{1,64}")
    }
}

object ProviderFailureMapper {
    fun fromHttpStatus(
        provider: String,
        operation: String,
        statusCode: Int,
        retryAfterMillis: Long? = null,
    ): ProviderResult<Nothing> = when {
        statusCode == 204 || statusCode == 404 -> ProviderResult.Empty(
            provider = provider,
            operation = operation,
            diagnosticCode = "HTTP_$statusCode",
        )
        statusCode == 401 -> failure(
            provider,
            operation,
            ProviderFailureType.AUTHENTICATION_REQUIRED,
            retrySafe = false,
            code = "HTTP_401",
            message = "$provider needs to be connected again.",
            action = ProviderUserAction.RECONNECT,
        )
        statusCode == 403 -> failure(
            provider,
            operation,
            ProviderFailureType.PERMISSION_REQUIRED,
            retrySafe = false,
            code = "HTTP_403",
            message = "$provider denied access. Check the account permissions.",
            action = ProviderUserAction.GRANT_PERMISSION,
        )
        statusCode == 408 -> failure(
            provider,
            operation,
            ProviderFailureType.TIMEOUT,
            retrySafe = true,
            code = "HTTP_408",
            message = "$provider took too long to respond.",
            action = ProviderUserAction.RETRY,
        )
        statusCode == 429 -> failure(
            provider,
            operation,
            ProviderFailureType.RATE_LIMITED,
            retrySafe = true,
            retryAfterMillis = retryAfterMillis,
            code = "HTTP_429",
            message = "$provider is limiting requests. Try again later.",
            action = ProviderUserAction.RETRY,
        )
        statusCode in 500..599 -> failure(
            provider,
            operation,
            ProviderFailureType.PROVIDER_UNAVAILABLE,
            retrySafe = true,
            retryAfterMillis = retryAfterMillis,
            code = "HTTP_$statusCode",
            message = "$provider is temporarily unavailable.",
            action = ProviderUserAction.RETRY,
        )
        statusCode in 400..499 -> failure(
            provider,
            operation,
            ProviderFailureType.PERMANENT_FAILURE,
            retrySafe = false,
            code = "HTTP_$statusCode",
            message = "$provider couldn't complete this request.",
            action = ProviderUserAction.NONE,
        )
        else -> failure(
            provider,
            operation,
            ProviderFailureType.INVALID_PROVIDER_RESPONSE,
            retrySafe = false,
            code = "HTTP_INVALID_STATUS",
            message = "$provider returned an invalid response.",
            action = ProviderUserAction.NONE,
        )
    }

    fun fromThrowable(
        provider: String,
        operation: String,
        error: Throwable,
    ): ProviderResult<Nothing> = when (error) {
        is CancellationException -> ProviderResult.Cancelled(provider, operation)
        is SocketTimeoutException -> failure(
            provider,
            operation,
            ProviderFailureType.TIMEOUT,
            retrySafe = true,
            code = "IO_TIMEOUT",
            message = "$provider took too long to respond.",
            action = ProviderUserAction.RETRY,
        )
        is UnknownHostException, is NoRouteToHostException -> failure(
            provider,
            operation,
            ProviderFailureType.OFFLINE,
            retrySafe = true,
            code = "IO_OFFLINE",
            message = "No network connection. Saved data is still available.",
            action = ProviderUserAction.RETRY,
        )
        is ConnectException -> failure(
            provider,
            operation,
            ProviderFailureType.PROVIDER_UNAVAILABLE,
            retrySafe = true,
            code = "IO_CONNECT",
            message = "$provider couldn't be reached.",
            action = ProviderUserAction.RETRY,
        )
        is SecurityException -> failure(
            provider,
            operation,
            ProviderFailureType.PERMISSION_REQUIRED,
            retrySafe = false,
            code = "SECURITY_PERMISSION",
            message = "Permission is required to complete this request.",
            action = ProviderUserAction.GRANT_PERMISSION,
        )
        is IllegalArgumentException -> failure(
            provider,
            operation,
            ProviderFailureType.INVALID_USER_CONFIGURATION,
            retrySafe = false,
            code = "INVALID_CONFIGURATION",
            message = "Check the provider configuration.",
            action = ProviderUserAction.CHECK_CONFIGURATION,
        )
        is IOException -> failure(
            provider,
            operation,
            ProviderFailureType.RECOVERABLE_FAILURE,
            retrySafe = true,
            code = "IO_${error.javaClass.simpleName.toDiagnosticCode()}",
            message = "$provider couldn't complete the request.",
            action = ProviderUserAction.RETRY,
        )
        else -> failure(
            provider,
            operation,
            ProviderFailureType.PERMANENT_FAILURE,
            retrySafe = false,
            code = "UNEXPECTED_${error.javaClass.simpleName.toDiagnosticCode()}",
            message = "$provider couldn't complete the request.",
            action = ProviderUserAction.NONE,
        )
    }

    fun invalidResponse(
        provider: String,
        operation: String,
        diagnosticCode: String = "INVALID_RESPONSE",
    ): ProviderResult.Failure = failure(
        provider,
        operation,
        ProviderFailureType.INVALID_PROVIDER_RESPONSE,
        retrySafe = false,
        code = diagnosticCode.toDiagnosticCode(),
        message = "$provider returned data Inami couldn't read.",
        action = ProviderUserAction.NONE,
    )

    private fun failure(
        provider: String,
        operation: String,
        type: ProviderFailureType,
        retrySafe: Boolean,
        code: String,
        message: String,
        action: ProviderUserAction,
        retryAfterMillis: Long? = null,
    ) = ProviderResult.Failure(
        ProviderFailure(
            provider = provider,
            operation = operation,
            type = type,
            retrySafe = retrySafe,
            retryAfterMillis = retryAfterMillis,
            diagnosticCode = code.toDiagnosticCode(),
            userMessage = message,
            userAction = action,
        ),
    )
}

object ProviderDiagnostics {
    /** The key may be part of a longer name such as access_token, and both sides may be quoted as in JSON. */
    private val sensitiveAssignment = Regex(
        """(?i)((?<![\w-])[\w-]*?(?:token|api[_-]?key|secret|password|passphrase|session(?:[_-]?(?:key|id))?)\b["']?\s*[:=]\s*["']?)([^,\s;"'&]+)""",
    )

    /** These hold several values with spaces and semicolons in between, so everything up to the end of the line goes. */
    private val sensitiveHeader = Regex("""(?i)\b((?:proxy-)?authorization|(?:set-)?cookies?)\b(["']?\s*[:=]\s*)[^\r\n]+""")
    private val bearer = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]+""")
    private val queryValue = Regex("""([?&][^=\s&]+)=([^&\s]+)""")
    private val url = Regex("""https?://[^\s,;]+""", RegexOption.IGNORE_CASE)

    private val eMail = Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+")
    private val accountName = Regex("(?i)\\b(user(?:_?name)?\\s*[:=]\\s*)[^,\\s;)]+")

    /** [redact], and without account names and e-mail addresses too. */
    fun withoutPersonalData(value: String): String = redact(value).replace(eMail, "<e-mail>").replace(accountName, "$1<name>")

    fun redact(value: String): String = value
        .replace(sensitiveHeader, "$1$2<redacted>")
        .replace(bearer, "Bearer <redacted>")
        .replace(url) { match -> redactUrl(match.value) }
        .replace(sensitiveAssignment, "$1<redacted>")
        .replace(queryValue, "$1=<redacted>")

    fun redactUrl(value: String): String = runCatching {
        val uri = URI(value)
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return@runCatching "<redacted-url>"
        val host = uri.host?.lowercase(Locale.US) ?: return@runCatching "<redacted-url>"
        val port = uri.port.takeIf { it >= 0 }?.let { ":$it" }.orEmpty()
        "$scheme://$host$port/…"
    }.getOrDefault("<redacted-url>")
}

private fun String.toDiagnosticCode(): String = uppercase(Locale.US)
    .replace(Regex("[^A-Z0-9]+"), "_")
    .trim('_')
    .take(64)
    .ifBlank { "UNKNOWN" }
