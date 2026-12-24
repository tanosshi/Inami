package com.tanos.inami.database

import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase


val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE songs ADD COLUMN trackGainDb REAL")
        db.execSQL("ALTER TABLE songs ADD COLUMN albumGainDb REAL")
    }
}

val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN listeners INTEGER")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN popularity REAL")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN trackSmallInfo TEXT")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN trackBigInfo TEXT")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN artistImageUrl TEXT")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN artistImageSource TEXT")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN wikidataId TEXT")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN tumblrUrl TEXT")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN bandcampUrl TEXT")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN commentsJson TEXT")
    }
}

val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN normalTrackDurationMs INTEGER")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN lyricsOrigin TEXT")
    }
}

val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS provider_comments (
                songId INTEGER NOT NULL,
                provider TEXT NOT NULL,
                commentsJson TEXT NOT NULL,
                fetchedAtEpochMs INTEGER NOT NULL,
                PRIMARY KEY(songId, provider)
            )
            """.trimIndent(),
        )
    }
}

val MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS playlist_import_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                playlistId INTEGER NOT NULL,
                sourceName TEXT NOT NULL,
                importedAtSec INTEGER NOT NULL,
                FOREIGN KEY(playlistId) REFERENCES playlists(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_playlist_import_logs_playlistId ON playlist_import_logs(playlistId)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS playlist_import_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                importLogId INTEGER NOT NULL,
                sourceEntry TEXT NOT NULL,
                matchedSongId INTEGER,
                matchedTitle TEXT,
                matchedArtist TEXT,
                matchScore REAL,
                position INTEGER NOT NULL,
                FOREIGN KEY(importLogId) REFERENCES playlist_import_logs(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_import_items_importLogId ON playlist_import_items(importLogId)")
    }
}

val MIGRATION_6_7: Migration = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE songs ADD COLUMN dateDeletedSec INTEGER")
    }
}

val MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE playlist_songs ADD COLUMN addedAtSec INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cross_sync_playlist_links (
                localPlaylistId INTEGER NOT NULL,
                provider TEXT NOT NULL,
                remotePlaylistId TEXT NOT NULL,
                createdAtSec INTEGER NOT NULL,
                lastSyncedAtSec INTEGER,
                primarySource TEXT NOT NULL,
                missingTrackPolicy TEXT NOT NULL,
                PRIMARY KEY(localPlaylistId, provider),
                FOREIGN KEY(localPlaylistId) REFERENCES playlists(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_cross_sync_playlist_links_provider_remotePlaylistId " +
                "ON cross_sync_playlist_links(provider, remotePlaylistId)",
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cross_sync_remote_items (
                provider TEXT NOT NULL,
                remotePlaylistId TEXT NOT NULL,
                remoteTrackId TEXT NOT NULL,
                position INTEGER NOT NULL,
                addedAtSec INTEGER NOT NULL,
                sourceUrl TEXT NOT NULL,
                title TEXT NOT NULL,
                artist TEXT,
                durationMs INTEGER NOT NULL,
                thumbnailUrl TEXT,
                PRIMARY KEY(provider, remotePlaylistId, remoteTrackId)
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_cross_sync_remote_items_provider_remotePlaylistId_position " +
                "ON cross_sync_remote_items(provider, remotePlaylistId, position)",
        )
    }
}

val MIGRATION_8_9: Migration = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        migrateCrossSyncPlaylistLinks(db)
        migrateCrossSyncRemoteItems(db)
    }
}

val MIGRATION_9_10: Migration = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE playlists ADD COLUMN customArtworkUri TEXT")
    }
}

val MIGRATION_10_11: Migration = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE cross_sync_playlist_links ADD COLUMN autoLinked INTEGER NOT NULL DEFAULT 0",
        )
    }
}

val MIGRATION_11_12: Migration = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE songs ADD COLUMN isUnavailable INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_12_13: Migration = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN translatedLyrics TEXT")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN translatedLang TEXT")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN translationProvider TEXT")
    }
}

val MIGRATION_13_14: Migration = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE songs ADD COLUMN duplicateOfId INTEGER")
    }
}

val MIGRATION_14_15: Migration = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS telemetry_counters (
                category TEXT NOT NULL,
                `key` TEXT NOT NULL,
                value INTEGER NOT NULL,
                PRIMARY KEY(category, `key`)
            )
            """.trimIndent(),
        )
    }
}

