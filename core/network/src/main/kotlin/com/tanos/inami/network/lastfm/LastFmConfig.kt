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
    private val keyStore: LastFmKeyStore? = null,
) : LastFmConfigProvider {
    private val apiKey = apiKey.trim()
    private val sharedSecret = sharedSecret.trim()
    private val ownKeyLock = Any()

    @Volatile
    private var sessionKey: String? = null

    @Volatile
    private var ownKeyLoaded = keyStore == null

    @Volatile
    private var ownKey: LastFmCredentials? = null

    init {
        LastFmDebugLog.i(
            stage = "config",
            message = "Config provider created: builtInConfigured=${this.apiKey.isNotBlank() && this.sharedSecret.isNotBlank()}, " +
                "apiKey=${LastFmDebugLog.fingerprint(this.apiKey)}, " +
                "sharedSecretSet=${this.sharedSecret.isNotBlank()} length=${this.sharedSecret.length}",
        )
    }

    override fun current(): LastFmConfig {
        val own = ownCredentials()
        return LastFmConfig(
            apiKey = own?.apiKey ?: apiKey,
            sharedSecret = own?.sharedSecret ?: sharedSecret,
            sessionKey = sessionKey,
        )
    }

    fun ownCredentials(): LastFmCredentials? {
        if (!ownKeyLoaded) {
            synchronized(ownKeyLock) {
                if (!ownKeyLoaded) {
                    ownKey = keyStore?.read()
                    ownKeyLoaded = true
                }
            }
        }
        return ownKey
    }

    fun saveOwnKey(credentials: LastFmCredentials): Boolean = synchronized(ownKeyLock) {
        val store = keyStore ?: return false
        val trimmed = LastFmCredentials(credentials.apiKey.trim(), credentials.sharedSecret.trim())
        if (!store.save(trimmed)) return false
        ownKey = trimmed
        ownKeyLoaded = true
        LastFmDebugLog.i("config", "Own API key saved: apiKey=${LastFmDebugLog.fingerprint(trimmed.apiKey)}")
        true
    }

    fun clearOwnKey() = synchronized(ownKeyLock) {
        keyStore?.clear()
        ownKey = null
        ownKeyLoaded = true
        LastFmDebugLog.i("config", "Own API key removed; using the built-in key")
    }

    fun updateSessionKey(value: String?) {
        val normalized = value?.trim()?.takeIf(String::isNotEmpty)
        sessionKey = normalized
        LastFmDebugLog.d(
            stage = "config",
            message = "Session key changed: present=${normalized != null}, length=${normalized?.length ?: 0}",
        )
    }
}
