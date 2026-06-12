package com.tanos.inami.model

data class TrackComment(
    val id: Long = 0,
    val trackId: Long,
    val positionMs: Long,
    val author: String,
    val body: String,
    val createdAtSec: Long,
    val remoteId: String? = null,
    val synced: Boolean = false,
)