val MIGRATION_15_16: Migration = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS lyrics_search_index (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                word TEXT NOT NULL,
                songId INTEGER NOT NULL,
                lineNumber INTEGER NOT NULL,
                lineText TEXT NOT NULL,
                FOREIGN KEY(songId) REFERENCES songs(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_lyrics_search_index_word ON lyrics_search_index(word)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_lyrics_search_index_songId ON lyrics_search_index(songId)")
    }
}

val MIGRATION_16_17: Migration = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS lyrics_index_state (
                songId INTEGER PRIMARY KEY NOT NULL,
                hasLyrics INTEGER NOT NULL,
                indexedAtMs INTEGER NOT NULL,
                FOREIGN KEY(songId) REFERENCES songs(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
    }
}

val MIGRATION_17_18: Migration = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cross_sync_pending_downloads (
                playlistId INTEGER NOT NULL,
                remoteTrackId TEXT NOT NULL,
                downloadId TEXT NOT NULL,
                position INTEGER NOT NULL,
                createdAtSec INTEGER NOT NULL,
                terminalState TEXT,
                errorReason TEXT,
                PRIMARY KEY(playlistId, remoteTrackId),
                FOREIGN KEY(playlistId) REFERENCES playlists(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_cross_sync_pending_downloads_downloadId " +
                "ON cross_sync_pending_downloads(downloadId)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_cross_sync_pending_downloads_playlistId_position " +
                "ON cross_sync_pending_downloads(playlistId, position)",
        )
    }
}

val MIGRATION_18_19: Migration = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN translatedCommentsJson TEXT")
        db.execSQL("ALTER TABLE metadata_cache ADD COLUMN translatedCommentsLang TEXT")
    }
}

val MIGRATION_19_20: Migration = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE songs ADD COLUMN sortTitle TEXT COLLATE NOCASE NOT NULL DEFAULT ''",
        )
        db.execSQL("UPDATE songs SET sortTitle = title")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_songs_isDeleted_isUnavailable_sortTitle " +
                "ON songs(isDeleted, isUnavailable, sortTitle)",
        )
        installSongSortTitleTriggers(db)
    }
}

