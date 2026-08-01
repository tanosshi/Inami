package com.tanos.inami.data.internal

import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.LastFmSignalBundle
import com.tanos.inami.model.RecommendationPlayability
import com.tanos.inami.model.RecommendationRejectedItem
import com.tanos.inami.model.RecommendationRejectionReason
import com.tanos.inami.model.RecommendationSeed
import java.net.URI
import java.util.Locale

private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
private val IDENTITY_NOISE = Regex("[^\\p{L}\\p{N}]+")

internal fun youtubeVideoId(value: String?): String? {
    val raw = value?.trim().orEmpty()
    if (VIDEO_ID.matches(raw)) return raw
    val uri = runCatching { URI(raw) }.getOrNull() ?: return null
    val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
    val candidate = when {
        host == "youtu.be" || host.endsWith(".youtu.be") -> uri.path.orEmpty().trim('/').substringBefore('/')
        host == "youtube.com" || host.endsWith(".youtube.com") -> uri.rawQuery.orEmpty()
            .split('&')
            .firstNotNullOfOrNull { part ->
                part.substringBefore('=', "").takeIf { it == "v" }
                    ?.let { part.substringAfter('=', "") }
            }
        else -> null
    }
    return candidate?.takeIf(VIDEO_ID::matches)
}

internal fun prepareRadioCandidates(
    seed: RecommendationSeed,
    candidates: List<RecommendationCandidate>,
    alreadyEmitted: Set<String>,
    skipped: Set<String>,
    recentArtists: List<String>,
): List<RecommendationCandidate> = prepareRadioCandidatesWithDiagnostics(
    seed = seed,
    candidates = candidates,
    alreadyEmitted = alreadyEmitted,
    skipped = skipped,
    recentArtists = recentArtists,
).candidates

internal data class RadioCandidatePreparation(
    val candidates: List<RecommendationCandidate>,
    val rejectedItems: List<RecommendationRejectedItem>,
)

internal fun prepareRadioCandidatesWithDiagnostics(
    seed: RecommendationSeed,
    candidates: List<RecommendationCandidate>,
    alreadyEmitted: Set<String>,
    skipped: Set<String>,
    recentArtists: List<String>,
): RadioCandidatePreparation {
    val seedVideoId = seed.videoId ?: youtubeVideoId(seed.sourceUrl)
    val initialRemoteIds = alreadyEmitted.mapTo(hashSetOf()) { it.lowercase(Locale.ROOT) }
    val seenRemoteIds = initialRemoteIds.toHashSet()
    val seenTrackKeys = hashSetOf<String>()
    val rejected = mutableListOf<RecommendationRejectedItem>()
    val filtered = mutableListOf<RecommendationCandidate>()
    candidates.forEach { candidate ->
        val remoteKey = candidate.remoteId.lowercase(Locale.ROOT)
        val rejection = when {
            candidate.remoteId.isBlank() || candidate.title.isBlank() -> RecommendationRejectionReason.MISSING_DATA
            candidate.playability == RecommendationPlayability.UNPLAYABLE -> RecommendationRejectionReason.UNPLAYABLE
            candidate.remoteId == seedVideoId -> RecommendationRejectionReason.SEED_TRACK
            remoteKey in initialRemoteIds -> RecommendationRejectionReason.ALREADY_EMITTED
            candidate.remoteId in skipped -> RecommendationRejectionReason.SKIPPED
            remoteKey in seenRemoteIds -> RecommendationRejectionReason.DUPLICATE_VIDEO_ID
            candidate.trackIdentityKey() in seenTrackKeys -> RecommendationRejectionReason.DUPLICATE_TRACK
            else -> null
        }
        if (rejection == null) {
            seenRemoteIds += remoteKey
            seenTrackKeys += candidate.trackIdentityKey()
            filtered += candidate
        } else {
            rejected += RecommendationRejectedItem(
                title = candidate.title,
                artist = candidate.artists.firstOrNull().orEmpty(),
                videoId = candidate.remoteId,
                providerRank = candidate.providerRank + 1,
                reason = rejection,
            )
        }
    }

    val emitted = ArrayList<RecommendationCandidate>(filtered.size)
    val artistHistory = recentArtists.mapTo(ArrayDeque()) { normalizeIdentity(it) }
    while (filtered.isNotEmpty()) {
        val maxSameArtist = artistHistory.takeLast(5).groupingBy { it }.eachCount()
        val selectedIndex = filtered.take(4).indexOfFirst { candidate ->
            candidate.mainArtistKey().let { it.isBlank() || (maxSameArtist[it] ?: 0) < 2 }
        }.takeIf { it >= 0 } ?: 0
        val selected = filtered.removeAt(selectedIndex)
        emitted += selected
        selected.mainArtistKey().takeIf { it.isNotBlank() }?.let(artistHistory::addLast)
        while (artistHistory.size > 5) artistHistory.removeFirst()
    }
    return RadioCandidatePreparation(emitted, rejected)
}

