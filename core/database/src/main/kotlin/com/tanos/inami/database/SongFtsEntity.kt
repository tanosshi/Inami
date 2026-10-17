package com.tanos.inami.database

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

@Fts4(contentEntity = SongEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "songs_fts")
data class SongFtsEntity(
    val title: String,
    val artist: String,
    val album: String,
    val displayName: String,
)
