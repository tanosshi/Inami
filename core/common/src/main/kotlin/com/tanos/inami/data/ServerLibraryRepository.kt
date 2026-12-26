package com.tanos.inami.data

import com.tanos.inami.model.ServerLibraryMode
import com.tanos.inami.model.ServerLibraryStatus
import kotlinx.coroutines.flow.Flow

/**
 * Puts the music of the user's own servers and of Taildrive into the library as online songs, next to the files on
 * this device. A source is a server's id or [TAILDRIVE].
 */
interface ServerLibraryRepository {
    fun observe(sourceId: String): Flow<ServerLibraryStatus>

    /** The sources that are part of the library, or still leaving it, by their id. */
    fun observeAll(): Flow<Map<String, ServerLibraryStatus>>

    /** Switching off takes the source's songs out again, except those in playlists. */
    fun setMode(sourceId: String, mode: ServerLibraryMode)

    fun syncNow(sourceId: String)

    /** Follows the saved servers and brings what is older than a day up to date. */
    fun start()

    companion object {
        const val TAILDRIVE = "taildrive"
    }
}
