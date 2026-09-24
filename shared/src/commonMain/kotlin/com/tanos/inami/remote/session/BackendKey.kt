package com.tanos.inami.remote.session

/**
 * Stable identity of the backend the shared UI is bound to (FOCUS §76).
 *
 * Derived only from installation/device IDs, never from display names or addresses, so renaming a
 * device or rediscovering it at a new IP keeps the same key, cache namespace and pairing.
 */
sealed interface BackendKey {
    val value: String

    data class Local(val installationId: String) : BackendKey {
        init {
            requireValidBackendId(installationId)
        }

        override val value: String get() = LOCAL_PREFIX + installationId

        override fun toString(): String = value
    }

    data class Remote(val deviceId: String) : BackendKey {
        init {
            requireValidBackendId(deviceId)
        }

        override val value: String get() = REMOTE_PREFIX + deviceId

        override fun toString(): String = value
    }

    companion object {
        const val LOCAL_PREFIX = "local:"
        const val REMOTE_PREFIX = "remote:"

        fun parse(value: String): BackendKey? = when {
            value.startsWith(LOCAL_PREFIX) ->
                value.removePrefix(LOCAL_PREFIX).takeIf(::isValidBackendId)?.let { Local(it) }
            value.startsWith(REMOTE_PREFIX) ->
                value.removePrefix(REMOTE_PREFIX).takeIf(::isValidBackendId)?.let { Remote(it) }
            else -> null
        }
    }
}

private fun isValidBackendId(id: String): Boolean = id.isNotEmpty() && id.none(Char::isWhitespace)

private fun requireValidBackendId(id: String) {
    require(isValidBackendId(id)) { "Backend identity must be non-empty and contain no whitespace" }
}
