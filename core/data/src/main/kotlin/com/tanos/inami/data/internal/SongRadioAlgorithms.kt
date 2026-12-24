package com.tanos.inami.data.internal

import com.tanos.inami.model.RecommendationCandidate
import com.tanos.inami.model.RecommendationContentType
import com.tanos.inami.model.RemoteTrack
import com.tanos.inami.model.StreamSource
import com.tanos.inami.model.YouTubeMusicResultInfo
import com.tanos.inami.model.LastFmSignalBundle
import com.tanos.inami.model.RecommendationPlayability
import com.tanos.inami.model.RecommendationRejectedItem
import com.tanos.inami.model.RecommendationRejectionReason
import com.tanos.inami.model.RecommendationSeed
import java.net.URI
import java.util.Locale

private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
private val IDENTITY_NOISE = Regex("[^\\p{L}\\p{N}]+")

fun youtubeVideoId(value: String?): String? {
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

/**
 * Passes provider rows through [clean], the search clean-up, and takes over its titles, credits and dropped rows.
 * Catalog songs are marked as such: their titles are already clean and a dash in them is part of the name.
 */
internal fun List<RecommendationCandidate>.cleanedBy(
    clean: (List<RemoteTrack>) -> List<RemoteTrack>,
): List<RecommendationCandidate> {
    val byId = associateBy(RecommendationCandidate::remoteId)
    return clean(byId.values.map { it.toDisplayRow() }).mapNotNull { row ->
        val candidate = byId[row.sourceId] ?: return@mapNotNull null
        val sameCredit = row.artist.orEmpty() == candidate.credit()
        candidate.copy(
            title = row.title,
            artists = if (sameCredit) candidate.artists else listOfNotNull(row.artist?.takeIf(String::isNotBlank)),
        )
    }
}

private fun RecommendationCandidate.credit(): String = artists.filter(String::isNotBlank).joinToString(", ")

private fun RecommendationCandidate.toDisplayRow() = RemoteTrack(
    sourceId = remoteId,
    sourceUrl = sourceUrl.orEmpty(),
    title = title,
    artist = credit().ifEmpty { null },
    album = album,
    durationMs = durationMs ?: 0L,
    backend = StreamSource.NEWPIPE,
    youtubeInfo = YouTubeMusicResultInfo(
        resultType = "song".takeIf { contentType == RecommendationContentType.SONG },
        videoId = remoteId,
    ),
)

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

// "Song (Official Video)" from the act's channel and the topic upload of "Song" are one radio pick.
internal fun RecommendationCandidate.trackIdentityKey(): String = radioTrackKey(artists.firstOrNull().orEmpty(), title)

/** The one key radio compares picks, plays, skips and Last.fm signals by. */
internal fun radioTrackKey(artist: String, title: String): String = com.tanos.inami.common.songVersionKey(title, artist)

internal fun RecommendationCandidate.mainArtistKey(): String =
    normalizeIdentity(artists.firstOrNull().orEmpty())

internal class LastFmSignalIndex(signals: LastFmSignalBundle) {
    val active = signals.mode != com.tanos.inami.model.LastFmRecommendationMode.NONE
    private val topArtists = signals.topArtists.mapTo(hashSetOf(), ::normalizeIdentity)
    private val topTracks = signals.topTracks.mapTo(hashSetOf()) { trackKey(it.artist, it.title) }
    private val recentTracks = signals.recentTracks.mapTo(hashSetOf()) { trackKey(it.artist, it.title) }
    private val lovedTracks = signals.lovedTracks.mapTo(hashSetOf()) { trackKey(it.artist, it.title) }
    private val similarTracks = signals.similarTracks.entries.associate { (identity, match) -> trackKey(identity.artist, identity.title) to match }
    private val similarArtists = signals.similarArtists.entries.associate { (name, match) -> normalizeIdentity(name) to match }

    fun isRecent(candidate: RecommendationCandidate): Boolean = candidate.trackIdentityKey() in recentTracks

    fun adjustment(candidate: RecommendationCandidate): Float {
        if (!active) return 0f
        val key = candidate.trackIdentityKey()
        val artist = candidate.mainArtistKey()
        val knownTrack = key in topTracks || key in lovedTracks
        return (if (key in topTracks) TOP_TRACK_BONUS else 0f) +
            (if (key in lovedTracks) LOVED_TRACK_BONUS else 0f) +
            (if (artist in topArtists) TOP_ARTIST_BONUS else 0f) +
            (similarTracks[key] ?: 0f) * SIMILAR_TRACK_WEIGHT +
            (similarArtists[artist] ?: 0f) * SIMILAR_ARTIST_WEIGHT +
            (if (!knownTrack) DISCOVERY_BONUS else 0f) -
            (if (key in recentTracks) RECENT_TRACK_PENALTY else 0f) -
            (if (similarArtists.isNotEmpty() && artist !in similarArtists && artist !in topArtists) UNRELATED_ARTIST_PENALTY else 0f)
    }

    private fun trackKey(artist: String, title: String) = radioTrackKey(artist, title)
}

internal fun rerankRadioCandidates(
    candidates: List<RecommendationCandidate>,
    signals: LastFmSignalBundle,
): List<RecommendationCandidate> {
    val index = LastFmSignalIndex(signals)
    if (candidates.size < 2 || !index.active) return candidates
    val pending = candidates.drop(1).toMutableList()
    return buildList(candidates.size) {
        add(candidates.first())
        while (pending.isNotEmpty()) {
            val selected = pending.take(RERANK_WINDOW_SIZE).indices.maxByOrNull { position ->
                -position * PROVIDER_POSITION_STEP + index.adjustment(pending[position])
            } ?: 0
            add(pending.removeAt(selected))
        }
    }
}

internal fun lastFmScoreAdjustment(
    candidate: RecommendationCandidate,
    signals: LastFmSignalBundle,
): Float = LastFmSignalIndex(signals).adjustment(candidate)

internal fun <T> interleave(base: List<T>, extra: List<T>, spacing: Int = 3): List<T> {
    if (extra.isEmpty()) return base
    val pending = ArrayDeque(extra)
    return buildList(base.size + extra.size) {
        base.forEachIndexed { index, item ->
            add(item)
            if (index >= 1 && (index - 1) % spacing == 0) pending.removeFirstOrNull()?.let(::add)
        }
        addAll(pending)
    }
}

internal fun normalizeIdentity(value: String): String = value
    .lowercase(Locale.ROOT)
    .replace(IDENTITY_NOISE, " ")
    .trim()
    .replace(Regex("\\s+"), " ")

private const val RERANK_WINDOW_SIZE = 5
private const val PROVIDER_POSITION_STEP = 0.025f
private const val TOP_TRACK_BONUS = 0.12f
private const val LOVED_TRACK_BONUS = 0.10f
private const val TOP_ARTIST_BONUS = 0.06f
private const val SIMILAR_TRACK_WEIGHT = 0.25f
private const val SIMILAR_ARTIST_WEIGHT = 0.12f
private const val DISCOVERY_BONUS = 0.03f
private const val RECENT_TRACK_PENALTY = 0.10f
private const val UNRELATED_ARTIST_PENALTY = 0.04f
