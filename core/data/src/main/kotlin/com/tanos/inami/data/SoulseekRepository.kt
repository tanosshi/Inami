package com.tanos.inami.data

import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File

interface SoulseekRepository {
    fun savedUsername(): String?

    /** Username and password, only for moving logins to another phone. */
    fun savedLogin(): Pair<String, String>? = null

    /** The signed-in account name, or null; follows sign-in, sign-out and a login the server stopped accepting. */
    val account: Flow<String?> get() = flow { emit(savedUsername()) }

    suspend fun login(username: String, password: String): SoulseekLoginResult

    suspend fun logout() = Unit

    suspend fun warmUp()

    suspend fun demoSearch(query: String, limit: Int = 20): SoulseekSearchResult

    fun search(query: String, limit: Int = 20): Flow<SoulseekSearchResult> = flow { emit(demoSearch(query, limit)) }

    suspend fun download(item: SoulseekSearchItem, destTreeUri: String? = null): SoulseekDownloadResult

    fun streamCacheFile(name: String, item: SoulseekSearchItem): File

    suspend fun streamTransfer(
        item: SoulseekSearchItem,
        file: File,
        offset: Long,
        onProgress: (bytes: Long, total: Long) -> Unit,
    ): SoulseekDownloadResult

    suspend fun saveStreamedFile(item: SoulseekSearchItem, file: File, destTreeUri: String?): String?

    fun clearStreamCache() = Unit

    /** Fails when Soulseek can't be searched; an empty result means nobody had the song. */
    suspend fun rankMatches(artist: String, title: String, preferLossless: Boolean): SoulseekRanked
}
