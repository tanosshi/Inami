package com.tanos.inami.data.impl

import com.tanos.inami.common.Dispatcher
import com.tanos.inami.common.InamiDispatcher
import com.tanos.inami.data.SmartPlaylistRepository
import com.tanos.inami.data.internal.RuleSetJson
import com.tanos.inami.data.internal.SmartQueryCompiler
import com.tanos.inami.data.internal.toSong
import com.tanos.inami.database.SmartPlaylistDao
import com.tanos.inami.database.SmartPlaylistEntity
import com.tanos.inami.model.Playlist
import com.tanos.inami.model.SmartPlaylistRuleSet
import com.tanos.inami.model.Song
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Singleton
internal class SmartPlaylistRepositoryImpl @Inject constructor(
    private val dao: SmartPlaylistDao,
    @Dispatcher(InamiDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SmartPlaylistRepository {

    override fun observeSmartPlaylists(): Flow<List<Playlist>> =
        dao.observeAll().map { entities ->
            entities.map {
                Playlist(
                    id = it.id,
                    name = it.name,
                    createdAtSec = 0L,
                    isSmart = true,
                    trackCount = 0,
                )
            }
        }

    override suspend fun getRuleSet(smartPlaylistId: Long): SmartPlaylistRuleSet? =
        withContext(ioDispatcher) {
            dao.get(smartPlaylistId)?.let { RuleSetJson.decode(it.ruleSetJson) }
        }

    override suspend fun create(name: String, ruleSet: SmartPlaylistRuleSet): Long =
        withContext(ioDispatcher) {
            dao.insert(
                SmartPlaylistEntity(
                    name = name,
                    ruleSetJson = RuleSetJson.encode(ruleSet),
                    limit = ruleSet.limit,
                    sortJson = ruleSet.sortOrder.name,
                ),
            )
        }

    override suspend fun update(smartPlaylistId: Long, name: String, ruleSet: SmartPlaylistRuleSet) =
        withContext(ioDispatcher) {
            dao.update(
                SmartPlaylistEntity(
                    id = smartPlaylistId,
                    name = name,
                    ruleSetJson = RuleSetJson.encode(ruleSet),
                    limit = ruleSet.limit,
                    sortJson = ruleSet.sortOrder.name,
                ),
            )
        }

    override suspend fun delete(smartPlaylistId: Long) = withContext(ioDispatcher) {
        val entity = dao.get(smartPlaylistId) ?: return@withContext
        dao.delete(entity)
    }

    override fun observeMatches(smartPlaylistId: Long): Flow<List<Song>> =
        flowOf(smartPlaylistId).flatMapLatest { id ->
            val entity = dao.get(id) ?: return@flatMapLatest emptyFlow()
            val ruleSet = RuleSetJson.decode(entity.ruleSetJson) ?: return@flatMapLatest emptyFlow()
            dao.runSmartQuery(SmartQueryCompiler.compile(ruleSet)).map { rows -> rows.map { it.toSong() } }
        }

    override fun previewMatches(ruleSet: SmartPlaylistRuleSet): Flow<List<Song>> =
        dao.runSmartQuery(SmartQueryCompiler.compile(ruleSet)).map { rows -> rows.map { it.toSong() } }
}
