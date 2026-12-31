package com.tanos.inami.database

import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Songs the phone lists have the number Android gave their file, and another phone gives other numbers. When the
 * library arrives on a new phone, its songs first move to numbers no file can have, so nothing the user made around
 * them points to another song. Each gets its new number once its file is found.
 */
object AwaySongs {
    const val URI_LOW = "moved-phone:"
    const val URI_HIGH = "moved-phone;"

    /** Above every number of Android and below the rows of the Performance lab. */
    const val FIRST_ID = 6_000_000_000_000L
    const val END_ID = 7_000_000_000_000L

    /** Room for the songs of one phone, so songs still away from an earlier one keep their place. */
    const val PHONE_RANGE = 10_000_000_000L

    fun isPhoneFile(songId: Long): Boolean = songId in 1 until FIRST_ID
}

/** Every column that holds the number of a song, next to the rows of the songs themselves. */
val SONG_NUMBER_COLUMNS: List<Pair<String, String>> = listOf(
    "song_genres" to "songId",
    "playlist_songs" to "songId",
    "cross_sync_remote_items" to "localSongId",
    "cross_sync_outgoing" to "songId",
    "playlist_import_items" to "matchedSongId",
    "play_events" to "songId",
    "recap_song_stats" to "songId",
    "smart_shuffle_transitions" to "fromSongId",
    "smart_shuffle_transitions" to "toSongId",
    "song_loudness" to "songId",
    "song_tempo" to "songId",
    "comments" to "trackId",
    "metadata_cache" to "songId",
    "provider_comments" to "songId",
    "lyrics_search_index" to "songId",
    "lyrics_index_state" to "songId",
    "lastfm_song_links" to "songId",
    "song_trims" to "songId",
    "song_info_state" to "songId",
)

/** Moves every song the old phone listed up by [start]. Running it again changes nothing. */
suspend fun InamiDatabase.putPhoneSongsAway(start: Long) = withTransaction {
    val db = openHelper.writableDatabase
    db.execSQL("PRAGMA defer_foreign_keys = ON")
    val last = AwaySongs.FIRST_ID - 1
    SONG_NUMBER_COLUMNS.forEach { (table, column) ->
        db.execSQL("UPDATE OR REPLACE `$table` SET `$column` = `$column` + $start WHERE `$column` BETWEEN 1 AND $last")
    }
    db.nameOutgoingSongs()
    // Copies that were hidden behind one of these songs show again until the next check for duplicates.
    db.execSQL(
        "UPDATE songs SET isDeleted = CASE WHEN dateDeletedSec IS NULL THEN 0 ELSE 1 END, duplicateOfId = NULL " +
            "WHERE duplicateOfId BETWEEN 1 AND $last AND id NOT BETWEEN 1 AND $last",
    )
    // Without a date the next scan reads the file again; covers Android keeps have other numbers here too.
    db.execSQL(
        "UPDATE songs SET id = id + $start, mediaUri = '${AwaySongs.URI_LOW}//' || (id + $start), isDeleted = 1, " +
            "isUnavailable = 0, duplicateOfId = NULL, dateModifiedSec = 0, " +
            "artworkUri = CASE WHEN artworkUri LIKE 'content://media/%' THEN NULL ELSE artworkUri END " +
            "WHERE id BETWEEN 1 AND $last",
    )
    db.execSQL("UPDATE albums SET artworkUri = NULL WHERE artworkUri LIKE 'content://media/%'")
}

/** Gives songs that were away the number and address of their file here. [places] is keyed by the number they have now. */
suspend fun InamiDatabase.bringSongsBack(places: Map<Long, SongAddress>) = withTransaction {
    val db = openHelper.writableDatabase
    db.execSQL("PRAGMA defer_foreign_keys = ON")
    db.execSQL("CREATE TEMP TABLE IF NOT EXISTS song_moves (old INTEGER PRIMARY KEY, new INTEGER NOT NULL, uri TEXT NOT NULL)")
    db.execSQL("DELETE FROM song_moves")
    places.forEach { (old, place) ->
        db.execSQL("INSERT INTO song_moves (old, new, uri) VALUES (?, ?, ?)", arrayOf<Any>(old, place.id, place.mediaUri))
    }
    SONG_NUMBER_COLUMNS.forEach { (table, column) ->
        db.execSQL(
            "UPDATE OR REPLACE `$table` SET `$column` = (SELECT new FROM song_moves WHERE old = `$table`.`$column`) " +
                "WHERE `$column` IN (SELECT old FROM song_moves)",
        )
    }
    db.nameOutgoingSongs()
    db.execSQL(
        "UPDATE songs SET mediaUri = (SELECT uri FROM song_moves WHERE old = songs.id), " +
            "isDeleted = CASE WHEN dateDeletedSec IS NULL THEN 0 ELSE 1 END, " +
            "id = (SELECT new FROM song_moves WHERE old = songs.id) WHERE id IN (SELECT old FROM song_moves)",
    )
    db.execSQL("DROP TABLE song_moves")
}

/** The key of such a row contains the number of its song, see [outgoingSongKey]. */
private fun SupportSQLiteDatabase.nameOutgoingSongs() = execSQL(
    "UPDATE OR REPLACE cross_sync_outgoing SET itemKey = '${outgoingSongKey(0).dropLast(1)}' || songId " +
        "WHERE songId IS NOT NULL AND itemKey LIKE '${outgoingSongKey(0).dropLast(1)}%'",
)
