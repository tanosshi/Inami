package com.tanos.inami.database

import androidx.room.Entity

@Entity(
    tableName = "provider_comments",
    primaryKeys = ["songId", "provider"],
)
data class ProviderCommentsEntity(
    val songId: Long,
    val provider: String,
    val commentsJson: String,
    val fetchedAtEpochMs: Long,
)
