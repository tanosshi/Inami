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

val INAMI_DATABASE_CALLBACK: RoomDatabase.Callback = object : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        installSongSortTitleTriggers(db)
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
