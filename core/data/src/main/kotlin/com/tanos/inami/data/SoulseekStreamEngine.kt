package com.tanos.inami.data

import com.tanos.inami.model.RemoteTrack

data class SoulseekPeerStreamHandle(
    val url: String,
    val mimeType: String?,
)

interface SoulseekStreamEngine {
    suspend fun open(track: RemoteTrack, ahead: Boolean): SoulseekPeerStreamHandle?

    fun retain(currentSourceUrl: String?, nextSourceUrl: String?)

    fun markUnplayable(sourceUrl: String)

    fun stopAll()
}
