package com.tanos.inami.model

/**
 * The artists a playlist repeats most, as search seeds for related online songs. Ties keep playlist order, so a
 * re-open asks for the same suggestions. [offset] walks a round-robin over the artists that moves to each artist's
 * next song once every artist was used, so a refresh of a one- or two-artist playlist still seeds new songs instead
 * of asking the same radio again.
 */
fun playlistRecommendationSeeds(
    tracks: List<Song>,
    onlineTracks: List<RemoteTrack>,
    limit: Int = 2,
    offset: Int = 0,
): List<RecommendationSeed> {
    if (tracks.isEmpty() && onlineTracks.isEmpty()) return emptyList()
    val byArtist = LinkedHashMap<String, MutableList<RecommendationSeed>>()
    tracks.forEach { song ->
        val key = ArtistCredit.primary(song.artist).trim().lowercase()
        if (key.isEmpty()) return@forEach
        byArtist.getOrPut(key) { mutableListOf() } += RecommendationSeed(
            videoId = null,
            title = song.title,
            artist = song.artist,
            album = song.album,
            sourceUrl = song.streamSourceUrl,
            localSongId = song.id.takeIf { song.source == SongSource.LOCAL },
        )
    }
    onlineTracks.forEach { track ->
        val key = ArtistCredit.primary(track.artist.orEmpty()).trim().lowercase()
        if (key.isEmpty()) return@forEach
        byArtist.getOrPut(key) { mutableListOf() } += RecommendationSeed(
            videoId = track.youtubeInfo?.videoId,
            title = track.title,
            artist = track.artist.orEmpty(),
            album = track.album,
            sourceUrl = track.sourceUrl,
        )
    }
    val artists = byArtist.values
        .sortedByDescending { it.size }
        .map { songs -> songs.sortedBy { if (it.videoId != null) 0 else 1 } }
    if (artists.isEmpty()) return emptyList()
    val start = offset.coerceAtLeast(0)
    return (start until start + limit)
        .map { position ->
            val songs = artists[position % artists.size]
            songs[(position / artists.size) % songs.size]
        }
        .distinctBy { recommendationIdentityKey(it.artist, it.title) }
}

/** Identity of a song regardless of provider, so a playlist's own songs are never suggested back. */
fun recommendationIdentityKey(artist: String?, title: String): String =
    "${literalKey(artist)}|${literalKey(title)}"

private fun literalKey(value: String?): String =
    value.orEmpty().lowercase().filter { it.isLetterOrDigit() }

/** Round-robins the per-seed pages so one seed's tail cannot crowd out the other's picks. */
fun mergeRecommendationCandidates(
    batches: List<List<RecommendationCandidate>>,
    excludedKeys: Set<String>,
    excludedIds: Set<String>,
    limit: Int ,
): List<RecommendationCandidate> {
    if (batches.isEmpty() || limit <= 0) return emptyList()
    val merged = ArrayList<RecommendationCandidate>(limit)
    val takenKeys = HashSet<String>()
    val takenIds = HashSet<String>(excludedIds)
    val depth = batches.maxOfOrNull { it.size } ?: 0
    for (position in 0 until depth) {
        for (batch in batches) {
            if (merged.size >= limit) break
            val candidate = batch.getOrNull(position) ?: continue
            if (candidate.remoteId.isBlank() || candidate.title.isBlank()) continue
            val key = recommendationIdentityKey(candidate.artists.firstOrNull(), candidate.title)
            if (key in excludedKeys) continue
            if (!takenIds.add(candidate.remoteId) || !takenKeys.add(key)) continue
            merged += candidate
        }
        if (merged.size >= limit) break
    }
    return merged
}
