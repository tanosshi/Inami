@file:Suppress("DEPRECATION")

package com.tanos.inami.network.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.IOException
import javax.crypto.AEADBadTagException

/** Preferences encrypted with a key in the Android Keystore. */
object EncryptedStorage {
    private const val TAG = "EncryptedStorage"
    private const val RETRY_DELAY_MS = 100L

    /**
     * Opens [name], and starts it over empty when its content can never be read again; that costs a new sign-in, where
     * keeping it would cost one at every start. Throws when the Keystore itself doesn't work. Blocking.
     */
    fun open(context: Context, name: String): SharedPreferences = openOrStartOver(
        open = { create(context, name) },
        startOver = { context.deleteSharedPreferences(name) },
    )

    internal fun <T> openOrStartOver(open: () -> T, startOver: () -> Unit, pause: () -> Unit = { Thread.sleep(RETRY_DELAY_MS) }): T {
        try {
            return open()
        } catch (error: Exception) {
            Log.w(TAG, "Encrypted storage didn't open, trying again", error)
        }
        // The Keystore also fails for a moment when it is busy, which must not cost anybody a sign-in.
        pause()
        return try {
            open()
        } catch (error: Exception) {
            if (!error.meansUnreadable()) throw error
            Log.w(TAG, "Encrypted storage is unreadable, starting over", error)
            startOver()
            open()
        }
    }

    /** The key doesn't fit the file, or the file holds no key set. A Keystore that is out of order throws neither. */
    private fun Throwable.meansUnreadable(): Boolean =
        generateSequence(this) { it.cause }.take(8).any { it is AEADBadTagException || it is IOException }

    private fun create(context: Context, name: String): SharedPreferences = EncryptedSharedPreferences.create(
        context,
        name,
        MasterKey.Builder(context, MasterKey.DEFAULT_MASTER_KEY_ALIAS).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
}