internal fun RecommendationCandidate.trackIdentityKey(): String =
    "${normalizeIdentity(artists.firstOrNull().orEmpty())}|${normalizeIdentity(title)}"

internal fun RecommendationCandidate.mainArtistKey(): String =
    normalizeIdentity(artists.firstOrNull().orEmpty())

internal fun rerankRadioCandidates(
    candidates: List<RecommendationCandidate>,
    signals: LastFmSignalBundle,
): List<RecommendationCandidate> {
    if (candidates.size < 2 || signals.mode == com.tanos.inami.model.LastFmRecommendationMode.NONE) {
        return candidates
    }
    val topArtists = signals.topArtists.mapTo(hashSetOf(), ::normalizeIdentity)
    val topTracks = signals.topTracks.mapTo(hashSetOf()) {
        "${normalizeIdentity(it.artist)}|${normalizeIdentity(it.title)}"
    }
    val recentTracks = signals.recentTracks.mapTo(hashSetOf()) {
        "${normalizeIdentity(it.artist)}|${normalizeIdentity(it.title)}"
    }
    val pending = candidates.drop(1).toMutableList()
    return buildList(candidates.size) {
        add(candidates.first())
        while (pending.isNotEmpty()) {
            val selectedIndex = pending.take(RERANK_WINDOW_SIZE).indices.maxByOrNull { index ->
                val candidate = pending[index]
                val key = candidate.trackIdentityKey()
                val knownTrack = key in topTracks
                -index * PROVIDER_POSITION_STEP +
                    (if (knownTrack) TOP_TRACK_BONUS else 0f) +
                    (if (candidate.mainArtistKey() in topArtists) TOP_ARTIST_BONUS else 0f) +
                    (if (!knownTrack) DISCOVERY_BONUS else 0f) -
                    (if (key in recentTracks) RECENT_TRACK_PENALTY else 0f)
            } ?: 0
            add(pending.removeAt(selectedIndex))
        }
    }
}

internal fun lastFmScoreAdjustment(
    candidate: RecommendationCandidate,
    signals: LastFmSignalBundle,
): Float {
    if (signals.mode == com.tanos.inami.model.LastFmRecommendationMode.NONE) return 0f
    val topArtists = signals.topArtists.mapTo(hashSetOf(), ::normalizeIdentity)
    val topTracks = signals.topTracks.mapTo(hashSetOf()) {
        "${normalizeIdentity(it.artist)}|${normalizeIdentity(it.title)}"
    }
    val recentTracks = signals.recentTracks.mapTo(hashSetOf()) {
        "${normalizeIdentity(it.artist)}|${normalizeIdentity(it.title)}"
    }
    val key = candidate.trackIdentityKey()
    val knownTrack = key in topTracks
    return (if (knownTrack) TOP_TRACK_BONUS else DISCOVERY_BONUS) +
        (if (candidate.mainArtistKey() in topArtists) TOP_ARTIST_BONUS else 0f) -
        (if (key in recentTracks) RECENT_TRACK_PENALTY else 0f)
}

internal fun normalizeIdentity(value: String): String = value
    .lowercase(Locale.ROOT)
    .replace(IDENTITY_NOISE, " ")
    .trim()
    .replace(Regex("\\s+"), " ")

private const val RERANK_WINDOW_SIZE = 4
private const val PROVIDER_POSITION_STEP = 0.025f
private const val TOP_TRACK_BONUS = 0.12f
private const val TOP_ARTIST_BONUS = 0.06f
private const val DISCOVERY_BONUS = 0.03f
private const val RECENT_TRACK_PENALTY = 0.10f
