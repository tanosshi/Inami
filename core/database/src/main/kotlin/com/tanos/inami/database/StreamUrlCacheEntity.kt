package com.tanos.inami.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

@Entity(
    tableName = "stream_url_cache",
    indices = [Index("expiresAtMillis"), Index("storedAtMillis")],
)
data class StreamUrlCacheEntity(
    @PrimaryKey val sourceUrl: String,
    val url: String,
    val backend: String,
    val mimeType: String?,
    val deliveryMethod: String?,
    val bitrateKbps: Int?,
    val isLossless: Boolean,
    val httpHeadersJson: String,
    val expiresAtMillis: Long,
    val artist: String?,
    val title: String?,
    val durationMs: Long?,
    val thumbnailUrl: String?,
    val resolvedSourceUrl: String?,
    val storedAtMillis: Long,
)

@Dao
interface StreamUrlCacheDao {
    @Query("SELECT * FROM stream_url_cache WHERE sourceUrl = :sourceUrl")
    suspend fun get(sourceUrl: String): StreamUrlCacheEntity?

    @Upsert
    suspend fun upsert(entity: StreamUrlCacheEntity)

    @Query("DELETE FROM stream_url_cache WHERE sourceUrl = :sourceUrl")
    suspend fun delete(sourceUrl: String)

    @Query("DELETE FROM stream_url_cache WHERE expiresAtMillis <= :nowMillis")
    suspend fun deleteExpired(nowMillis: Long)

    @Query(
        """
        DELETE FROM stream_url_cache WHERE sourceUrl NOT IN (
            SELECT sourceUrl FROM stream_url_cache ORDER BY storedAtMillis DESC LIMIT :keep
        )
        """,
    )
    suspend fun trimTo(keep: Int)

    @Query("DELETE FROM stream_url_cache")
    suspend fun clear()
}
