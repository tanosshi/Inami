package com.tanos.inami.database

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

val ALL_MIGRATIONS: Array<Migration> = arrayOf(
    MIGRATION_1_2,
    MIGRATION_2_3,
    MIGRATION_3_4,
    MIGRATION_4_5,
    MIGRATION_5_6,
    MIGRATION_6_7,
)
