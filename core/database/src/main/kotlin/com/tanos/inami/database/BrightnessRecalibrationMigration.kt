package com.tanos.inami.database

import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase

/** Brightness measured before the decoder reported it was stored as zero, so every value has to be taken again. */
internal class BrightnessRecalibrationMigration : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE song_tempo SET brightness = NULL")
    }
}
