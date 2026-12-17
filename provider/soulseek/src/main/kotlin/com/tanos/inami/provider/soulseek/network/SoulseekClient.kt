package com.tanos.inami.provider.soulseek.network

import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import kotlinx.coroutines.flow.Flow

interface SoulseekClient {
    suspend fun login(username: String, password: String): SoulseekLoginResult

    suspend fun warmUp(username: String, password: String)

    suspend fun disconnect()

    fun search(
        username: String,
        password: String,
        query: String,
        limit: Int = 20,
    ): Flow<SoulseekSearchResult>

    suspend fun demoSearch(
        username: String,
        password: String,
        query: String,
        limit: Int = 20,
    ): SoulseekSearchResult

    suspend fun download(
        username: String,
        password: String,
        item: SoulseekSearchItem,
        destFile: java.io.File,
        offset: Long = 0L,
        keepPartial: Boolean = false,
        waitInQueue: Boolean = false,
        onProgress: (bytes: Long, total: Long) -> Unit = { _, _ -> },
    ): SoulseekDownloadResult

    suspend fun stayOnline(username: String, password: String, onOnline: () -> Unit = {})

    fun announceShares()

    suspend fun sendPrivateMessage(username: String, password: String, peer: String, text: String)

    suspend fun joinRoom(username: String, password: String, room: String)

    suspend fun leaveRoom(username: String, password: String, room: String)

    suspend fun sayInRoom(username: String, password: String, room: String, text: String)

    suspend fun requestRoomList(username: String, password: String)

    suspend fun watchUser(username: String, password: String, peer: String)

    fun wishlistSearch(username: String, password: String, query: String, limit: Int = 40): Flow<SoulseekSearchResult>
}
