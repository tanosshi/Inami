package com.tanos.inami.network.lastfm

import com.tanos.inami.model.LastFmKeySlot
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Picks the key for each request when there are two. Whatever needs the account stays with the key that signed in,
 * because Last.fm refuses a session with any other. Everything else goes to a key that may read.
 */
@Singleton
class LastFmKeyRouter @Inject constructor(
    private val keys: MutableLastFmConfigProvider,
    private val guard: LastFmGuard,
) {
    fun slotFor(method: String): LastFmKeySlot {
        // The token, the page that approves it and the session all have to come from one key.
        if (method == START_SIGN_IN && !keys.signedIn) keys.signInWith(signInSlot())
        return if (belongsToSignIn(method)) keys.signInSlot else readSlot()
    }

    fun slotOf(apiKey: String): LastFmKeySlot? = keys.slotOf(apiKey)

    fun signInSlot(): LastFmKeySlot {
        if (keys.signedIn) return keys.signInSlot
        val able = SLOTS.filter(keys::canSign)
        // A key with Pro loves songs too.
        val best = if (guard.adapting) {
            able.firstOrNull { works(it) && !guard.state.value.health(it).scrobblesOnly } ?: able.firstOrNull(::works)
        } else {
            null
        }
        return best ?: able.firstOrNull() ?: LastFmKeySlot.MAIN
    }

    fun readSlot(): LastFmKeySlot {
        if (!choosing()) return onlySlot()
        // The added key comes first, which takes load off the shared one.
        val preferred = SLOTS.asReversed()
        return preferred.firstOrNull { works(it) && !guard.state.value.health(it).scrobblesOnly }
            ?: preferred.firstOrNull { works(it) && guard.readsMayBeAsked(it) }
            ?: preferred.firstOrNull(::works)
            ?: LastFmKeySlot.MAIN
    }

    fun readKey(): String = keys.credentials(readSlot())?.apiKey.orEmpty()

    fun readsRefused(): Boolean = guard.state.value.health(readSlot()).scrobblesOnly

    /** Another key takes over what [slot] was asked, so its refusal is no reason to pause Last.fm. */
    fun hasSpare(slot: LastFmKeySlot, method: String): Boolean =
        !belongsToSignIn(method) && choosing() && SLOTS.any { it != slot && works(it) }

    private fun choosing(): Boolean = SLOTS.all { keys.credentials(it) != null } && guard.adapting

    private fun onlySlot(): LastFmKeySlot =
        if (keys.credentials(LastFmKeySlot.MAIN) == null && keys.credentials(LastFmKeySlot.ADDED) != null) LastFmKeySlot.ADDED else LastFmKeySlot.MAIN

    private fun works(slot: LastFmKeySlot): Boolean = guard.state.value.health(slot).problem == null

    private companion object {
        const val START_SIGN_IN = "auth.getToken"
        val SLOTS = LastFmKeySlot.entries
    }
}

/** What Last.fm only accepts signed with the shared secret; everything else is answered for the key alone. */
internal fun belongsToSignIn(method: String): Boolean =
    worksWithoutPro(method) || LastFmSigningInterceptor.requiresSessionKey(method)
