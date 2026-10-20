package com.tanos.inami.database

import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase

/** Plays stop being deleted with their song (version 32); existing plays get their song's details copied in. */
class PlayHistoryDetailsMigration : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.execSQL(FILL_EVENT_DETAILS)
    }
}
