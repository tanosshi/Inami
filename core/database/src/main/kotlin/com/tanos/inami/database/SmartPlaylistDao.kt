package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import com.tanos.inami.model.SmartPlaylistRuleSet
import kotlinx.coroutines.flow.Flow

@Dao
interface SmartPlaylistDao {
    @Query("SELECT * FROM smart_playlists ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SmartPlaylistEntity>>

    @Query("SELECT * FROM smart_playlists WHERE id = :id")
    suspend fun get(id: Long): SmartPlaylistEntity?

    @Insert
    suspend fun insert(entity: SmartPlaylistEntity): Long

    @Update
    suspend fun update(entity: SmartPlaylistEntity)

    @Delete
    suspend fun delete(entity: SmartPlaylistEntity)

    @RawQuery(observedEntities = [SongEntity::class])
    fun runSmartQuery(query: SupportSQLiteQuery): Flow<List<SongEntity>>

    fun runRuleSet(ruleSet: SmartPlaylistRuleSet): Flow<List<SongEntity>> =
        runSmartQuery(SmartQueryCompiler.compile(ruleSet))
}
