package com.tanos.inami.remote.session

/**
 * A validated LAN endpoint: host (IPv4, IPv6 or hostname) plus port. Never a URL (FOCUS §57, §92).
 *
 * The constructor re-validates, so every instance is safe for a transport to turn into a request
 * target. Hostnames and IPv6 literals are stored lowercase without brackets.
 */
data class RemoteTarget(val host: String, val port: Int) {
    init {
        require(port in RemoteTargetValidator.PORT_RANGE) { "Remote port must be between 1 and 65535" }
        require(RemoteTargetValidator.isValidHost(host)) { "Remote host must be an IPv4, IPv6 or hostname" }
    }

    val isIpv6: Boolean get() = ':' in host

    /** `host:port`, with IPv6 hosts bracketed. */
    val authority: String get() = if (isIpv6) "[$host]:$port" else "$host:$port"

    override fun toString(): String = authority
}

sealed interface RemoteTargetValidation {
    data class Valid(val target: RemoteTarget) : RemoteTargetValidation

    data class Invalid(val error: RemoteTargetError) : RemoteTargetValidation
}

enum class RemoteTargetError {
    EMPTY,
    CONTAINS_WHITESPACE,
    HAS_SCHEME,
    HAS_USERINFO,
    HAS_PATH,
    HAS_QUERY,
    HAS_FRAGMENT,
    INVALID_HOST,
    MISSING_PORT,
    INVALID_PORT,
}

/**
 * Validates manual connection input. Accepts only a host and a port: no scheme, userinfo, path,
 * query, fragment or inner whitespace. Leading/trailing whitespace from text fields is trimmed.
 * IPv6 zone IDs (`%eth0`) are rejected.
 */
object RemoteTargetValidator {
    val PORT_RANGE: IntRange = 1..65_535

    private const val MAX_HOSTNAME_LENGTH = 253
    private const val MAX_LABEL_LENGTH = 63

    /**
     * Parses combined input such as `192.168.1.82:3001`, `galaxy.local`, `[fe80::1]:3001` or `::1`.
     * [defaultPort] is used when the input carries no port.
     */
    fun parse(input: String, defaultPort: Int? = null): RemoteTargetValidation {
        val text = input.trim()
        if (text.isEmpty()) return invalid(RemoteTargetError.EMPTY)
        forbiddenContent(text)?.let { return invalid(it) }

        val parts = splitHostAndPort(text) ?: return invalid(RemoteTargetError.INVALID_HOST)
        val host = normalizeHost(parts.host, parts.bracketed) ?: return invalid(RemoteTargetError.INVALID_HOST)
        val port = when (val rawPort = parts.port) {
            null -> defaultPort ?: return invalid(RemoteTargetError.MISSING_PORT)
            else -> parsePort(rawPort) ?: return invalid(RemoteTargetError.INVALID_PORT)
        }
        if (port !in PORT_RANGE) return invalid(RemoteTargetError.INVALID_PORT)
        return RemoteTargetValidation.Valid(RemoteTarget(host, port))
    }

    /** Validates separate Host/IP and Port fields (FOCUS §57). */
    fun validate(host: String, port: Int): RemoteTargetValidation {
        val text = host.trim()
        if (text.isEmpty()) return invalid(RemoteTargetError.EMPTY)
        forbiddenContent(text)?.let { return invalid(it) }

        val bracketed = text.startsWith('[') && text.endsWith(']')
        val bare = if (bracketed) text.substring(1, text.length - 1) else text
        if ('[' in bare || ']' in bare) return invalid(RemoteTargetError.INVALID_HOST)
        val normalized = normalizeHost(bare, bracketed) ?: return invalid(RemoteTargetError.INVALID_HOST)
        if (port !in PORT_RANGE) return invalid(RemoteTargetError.INVALID_PORT)
        return RemoteTargetValidation.Valid(RemoteTarget(normalized, port))
    }

    fun isValidHost(host: String): Boolean = host.isNotEmpty() &&
        forbiddenContent(host) == null &&
        normalizeHost(host, bracketed = false) != null