val MIGRATION_20_21: Migration = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS lastfm_history_imports (
                username TEXT NOT NULL PRIMARY KEY,
                accountHash TEXT NOT NULL,
                state TEXT NOT NULL,
                formatVersion INTEGER NOT NULL,
                generation INTEGER NOT NULL,
                startedAtEpochMs INTEGER NOT NULL,
                updatedAtEpochMs INTEGER NOT NULL,
                snapshotUpperEpochSec INTEGER,
                expectedTotal INTEGER,
                downloadedCount INTEGER NOT NULL,
                newestStoredEpochSec INTEGER,
                oldestStoredEpochSec INTEGER,
                backwardCursorEpochSec INTEGER,
                completedChunkCount INTEGER NOT NULL,
                currentStagingCount INTEGER NOT NULL,
                storedBytes INTEGER NOT NULL,
                networkPolicy TEXT NOT NULL,
                retryCount INTEGER NOT NULL,
                retryAtEpochMs INTEGER,
                lastProviderError TEXT,
                lastSuccessfulRequestAtEpochMs INTEGER,
                completedAtEpochMs INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_lastfm_history_imports_accountHash " +
                "ON lastfm_history_imports(accountHash)",
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS lastfm_history_chunks (
                username TEXT NOT NULL,
                accountHash TEXT NOT NULL,
                generation INTEGER NOT NULL,
                chunkIndex INTEGER NOT NULL,
                fileName TEXT NOT NULL,
                formatVersion INTEGER NOT NULL,
                recordCount INTEGER NOT NULL,
                minimumTimestampEpochSec INTEGER NOT NULL,
                maximumTimestampEpochSec INTEGER NOT NULL,
                firstCursorEpochSec INTEGER,
                lastCursorEpochSec INTEGER,
                compressedBytes INTEGER NOT NULL,
                sha256 TEXT NOT NULL,
                createdAtEpochMs INTEGER NOT NULL,
                aggregateVersion INTEGER NOT NULL,
                finalized INTEGER NOT NULL,
                PRIMARY KEY(username, generation, chunkIndex)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_lastfm_history_chunks_accountHash ON lastfm_history_chunks(accountHash)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_lastfm_history_chunks_username_minimumTimestampEpochSec " +
                "ON lastfm_history_chunks(username, minimumTimestampEpochSec)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_lastfm_history_chunks_username_maximumTimestampEpochSec " +
                "ON lastfm_history_chunks(username, maximumTimestampEpochSec)",
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS lastfm_history_staging (
                username TEXT NOT NULL,
                generation INTEGER NOT NULL,
                requestSequence INTEGER NOT NULL,
                recordSequence INTEGER NOT NULL,
                eventKey TEXT NOT NULL,
                timestampEpochSec INTEGER NOT NULL,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                album TEXT,
                trackMbid TEXT,
                artistMbid TEXT,
                albumMbid TEXT,
                lastFmUrl TEXT,
                loved INTEGER NOT NULL,
                PRIMARY KEY(username, generation, requestSequence, recordSequence)
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_lastfm_history_staging_username_generation_eventKey " +
                "ON lastfm_history_staging(username, generation, eventKey)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_lastfm_history_staging_username_generation_timestampEpochSec " +
                "ON lastfm_history_staging(username, generation, timestampEpochSec)",
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS lastfm_track_aggregates (
                username TEXT NOT NULL,
                trackKey TEXT NOT NULL,
                artistKey TEXT NOT NULL,
                displayTitle TEXT NOT NULL,
                displayArtist TEXT NOT NULL,
                displayAlbum TEXT,
                trackMbid TEXT,
                artistMbid TEXT,
                totalScrobbles INTEGER NOT NULL,
                firstScrobbleEpochSec INTEGER NOT NULL,
                lastScrobbleEpochSec INTEGER NOT NULL,
                lovedEver INTEGER NOT NULL,
                activeDayCount INTEGER NOT NULL,
                activeWeekCount INTEGER NOT NULL,
                activeMonthCount INTEGER NOT NULL,
                peak30DayPlays INTEGER NOT NULL,
                peak90DayPlays INTEGER NOT NULL,
                medianActiveGapDays REAL NOT NULL,
                recent90DayPlays INTEGER NOT NULL,
                recent180DayPlays INTEGER NOT NULL,
                aggregateVersion INTEGER NOT NULL,
                PRIMARY KEY(username, trackKey)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_lastfm_track_aggregates_username ON lastfm_track_aggregates(username)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_lastfm_track_aggregates_username_lastScrobbleEpochSec " +
                "ON lastfm_track_aggregates(username, lastScrobbleEpochSec)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_lastfm_track_aggregates_username_totalScrobbles " +
                "ON lastfm_track_aggregates(username, totalScrobbles)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_lastfm_track_aggregates_username_artistKey " +
                "ON lastfm_track_aggregates(username, artistKey)",
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS music_mercy_state (
                username TEXT NOT NULL,
                selectionDayEpochDay INTEGER NOT NULL,
                selectionSeed INTEGER NOT NULL,
                selectedTrackKeysJson TEXT NOT NULL,
                aggregateVersion INTEGER NOT NULL,
                generatedAtEpochMs INTEGER NOT NULL,
                PRIMARY KEY(username, selectionDayEpochDay)
            )
            """.trimIndent(),
        )
    }
}

val MIGRATION_21_22: Migration = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS lastfm_track_buckets (
                username TEXT NOT NULL,
                trackKey TEXT NOT NULL,
                period TEXT NOT NULL,
                bucketStart INTEGER NOT NULL,
                playCount INTEGER NOT NULL,
                PRIMARY KEY(username, trackKey, period, bucketStart)
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_lastfm_track_buckets_username_trackKey_period " +
                "ON lastfm_track_buckets(username, trackKey, period)",
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS music_mercy_feedback (
                username TEXT NOT NULL,
                trackKey TEXT NOT NULL,
                blocked INTEGER NOT NULL,
                dismissedUntilEpochSec INTEGER,
                lastShownEpochSec INTEGER,
                dismissalCount INTEGER NOT NULL,
                PRIMARY KEY(username, trackKey)
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_music_mercy_feedback_username_lastShownEpochSec " +
                "ON music_mercy_feedback(username, lastShownEpochSec)",
        )
    }
}

val MIGRATION_22_23: Migration = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS smart_shuffle_transitions (
                fromSongId INTEGER NOT NULL,
                toSongId INTEGER NOT NULL,
                completedTransitions INTEGER NOT NULL,
                manualQueueTransitions INTEGER NOT NULL,
                earlySkipTransitions INTEGER NOT NULL,
                lastObservedAt INTEGER NOT NULL,
                PRIMARY KEY(fromSongId, toSongId),
                FOREIGN KEY(fromSongId) REFERENCES songs(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(toSongId) REFERENCES songs(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_smart_shuffle_transitions_toSongId " +
                "ON smart_shuffle_transitions(toSongId)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_smart_shuffle_transitions_lastObservedAt " +
                "ON smart_shuffle_transitions(lastObservedAt)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_play_events_songId_playedAtSec_completed " +
                "ON play_events(songId, playedAtSec, completed)",
        )
    }
}

val MIGRATION_23_24: Migration = object : Migration(23, 24) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS equalizer_presets (
                id TEXT NOT NULL,
                name TEXT NOT NULL,
                description TEXT,
                iconKey TEXT,
                colorArgb INTEGER,
                category TEXT NOT NULL,
                source TEXT NOT NULL,
                payloadVersion INTEGER NOT NULL,
                payloadJson TEXT NOT NULL,
                createdAtEpochMs INTEGER NOT NULL,
                updatedAtEpochMs INTEGER NOT NULL,
                PRIMARY KEY(id)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS equalizer_assignments (
                id TEXT NOT NULL,
                targetType TEXT NOT NULL,
                targetKey TEXT NOT NULL,
                presetId TEXT NOT NULL,
                enabled INTEGER NOT NULL,
                priority INTEGER NOT NULL,
                createdAtEpochMs INTEGER NOT NULL,
                updatedAtEpochMs INTEGER NOT NULL,
                PRIMARY KEY(id)
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_equalizer_assignments_targetType_targetKey " +
                "ON equalizer_assignments(targetType, targetKey)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_equalizer_assignments_presetId " +
                "ON equalizer_assignments(presetId)",
        )
    }
}

val MIGRATION_24_25: Migration = object : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE equalizer_assignments ADD COLUMN configurationJson TEXT")
        db.execSQL("ALTER TABLE equalizer_assignments ADD COLUMN sourcePresetId TEXT")
        db.execSQL("ALTER TABLE equalizer_assignments ADD COLUMN sourcePresetNameAtCopyTime TEXT")
        db.execSQL(
            "ALTER TABLE equalizer_assignments ADD COLUMN copiedAtEpochMs INTEGER NOT NULL DEFAULT 0",
        )
    }
}

val MIGRATION_25_26: Migration = object : Migration(25, 26) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE lyrics_index_state ADD COLUMN primaryLanguage TEXT")
        db.execSQL("ALTER TABLE lyrics_index_state ADD COLUMN secondaryLanguage TEXT")
        // Force re-index of songs that already have lyric tokens so language columns fill in.
        // Lyricless processed markers stay so empty songs are not re-resolved.
        db.execSQL(
            """
            DELETE FROM lyrics_index_state
            WHERE songId IN (SELECT DISTINCT songId FROM lyrics_search_index)
            """.trimIndent(),
        )
    }
}

val MIGRATION_26_27: Migration = object : Migration(26, 27) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Fix lyrics_index_state missing columns if skipped in 25->26 mismatch
        val columns = db.tableColumns("lyrics_index_state")
        if ("primaryLanguage" !in columns) {
            db.execSQL("ALTER TABLE lyrics_index_state ADD COLUMN primaryLanguage TEXT")
        }
        if ("secondaryLanguage" !in columns) {
            db.execSQL("ALTER TABLE lyrics_index_state ADD COLUMN secondaryLanguage TEXT")
        }
    }
}

/**
 * Rebuilds `songs_fts` with the unicode61 tokenizer (case folding and diacritics beyond ASCII) and refills it
 * from `songs`. The content-sync triggers are recreated too, since a rebuilt `songs` table would have lost them.
 */
val MIGRATION_28_29: Migration = object : Migration(28, 29) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `songs_fts`")
        db.execSQL(
            "CREATE VIRTUAL TABLE IF NOT EXISTS `songs_fts` USING FTS4(`title` TEXT NOT NULL, `artist` TEXT NOT NULL, " +
                "`album` TEXT NOT NULL, `displayName` TEXT NOT NULL, tokenize=unicode61, content=`songs`)",
        )
        db.execSQL("INSERT INTO `songs_fts`(`songs_fts`) VALUES('rebuild')")
        SONG_FTS_SYNC_TRIGGERS.forEach(db::execSQL)
    }
}

/**
 * Version 32 changed during development: databases created by early builds lack `play_events.sourceUrl`.
 * Same schema as 32 otherwise, so a proper version-32 database passes through unchanged.
 */
val MIGRATION_32_33: Migration = object : Migration(32, 33) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if ("sourceUrl" !in db.tableColumns("play_events")) {
            db.execSQL("ALTER TABLE `play_events` ADD COLUMN `sourceUrl` TEXT")
        }
    }
}

private val SONG_FTS_SYNC_TRIGGERS = listOf(
    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_songs_fts_BEFORE_UPDATE BEFORE UPDATE ON `songs` " +
        "BEGIN DELETE FROM `songs_fts` WHERE `docid`=OLD.`rowid`; END",
    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_songs_fts_BEFORE_DELETE BEFORE DELETE ON `songs` " +
        "BEGIN DELETE FROM `songs_fts` WHERE `docid`=OLD.`rowid`; END",
    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_songs_fts_AFTER_UPDATE AFTER UPDATE ON `songs` " +
        "BEGIN INSERT INTO `songs_fts`(`docid`, `title`, `artist`, `album`, `displayName`) " +
        "VALUES (NEW.`rowid`, NEW.`title`, NEW.`artist`, NEW.`album`, NEW.`displayName`); END",
    "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_songs_fts_AFTER_INSERT AFTER INSERT ON `songs` " +
        "BEGIN INSERT INTO `songs_fts`(`docid`, `title`, `artist`, `album`, `displayName`) " +
        "VALUES (NEW.`rowid`, NEW.`title`, NEW.`artist`, NEW.`album`, NEW.`displayName`); END",
)

val INAMI_DATABASE_CALLBACK: RoomDatabase.Callback = object : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        installSongSortTitleTriggers(db)
    }
}

/**
 * Adds the indexer version to `song_tempo`, so the background analyser can tell a song that is already measured from one
 * whose measurement changed. Every existing row starts at zero: the one-session probe reads its windows from the exact
 * sample positions instead of whatever the decoder had buffered, so the whole library is measured once under the one
 * definition and never again until the indexer itself changes.
 */
val MIGRATION_53_54: Migration = object : Migration(53, 54) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE song_tempo ADD COLUMN analysisVersion INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE song_tempo ADD COLUMN analysisAttempts INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * The yearly recap gets its own table, folded from the whole play history so no year starts empty.
 * From here on a listen updates it in the same transaction as the play itself.
 */
val MIGRATION_54_55: Migration = object : Migration(54, 55) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(RECAP_TABLE_SQL)
        db.execSQL(RECAP_INDEX_PLAYS_SQL)
        db.execSQL(RECAP_INDEX_SONG_SQL)
        db.execSQL(RECAP_REBUILD_SQL)
    }
}

val MIGRATION_57_58: Migration = object : Migration(57, 58) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            UPDATE artists
            SET imageUri = (
                SELECT trim(m.artistImageUrl)
                FROM metadata_cache m
                INNER JOIN songs ms ON ms.id = m.songId
                WHERE lower(trim(ms.artist)) = lower(trim(artists.name))
                  AND m.artistImageUrl IS NOT NULL AND trim(m.artistImageUrl) != ''
                ORDER BY m.fetchedAtEpochMs DESC
                LIMIT 1
            )
            WHERE (imageUri IS NULL OR trim(imageUri) = '')
              AND EXISTS (
                SELECT 1
                FROM metadata_cache m
                INNER JOIN songs ms ON ms.id = m.songId
                WHERE lower(trim(ms.artist)) = lower(trim(artists.name))
                  AND m.artistImageUrl IS NOT NULL AND trim(m.artistImageUrl) != ''
              )
            """.trimIndent(),
        )
    }
}

/** Searched comments could belong to another artist's song of the same name, so they are looked up again. */
val MIGRATION_62_63: Migration = object : Migration(62, 63) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "UPDATE metadata_cache SET commentsJson = NULL, translatedCommentsJson = NULL, translatedCommentsLang = NULL",
        )
        // A song's whole set goes: one leftover source would count as cached and stop the others being fetched.
        db.execSQL(
            "DELETE FROM provider_comments WHERE songId IN " +
                "(SELECT songId FROM provider_comments WHERE provider IN ('YOUTUBE', 'SOUNDCLOUD'))",
        )
    }
}

