package com.tanos.inami.database

import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase

/** Info that is already stored counts as found. Gaps get no row, since nobody knows whether they were looked up. */
internal class SongInfoStateMigration : AutoMigrationSpec {
    override fun onPostMigrate(db: SupportSQLiteDatabase) {
        db.execSQL(FOUND_FROM_CACHE_SQL)
    }
}
