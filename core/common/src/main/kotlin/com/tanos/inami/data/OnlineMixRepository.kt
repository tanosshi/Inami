package com.tanos.inami.data

import com.tanos.inami.model.OnlineMixKind
import com.tanos.inami.model.RemoteTrack

interface OnlineMixRepository {
    suspend fun pick(request: OnlineMixRequest): OnlineMixPick?
}

data class OnlineMixRequest(
    val seedTitle: String,
    val seedArtist: String,
    val kinds: Set<OnlineMixKind>,
    val excludedKeys: Set<String>,
    val randomSeed: Long,
)

data class OnlineMixPick(
    val track: RemoteTrack,
    val kind: OnlineMixKind,
    val reason: String,
    val identityKey: String,
)
