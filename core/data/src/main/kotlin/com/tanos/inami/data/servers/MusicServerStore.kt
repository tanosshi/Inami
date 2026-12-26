@file:Suppress("DEPRECATION")

package com.tanos.inami.data.servers

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.tanos.inami.common.ApplicationScope
import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.network.servers.MusicServerConnection
import com.tanos.inami.network.servers.MusicServerConnections
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The signed-in servers with their sign-ins, encrypted and left out of backups. */
@Singleton
internal class MusicServerStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope scope: CoroutineScope,
    @Dispatcher(InamiDispatcher.IO) ioDispatcher: CoroutineDispatcher,
) : MusicServerConnections {
    private val preferences: SharedPreferences? by lazy(::open)
    private val state = MutableStateFlow<List<MusicServerConnection>?>(null)

    /** Null until the store has been read. */
    val connections: StateFlow<List<MusicServerConnection>?> = state.asStateFlow()

    init {
        scope.launch(ioDispatcher) { load() }
    }

    override fun find(serverId: String): MusicServerConnection? = load().firstOrNull { it.id == serverId }

    override fun onRejected(connection: MusicServerConnection) = update { servers ->
        // A sign-in that was replaced while its last request was running says nothing about the new one.
        servers.map { if (it == connection) it.copy(needsSignIn = true) else it }
    }

    /** Keeps the place of a server that was signed in to before. */
    fun put(connection: MusicServerConnection) = update { servers ->
        if (servers.any { it.id == connection.id }) {
            servers.map { if (it.id == connection.id) connection else it }
        } else {
            servers + connection
        }
    }

    fun remove(serverId: String) = update { servers -> servers.filterNot { it.id == serverId } }

    @Synchronized
    private fun update(change: (List<MusicServerConnection>) -> List<MusicServerConnection>) {
        val current = load()
        val next = change(current)
        if (next == current) return
        state.value = next
        preferences?.edit { putString(KEY_SERVERS, JSON.encodeToString(SERIALIZER, next)) }
    }

    @Synchronized
    private fun load(): List<MusicServerConnection> = state.value ?: read().also { state.value = it }

    private fun read(): List<MusicServerConnection> = runCatching {
        preferences?.getString(KEY_SERVERS, null)?.let { JSON.decodeFromString(SERIALIZER, it) }
    }.onFailure { Log.w(TAG, "The saved servers couldn't be read: ${it.javaClass.simpleName}") }.getOrNull().orEmpty()

    private fun open(): SharedPreferences? = runCatching {
        val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context,
            PREFERENCES_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.onFailure { Log.w(TAG, "No encrypted storage; servers last until the app closes", it) }.getOrNull()

    private companion object {
        const val TAG = "MusicServers"
        const val PREFERENCES_NAME = "music_servers_secure"
        const val KEY_SERVERS = "servers"
        val JSON = Json { ignoreUnknownKeys = true }
        val SERIALIZER = ListSerializer(MusicServerConnection.serializer())
    }
}
