@file:Suppress("DEPRECATION")

package com.tanos.inami.data.discord

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.tanos.inami.model.DiscordAccount
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** [idToken] is only read once at sign-in for the account's name and is never stored. */
internal data class DiscordTokens(
    val access: String,
    val refresh: String?,
    val expiresAtMs: Long,
    val idToken: String? = null,
)

internal data class PendingSignIn(val state: String, val verifier: String, val createdAtMs: Long)

/** Tokens and the signed-in account, kept only in encrypted storage; nothing here is ever backed up in plain text. */
internal class DiscordCredentialStore(context: Context) {

    private val prefs: SharedPreferences? = runCatching {
        val key = MasterKey.Builder(context, MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.onFailure { Log.w(TAG, "Encrypted storage unavailable; Discord sign-in is off", it) }.getOrNull()

    private val lock = Any()
    private val _account = MutableStateFlow(readAccount())
    val account: StateFlow<DiscordAccount?> = _account.asStateFlow()

    val available: Boolean get() = prefs != null

    fun tokens(): DiscordTokens? = synchronized(lock) {
        val store = prefs ?: return null
        val access = store.getString(KEY_ACCESS, null)?.takeIf(String::isNotBlank) ?: return null
        DiscordTokens(access, store.getString(KEY_REFRESH, null), store.getLong(KEY_EXPIRES_AT, 0L))
    }

    fun saveTokens(tokens: DiscordTokens): Boolean = synchronized(lock) {
        prefs?.edit()
            ?.putString(KEY_ACCESS, tokens.access)
            ?.putString(KEY_REFRESH, tokens.refresh)
            ?.putLong(KEY_EXPIRES_AT, tokens.expiresAtMs)
            ?.commit() == true
    }

    fun saveAccount(account: DiscordAccount) {
        synchronized(lock) {
            prefs?.edit()
                ?.putString(KEY_ID, account.id)
                ?.putString(KEY_USERNAME, account.username)
                ?.putString(KEY_DISPLAY_NAME, account.displayName)
                ?.putString(KEY_AVATAR, account.avatarUrl)
                ?.commit()
        }
        _account.value = account
    }

    fun clear() {
        synchronized(lock) { prefs?.edit()?.clear()?.commit() }
        _account.value = null
    }

    fun savePending(pending: PendingSignIn) {
        synchronized(lock) {
            prefs?.edit()
                ?.putString(KEY_PENDING_STATE, pending.state)
                ?.putString(KEY_PENDING_VERIFIER, pending.verifier)
                ?.putLong(KEY_PENDING_AT, pending.createdAtMs)
                ?.commit()
        }
    }

    /** Returns the waiting sign-in once; a second redirect for the same sign-in finds nothing. */
    fun takePending(): PendingSignIn? = synchronized(lock) {
        val store = prefs ?: return null
        val state = store.getString(KEY_PENDING_STATE, null)
        val verifier = store.getString(KEY_PENDING_VERIFIER, null)
        val createdAt = store.getLong(KEY_PENDING_AT, 0L)
        clearPendingLocked(store)
        if (state.isNullOrBlank() || verifier.isNullOrBlank()) null else PendingSignIn(state, verifier, createdAt)
    }

    fun clearPending() {
        synchronized(lock) { prefs?.let(::clearPendingLocked) }
    }

    private fun clearPendingLocked(store: SharedPreferences) {
        store.edit().remove(KEY_PENDING_STATE).remove(KEY_PENDING_VERIFIER).remove(KEY_PENDING_AT).commit()
    }

    private fun readAccount(): DiscordAccount? {
        val store = prefs ?: return null
        return runCatching {
            if (store.getString(KEY_ACCESS, null).isNullOrBlank()) return null
            DiscordAccount(
                id = store.getString(KEY_ID, null) ?: return null,
                username = store.getString(KEY_USERNAME, null) ?: return null,
                displayName = store.getString(KEY_DISPLAY_NAME, null),
                avatarUrl = store.getString(KEY_AVATAR, null),
            )
        }.getOrNull()
    }

    private companion object {
        const val TAG = "DiscordPresence"
        const val PREFS_NAME = "discord_secure"
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES_AT = "expires_at"
        const val KEY_ID = "user_id"
        const val KEY_USERNAME = "username"
        const val KEY_DISPLAY_NAME = "display_name"
        const val KEY_AVATAR = "avatar_url"
        const val KEY_PENDING_STATE = "pending_state"
        const val KEY_PENDING_VERIFIER = "pending_verifier"
        const val KEY_PENDING_AT = "pending_at"
    }
}
