package com.tanos.inami.data

import com.tanos.inami.model.Playlist
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow

interface SmartPlaylistRepository {
    fun observeSmartPlaylists(): Flow<List<Playlist>>

    suspend fun getRuleSet(smartPlaylistId: Long): SmartPlaylistRuleSet?

    suspend fun create(name: String, ruleSet: SmartPlaylistRuleSet): Long

    suspend fun update(smartPlaylistId: Long, name: String, ruleSet: SmartPlaylistRuleSet)

    suspend fun delete(smartPlaylistId: Long)

    fun observeMatches(smartPlaylistId: Long): Flow<List<Song>>

    fun previewMatches(ruleSet: SmartPlaylistRuleSet): Flow<List<Song>>
}
