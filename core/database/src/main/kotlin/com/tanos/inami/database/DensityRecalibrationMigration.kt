package com.tanos.inami.database

import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase

/** Density measured from short slices could not see a song's quiet passages, so every value has to be taken again. */
internal class DensityRecalibrationMigration : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE song_tempo SET density = NULL")
    }
}
