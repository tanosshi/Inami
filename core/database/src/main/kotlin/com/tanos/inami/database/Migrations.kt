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

val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
