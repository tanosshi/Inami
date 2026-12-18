package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "lastfm_history_imports",
    indices = [Index(value = ["accountHash"], unique = true)],
    primaryKeys = ["username"],
)
data class LastFmHistoryImportEntity(
    val username: String,
    val accountHash: String,
    val state: String,
    val formatVersion: Int,
    val generation: Long,
    val startedAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val snapshotUpperEpochSec: Long?,
    val expectedTotal: Long?,
    val downloadedCount: Long,
    val newestStoredEpochSec: Long?,
    val oldestStoredEpochSec: Long?,
    val backwardCursorEpochSec: Long?,
    val completedChunkCount: Int,
    val currentStagingCount: Int,
    val storedBytes: Long,
    val networkPolicy: String,
    val retryCount: Int,
    val retryAtEpochMs: Long?,
    val lastProviderError: String?,
    val lastSuccessfulRequestAtEpochMs: Long?,
    val completedAtEpochMs: Long?,
)

@Entity(
    tableName = "lastfm_history_chunks",
    indices = [
        Index(value = ["accountHash"]),
        Index(value = ["username", "minimumTimestampEpochSec"]),
        Index(value = ["username", "maximumTimestampEpochSec"]),
    ],
    primaryKeys = ["username", "generation", "chunkIndex"],
)
data class LastFmHistoryChunkEntity(
    val username: String,
    val accountHash: String,
    val generation: Long,
    val chunkIndex: Int,
    val fileName: String,
    val formatVersion: Int,
    val recordCount: Int,
    val minimumTimestampEpochSec: Long,
    val maximumTimestampEpochSec: Long,
    val firstCursorEpochSec: Long?,
    val lastCursorEpochSec: Long?,
    val compressedBytes: Long,
    val sha256: String,
    val createdAtEpochMs: Long,
    val aggregateVersion: Int,
    val finalized: Boolean,
)

@Entity(
    tableName = "lastfm_history_staging",
    indices = [
        Index(value = ["username", "generation", "eventKey"], unique = true),
        Index(value = ["username", "generation", "timestampEpochSec"]),
    ],
    primaryKeys = ["username", "generation", "requestSequence", "recordSequence"],
)
data class LastFmHistoryStagingEntity(
    val username: String,
    val generation: Long,
    val requestSequence: Long,
    val recordSequence: Int,
    val eventKey: String,
    val timestampEpochSec: Long,
    val title: String,
    val artist: String,
    val album: String?,
    val trackMbid: String?,
    val artistMbid: String?,
    val albumMbid: String?,
    val lastFmUrl: String?,
    val loved: Boolean,
)

@Entity(
    tableName = "lastfm_track_aggregates",
    indices = [
        Index(value = ["username"]),
        Index(value = ["username", "lastScrobbleEpochSec"]),
        Index(value = ["username", "totalScrobbles"]),
        Index(value = ["username", "artistKey"]),
    ],
    primaryKeys = ["username", "trackKey"],
)
data class LastFmTrackAggregateEntity(
    val username: String,
    val trackKey: String,
    val artistKey: String,
    val displayTitle: String,
    val displayArtist: String,
    val displayAlbum: String?,
    val trackMbid: String?,
    val artistMbid: String?,
    val totalScrobbles: Long,
    val firstScrobbleEpochSec: Long,
    val lastScrobbleEpochSec: Long,
    val lovedEver: Boolean,
    val activeDayCount: Int,
    val activeWeekCount: Int,
    val activeMonthCount: Int,
    val peak30DayPlays: Int,
    val peak90DayPlays: Int,
    val medianActiveGapDays: Double,
    val recent90DayPlays: Int,
    val recent180DayPlays: Int,
    val aggregateVersion: Int,
)

@Entity(
    tableName = "lastfm_track_buckets",
    indices = [Index(value = ["username", "trackKey", "period"])],
    primaryKeys = ["username", "trackKey", "period", "bucketStart"],
)
data class LastFmTrackBucketEntity(
    val username: String,
    val trackKey: String,
    val period: String,
    val bucketStart: Long,
    val playCount: Int,
)

@Entity(
    tableName = "music_mercy_feedback",
    indices = [Index(value = ["username", "lastShownEpochSec"])],
    primaryKeys = ["username", "trackKey"],
)
data class MusicMercyFeedbackEntity(
    val username: String,
    val trackKey: String,
    val blocked: Boolean,
    val dismissedUntilEpochSec: Long?,
    val lastShownEpochSec: Long?,
    val dismissalCount: Int,
)

@Entity(
    tableName = "music_mercy_state",
    primaryKeys = ["username", "selectionDayEpochDay"],
)
data class MusicMercyStateEntity(
    val username: String,
    val selectionDayEpochDay: Long,
    val selectionSeed: Long,
    val selectedTrackKeysJson: String,
    val aggregateVersion: Int,
    val generatedAtEpochMs: Long,
)

data class LastFmScrobbleTimeRow(val eventKey: String, val timestampEpochSec: Long)