val ALL_MIGRATIONS: Array<Migration> = arrayOf(
    MIGRATION_1_2,
    MIGRATION_2_3,
    MIGRATION_3_4,
    MIGRATION_4_5,
    MIGRATION_5_6,
    MIGRATION_6_7,
    MIGRATION_7_8,
    MIGRATION_8_9,
    MIGRATION_9_10,
    MIGRATION_10_11,
    MIGRATION_11_12,
    MIGRATION_12_13,
    MIGRATION_13_14,
    MIGRATION_14_15,
    MIGRATION_15_16,
    MIGRATION_16_17,
    MIGRATION_17_18,
    MIGRATION_18_19,
    MIGRATION_19_20,
    MIGRATION_20_21,
    MIGRATION_21_22,
    MIGRATION_22_23,
    MIGRATION_23_24,
    MIGRATION_24_25,
    MIGRATION_25_26,
    MIGRATION_26_27,
    MIGRATION_28_29,
    MIGRATION_32_33,
    MIGRATION_53_54,
    MIGRATION_54_55,
    MIGRATION_57_58,
    MIGRATION_62_63,
)

private fun migrateCrossSyncPlaylistLinks(db: SupportSQLiteDatabase) {
    val columns = db.tableColumns("cross_sync_playlist_links")
    if (columns.isEmpty()) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cross_sync_playlist_links (
                localPlaylistId INTEGER NOT NULL,
                provider TEXT NOT NULL,
                remotePlaylistId TEXT NOT NULL,
                createdAtSec INTEGER NOT NULL,
                lastSyncedAtSec INTEGER,
                primarySource TEXT NOT NULL,
                missingTrackPolicy TEXT NOT NULL,
                PRIMARY KEY(localPlaylistId, provider),
                FOREIGN KEY(localPlaylistId) REFERENCES playlists(id) ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_cross_sync_playlist_links_provider_remotePlaylistId " +
                "ON cross_sync_playlist_links(provider, remotePlaylistId)",
        )
        return
    }

    db.execSQL("DROP INDEX IF EXISTS index_cross_sync_playlist_links_provider_remotePlaylistId")
    db.execSQL("ALTER TABLE cross_sync_playlist_links RENAME TO cross_sync_playlist_links_old")
    db.execSQL(
        """
        CREATE TABLE cross_sync_playlist_links (
            localPlaylistId INTEGER NOT NULL,
            provider TEXT NOT NULL,
            remotePlaylistId TEXT NOT NULL,
            createdAtSec INTEGER NOT NULL,
            lastSyncedAtSec INTEGER,
            primarySource TEXT NOT NULL,
            missingTrackPolicy TEXT NOT NULL,
            PRIMARY KEY(localPlaylistId, provider),
            FOREIGN KEY(localPlaylistId) REFERENCES playlists(id) ON DELETE CASCADE
        )
        """.trimIndent(),
    )
    val primarySource = if ("primarySource" in columns) {
        "COALESCE(primarySource, 'YOUTUBE_MUSIC')"
    } else {
        "'YOUTUBE_MUSIC'"
    }
    val missingTrackPolicy = if ("missingTrackPolicy" in columns) {
        "COALESCE(missingTrackPolicy, 'SHOW_ONLINE')"
    } else {
        "'SHOW_ONLINE'"
    }
    db.execSQL(
        """
        INSERT OR IGNORE INTO cross_sync_playlist_links (
            localPlaylistId,
            provider,
            remotePlaylistId,
            createdAtSec,
            lastSyncedAtSec,
            primarySource,
            missingTrackPolicy
        )
        SELECT
            localPlaylistId,
            provider,
            remotePlaylistId,
            createdAtSec,
            lastSyncedAtSec,
            $primarySource,
            $missingTrackPolicy
        FROM cross_sync_playlist_links_old
        """.trimIndent(),
    )
    db.execSQL("DROP TABLE cross_sync_playlist_links_old")
    db.execSQL(
        "CREATE UNIQUE INDEX IF NOT EXISTS index_cross_sync_playlist_links_provider_remotePlaylistId " +
            "ON cross_sync_playlist_links(provider, remotePlaylistId)",
    )
}

