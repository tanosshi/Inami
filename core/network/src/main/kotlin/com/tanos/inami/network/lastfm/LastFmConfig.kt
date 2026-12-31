package com.tanos.inami.network.lastfm

import com.tanos.inami.model.LastFmKeySlot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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

interface LastFmConfigProvider {
    /** The key that signs in, with the session made with it. */
    fun current(): LastFmConfig

    fun current(slot: LastFmKeySlot): LastFmConfig
}

class MutableLastFmConfigProvider(
    apiKey: String,
    sharedSecret: String,
    private val keyStore: LastFmKeyStore? = null,
) : LastFmConfigProvider {
    private val builtIn = LastFmCredentials(apiKey.trim(), sharedSecret.trim())
        .takeIf { it.apiKey.isNotBlank() && it.sharedSecret.isNotBlank() }
    private val lock = Any()
    private val _revision = MutableStateFlow(0)

    /** Moves on whenever a key, or which of them signs in, changed. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    @Volatile
    private var sessionKey: String? = null

    @Volatile
    private var stored: LastFmStoredKeys? = null

    init {
        LastFmDebugLog.i(
            stage = "config",
            message = "Config provider created: builtInConfigured=${builtIn != null}, " +
                "apiKey=${LastFmDebugLog.fingerprint(builtIn?.apiKey.orEmpty())}",
        )
    }

    val signedIn: Boolean get() = sessionKey != null

    val signInSlot: LastFmKeySlot
        get() = when {
            !canSign(LastFmKeySlot.ADDED) -> LastFmKeySlot.MAIN
            !canSign(LastFmKeySlot.MAIN) -> LastFmKeySlot.ADDED
            else -> keys().signIn
        }

    override fun current(): LastFmConfig = current(signInSlot)

    override fun current(slot: LastFmKeySlot): LastFmConfig {
        val key = credentials(slot) ?: return LastFmConfig.EMPTY
        return LastFmConfig(key.apiKey, key.sharedSecret, sessionKey.takeIf { slot == signInSlot })
    }

    fun credentials(slot: LastFmKeySlot): LastFmCredentials? = when (slot) {
        LastFmKeySlot.MAIN -> keys().own ?: builtIn
        LastFmKeySlot.ADDED -> keys().added
    }

    fun canSign(slot: LastFmKeySlot): Boolean = credentials(slot)?.canSign == true

    fun ownCredentials(): LastFmCredentials? = keys().own

    fun slotOf(apiKey: String): LastFmKeySlot? = LastFmKeySlot.entries.firstOrNull { credentials(it)?.apiKey == apiKey }

    fun save(slot: LastFmKeySlot, credentials: LastFmCredentials): Boolean = change("key saved to $slot") { keys ->
        when {
            slot == LastFmKeySlot.ADDED -> keys.copy(added = credentials)
            // The added key became the main one, and a session made with it stays good.
            keys.added?.apiKey == credentials.apiKey -> LastFmStoredKeys(own = credentials)
            else -> keys.copy(own = credentials)
        }
    }

    fun clearOwnKey(): Boolean = change("own key removed") { it.copy(own = null) }

    fun removeAddedKey(): Boolean = change("added key removed") { it.copy(added = null, signIn = LastFmKeySlot.MAIN) }

    /** Only while nobody is signed in: a session is refused with any other key than its own. */
    fun signInWith(slot: LastFmKeySlot) {
        if (keys().signIn != slot) change("signing in with $slot") { it.copy(signIn = slot) }
    }

    fun updateSessionKey(value: String?) {
        val normalized = value?.trim()?.takeIf(String::isNotEmpty)
        sessionKey = normalized
        _revision.update { it + 1 }
        LastFmDebugLog.d(
            stage = "config",
            message = "Session key changed: present=${normalized != null}, length=${normalized?.length ?: 0}",
        )
    }

    private fun keys(): LastFmStoredKeys = stored ?: synchronized(lock) {
        stored ?: (keyStore?.read() ?: LastFmStoredKeys()).also { stored = it }
    }

    private fun change(what: String, transform: (LastFmStoredKeys) -> LastFmStoredKeys): Boolean {
        synchronized(lock) {
            val next = transform(keys())
            if (keyStore?.save(next) != true) return false
            stored = next
        }
        _revision.update { it + 1 }
        LastFmDebugLog.i("config", "Last.fm keys changed: $what")
        return true
    }
}
