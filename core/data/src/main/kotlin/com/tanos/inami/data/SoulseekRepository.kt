package com.tanos.inami.data

import com.tanos.inami.model.SoulseekDownloadResult
import com.tanos.inami.model.SoulseekLoginResult
import com.tanos.inami.model.SoulseekRanked
import com.tanos.inami.model.SoulseekSearchItem
import com.tanos.inami.model.SoulseekSearchResult

interface SoulseekRepository {
    fun savedUsername(): String?

    suspend fun login(username: String, password: String): SoulseekLoginResult

    suspend fun logout() = Unit

    suspend fun demoSearch(query: String, limit: Int = 20): SoulseekSearchResult

    suspend fun download(item: SoulseekSearchItem, destTreeUri: String? = null): SoulseekDownloadResult

    fun streamDownload(
        id: String,
        item: SoulseekSearchItem,
        destTreeUri: String? = null,
    ): SoulseekStreamHandle

    suspend fun rankMatches(artist: String, title: String, preferLossless: Boolean): SoulseekRanked
}
