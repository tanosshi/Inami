package com.tanos.inami.network.lastfm

data class LastFmConfig(
    val apiKey: String,
    val sharedSecret: String,
    val sessionKey: String? = null,
) {
    val isConfigured: Boolean get() = apiKey.isNotBlank() && sharedSecret.isNotBlank()

    companion object {
        val EMPTY = LastFmConfig(apiKey = "", sharedSecret = "")
    }
}

fun interface LastFmConfigProvider {
    fun current(): LastFmConfig
}

class MutableLastFmConfigProvider(
    apiKey: String,
    sharedSecret: String,
) : LastFmConfigProvider {
    private val apiKey = apiKey.trim()
    private val sharedSecret = sharedSecret.trim()

    @Volatile
    private var sessionKey: String? = null

    init {
        LastFmDebugLog.i(
            stage = "config",
            message = "Config provider created: configured=${this.apiKey.isNotBlank() && this.sharedSecret.isNotBlank()}, " +
                "apiKey=${LastFmDebugLog.fingerprint(this.apiKey)}, " +
                "sharedSecretSet=${this.sharedSecret.isNotBlank()} length=${this.sharedSecret.length}",
        )
    }

    override fun current(): LastFmConfig =
        LastFmConfig(
            apiKey = apiKey,
            sharedSecret = sharedSecret,
            sessionKey = sessionKey,
        )

    fun updateSessionKey(value: String?) {
        val normalized = value?.trim()?.takeIf(String::isNotEmpty)
        sessionKey = normalized
        LastFmDebugLog.d(
            stage = "config",
            message = "Session key changed: present=${normalized != null}, length=${normalized?.length ?: 0}",
        )
    }
}
