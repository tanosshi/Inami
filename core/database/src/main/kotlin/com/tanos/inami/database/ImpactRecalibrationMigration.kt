package com.tanos.inami.database

import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The first impact pass used a per-track threshold, so dense and quiet music both read as the maximum. Clearing the
 * column makes the indexer measure every song again with the absolute attack threshold.
 */
class ImpactRecalibrationMigration : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE song_tempo SET impact = NULL")
    }
}
