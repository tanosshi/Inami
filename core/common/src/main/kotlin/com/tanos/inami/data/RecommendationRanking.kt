package com.tanos.inami.data

import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.ProfileUiState

fun rankRemoteRecommendations(
    candidates: List<RemoteTrack>,
    profile: ProfileUiState,
    improvementEnabled: Boolean,
): List<RemoteTrack> {
    if (!improvementEnabled || profile.topArtists.isEmpty()) return candidates
    val weights = profile.topArtists.associate { it.name.lowercase() to it.playCount }
    return candidates.sortedByDescending { candidate ->
        recommendationProfileScore(candidate, weights)
    }
}

fun recommendationProfileScore(candidate: RemoteTrack, artistWeights: Map<String, Long>): Long {
    val candidateArtist = candidate.artist.orEmpty().lowercase()
    if (candidateArtist.isBlank()) return 0L
    return artistWeights.entries.maxOfOrNull { (artist, count) ->
        if (candidateArtist.contains(artist) || artist.contains(candidateArtist)) count else 0L
    } ?: 0L
}