    private fun invalid(error: RemoteTargetError) = RemoteTargetValidation.Invalid(error)

    private fun forbiddenContent(text: String): RemoteTargetError? = when {
        text.any(Char::isWhitespace) -> RemoteTargetError.CONTAINS_WHITESPACE
        "://" in text -> RemoteTargetError.HAS_SCHEME
        '@' in text -> RemoteTargetError.HAS_USERINFO
        '/' in text || '\\' in text -> RemoteTargetError.HAS_PATH
        '?' in text -> RemoteTargetError.HAS_QUERY
        '#' in text -> RemoteTargetError.HAS_FRAGMENT
        else -> null
    }

    private class HostAndPort(val host: String, val port: String?, val bracketed: Boolean)

    private fun splitHostAndPort(text: String): HostAndPort? {
        if (text.startsWith('[')) {
            val end = text.indexOf(']')
            if (end < 0) return null
            val host = text.substring(1, end)
            val rest = text.substring(end + 1)
            return when {
                rest.isEmpty() -> HostAndPort(host, port = null, bracketed = true)
                rest.startsWith(':') -> HostAndPort(host, port = rest.substring(1), bracketed = true)
                else -> null
            }
        }
        if (']' in text) return null
        return when (text.count { it == ':' }) {
            0 -> HostAndPort(text, port = null, bracketed = false)
            1 -> HostAndPort(text.substringBefore(':'), text.substringAfter(':'), bracketed = false)
            // Two or more colons without brackets: a bare IPv6 literal, which cannot carry a port.
            else -> HostAndPort(text, port = null, bracketed = false)
        }
    }

    private fun parsePort(raw: String): Int? {
        if (raw.isEmpty() || raw.length > 5 || raw.any { it !in '0'..'9' }) return null
        return raw.toInt().takeIf { it in PORT_RANGE }
    }

    private fun normalizeHost(raw: String, bracketed: Boolean): String? {
        if (raw.isEmpty()) return null
        if (bracketed || ':' in raw) return raw.lowercase().takeIf(::isIpv6)
        if (raw.all { it in '0'..'9' || it == '.' }) return raw.takeIf(::isIpv4)
        return raw.lowercase().takeIf(::isHostname)
    }

    private fun isIpv4(text: String): Boolean {
        val octets = text.split('.')
        return octets.size == 4 && octets.all { octet ->
            octet.length in 1..3 &&
                octet.all { it in '0'..'9' } &&
                (octet.length == 1 || octet[0] != '0') &&
                octet.toInt() <= 255
        }
    }

    private fun isIpv6(text: String): Boolean {
        if (text.count { it == ':' } < 2) return false
        var literal = text
        val lastColon = text.lastIndexOf(':')
        val tail = text.substring(lastColon + 1)
        if ('.' in tail) {
            // Embedded IPv4 (e.g. ::ffff:192.168.1.82) counts as two 16-bit groups.
            if (!isIpv4(tail)) return false
            literal = text.substring(0, lastColon + 1) + "0:0"
        }
        val compression = literal.indexOf("::")
        if (compression < 0) {
            val groups = literal.split(':')
            return groups.size == 8 && groups.all(::isHexGroup)
        }
        if (literal.indexOf("::", compression + 1) >= 0) return false
        val head = literal.substring(0, compression)
        val rest = literal.substring(compression + 2)
        val headGroups = if (head.isEmpty()) emptyList() else head.split(':')
        val restGroups = if (rest.isEmpty()) emptyList() else rest.split(':')
        val groups = headGroups + restGroups
        return groups.size <= 7 && groups.all(::isHexGroup)
    }

    private fun isHexGroup(group: String): Boolean =
        group.length in 1..4 && group.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    private fun isHostname(text: String): Boolean {
        if (text.length > MAX_HOSTNAME_LENGTH) return false
        return text.split('.').all { label ->
            label.length in 1..MAX_LABEL_LENGTH &&
                label.first() != '-' &&
                label.last() != '-' &&
                label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }
        }
    }
}
