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

    /** One mode of one device: controlling its player, or playing its library here (D1). */
    data class Remote(val deviceId: String, val mode: RemoteSessionMode = RemoteSessionMode.CONTROL) : BackendKey {
        init {
            requireValidBackendId(deviceId)
        }

        override val value: String get() =
            (if (mode == RemoteSessionMode.PLAY_HERE) PLAY_HERE_PREFIX else REMOTE_PREFIX) + deviceId

        override fun toString(): String = value
    }

    companion object {
        const val LOCAL_PREFIX = "local:"
        const val REMOTE_PREFIX = "remote:"
        const val PLAY_HERE_PREFIX = "remote-play:"

        fun parse(value: String): BackendKey? = when {
            value.startsWith(LOCAL_PREFIX) ->
                value.removePrefix(LOCAL_PREFIX).takeIf(::isValidBackendId)?.let { Local(it) }
            value.startsWith(REMOTE_PREFIX) ->
                value.removePrefix(REMOTE_PREFIX).takeIf(::isValidBackendId)?.let { Remote(it) }
            value.startsWith(PLAY_HERE_PREFIX) ->
                value.removePrefix(PLAY_HERE_PREFIX).takeIf(::isValidBackendId)?.let { Remote(it, RemoteSessionMode.PLAY_HERE) }
            else -> null
        }
    }
}

private fun isValidBackendId(id: String): Boolean = id.isNotEmpty() && id.none(Char::isWhitespace)

private fun requireValidBackendId(id: String) {
    require(isValidBackendId(id)) { "Backend identity must be non-empty and contain no whitespace" }
}

/**
 * CONTROL drives the other device's player. PLAY_HERE plays the other device's library on this device's own
 * player, with audio from this device's copy, a saved copy, a stream from the device, or online (D1).
 */
enum class RemoteSessionMode { CONTROL, PLAY_HERE }
