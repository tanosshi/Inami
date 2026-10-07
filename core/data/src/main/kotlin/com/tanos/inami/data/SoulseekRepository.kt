package com.tanos.inami.data

import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

interface SoulseekRepository {
    fun savedUsername(): String?

    suspend fun login(username: String, password: String): SoulseekLoginResult

    suspend fun logout() = Unit

    suspend fun demoSearch(query: String, limit: Int = 20): SoulseekSearchResult

    fun search(query: String, limit: Int = 20): Flow<SoulseekSearchResult> = flow { emit(demoSearch(query, limit)) }

    suspend fun download(item: SoulseekSearchItem, destTreeUri: String? = null): SoulseekDownloadResult

    fun streamDownload(
        id: String,
        item: SoulseekSearchItem,
        destTreeUri: String? = null,
    ): SoulseekStreamHandle

    fun clearStreamCache() = Unit

    suspend fun rankMatches(artist: String, title: String, preferLossless: Boolean): SoulseekRanked
}