private fun migrateCrossSyncRemoteItems(db: SupportSQLiteDatabase) {
    val columns = db.tableColumns("cross_sync_remote_items")
    if (columns.isEmpty()) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cross_sync_remote_items (
                provider TEXT NOT NULL,
                remotePlaylistId TEXT NOT NULL,
                remoteTrackId TEXT NOT NULL,
                position INTEGER NOT NULL,
                addedAtSec INTEGER NOT NULL,
                sourceUrl TEXT NOT NULL,
                title TEXT NOT NULL,
                artist TEXT,
                durationMs INTEGER NOT NULL,
                thumbnailUrl TEXT,
                PRIMARY KEY(provider, remotePlaylistId, remoteTrackId)
            )
            """.trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS index_cross_sync_remote_items_provider_remotePlaylistId_position " +
                "ON cross_sync_remote_items(provider, remotePlaylistId, position)",
        )
        return
    }

    db.execSQL("DROP INDEX IF EXISTS index_cross_sync_remote_items_provider_remotePlaylistId_position")
    db.execSQL("ALTER TABLE cross_sync_remote_items RENAME TO cross_sync_remote_items_old")
    db.execSQL(
        """
        CREATE TABLE cross_sync_remote_items (
            provider TEXT NOT NULL,
            remotePlaylistId TEXT NOT NULL,
            remoteTrackId TEXT NOT NULL,
            position INTEGER NOT NULL,
            addedAtSec INTEGER NOT NULL,
            sourceUrl TEXT NOT NULL,
            title TEXT NOT NULL,
            artist TEXT,
            durationMs INTEGER NOT NULL,
            thumbnailUrl TEXT,
            PRIMARY KEY(provider, remotePlaylistId, remoteTrackId)
        )
        """.trimIndent(),
    )
    val sourceUrl = if ("sourceUrl" in columns) "COALESCE(sourceUrl, '')" else "''"
    val title = if ("title" in columns) "COALESCE(title, '')" else "''"
    val artist = if ("artist" in columns) "artist" else "NULL"
    val durationMs = if ("durationMs" in columns) "COALESCE(durationMs, 0)" else "0"
    val thumbnailUrl = if ("thumbnailUrl" in columns) "thumbnailUrl" else "NULL"
    db.execSQL(
        """
        INSERT OR IGNORE INTO cross_sync_remote_items (
            provider,
            remotePlaylistId,
            remoteTrackId,
            position,
            addedAtSec,
            sourceUrl,
            title,
            artist,
            durationMs,
            thumbnailUrl
        )
        SELECT
            provider,
            remotePlaylistId,
            remoteTrackId,
            position,
            addedAtSec,
            $sourceUrl,
            $title,
            $artist,
            $durationMs,
            $thumbnailUrl
        FROM cross_sync_remote_items_old
        """.trimIndent(),
    )
    db.execSQL("DROP TABLE cross_sync_remote_items_old")
    db.execSQL(
        "CREATE INDEX IF NOT EXISTS index_cross_sync_remote_items_provider_remotePlaylistId_position " +
            "ON cross_sync_remote_items(provider, remotePlaylistId, position)",
    )
}

private fun installSongSortTitleTriggers(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trigger_songs_sort_title_after_insert
        AFTER INSERT ON songs
        WHEN NEW.sortTitle <> NEW.title
        BEGIN
            UPDATE songs SET sortTitle = NEW.title WHERE id = NEW.id;
        END
        """.trimIndent(),
    )
    db.execSQL(
        """
        CREATE TRIGGER IF NOT EXISTS trigger_songs_sort_title_after_update
        AFTER UPDATE OF title, sortTitle ON songs
        WHEN NEW.sortTitle <> NEW.title
        BEGIN
            UPDATE songs SET sortTitle = NEW.title WHERE id = NEW.id;
        END
        """.trimIndent(),
    )
}

private fun SupportSQLiteDatabase.tableColumns(tableName: String): Set<String> {
    val cursor = query("PRAGMA table_info(`$tableName`)")
    return cursor.use {
        buildSet {
            val nameIndex = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                add(cursor.getString(nameIndex))
            }
        }
    }
}
