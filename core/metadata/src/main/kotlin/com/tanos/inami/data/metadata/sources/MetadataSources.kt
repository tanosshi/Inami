package com.tanos.inami.data.metadata.sources

import com.tanos.inami.data.metadata.fetchers.ArtistImage
import com.tanos.inami.data.metadata.fetchers.MetadataHttp
import com.tanos.inami.data.EnrichedComment
import com.tanos.inami.model.MetadataEnricherOption
import com.tanos.inami.model.TranslationProvider
import com.tanos.inami.network.comments.OnlineCommentSource

/** The recording a song was identified as, so sources that look lyrics up by ISRC need no search. */
data class LyricsRecording(val isrc: String, val title: String, val artist: String, val durationMs: Long?)

class LyricsRequest(
    val artist: String,
    val track: String,
    val playbackDurationMs: Long?,
    val userAgent: String,
    private val recordingLookup: suspend () -> LyricsRecording?,
) {
    /** Identified once on first use and shared by every source in the race. */
    suspend fun recording(): LyricsRecording? = recordingLookup()
}

data class FoundLyrics(
    val lyrics: String,
    val title: String?,
    val durationMs: Long?,
    val artist: String? = null,
)

/** A lyrics source a provider module adds. LRCLIB, VocaDB and Unison are built in and in every build. */
interface LyricsSource {
    val label: String
    val option: MetadataEnricherOption

    /** Breaks ties between equally good matches; LRCLIB is 5.0, Unison 4.6, VocaDB 1.0. */
    val rank: Double

    suspend fun find(request: LyricsRequest, http: MetadataHttp): FoundLyrics?
}

/** Every line translated in order, or null when the source can't. MyMemory is built in. */
interface TranslationSource {
    val provider: TranslationProvider

    suspend fun translate(
        lines: List<String>,
        targetLang: String,
        track: TranslationTrack?,
        userAgent: String,
        http: MetadataHttp,
    ): List<String>?

    /** How [texts] in [sourceLang] sound in Latin letters, one by one. Null when this source can't tell. */
    suspend fun romanize(texts: List<String>, sourceLang: String, userAgent: String, http: MetadataHttp): List<String>? = null
}

data class TranslationTrack(val artist: String, val title: String)

/** Album covers from a source outside the built-in ones. */
interface AlbumCoverSource {
    val option: MetadataEnricherOption
    val label: String

    fun albumCover(artist: String, album: String, http: MetadataHttp): String?
}

/** Artist photos from an artist page linked in MusicBrainz, e.g. a shop or label page. */
interface ArtistPageImageSource {
    fun handles(pageUrl: String): Boolean

    fun image(pageUrl: String, artistName: String, http: MetadataHttp): ArtistImage
}

fun interface ListenerCountSource {
    fun listeners(artistName: String, http: MetadataHttp): Long?
}

data class ShoutboxFetchResult(
    val comments: List<EnrichedComment>,
    val completed: Boolean,
    val diagnostic: String? = null,
    val notFound: Boolean = false,
)

class ShoutboxFetchException(message: String) : Exception(message)

/** Comments people left on Last.fm's song and artist pages; read from the website, so full build only. */
interface LastFmPageCommentsSource {
    suspend fun songComments(artist: String, title: String, http: MetadataHttp): ShoutboxFetchResult

    suspend fun artistComments(name: String, http: MetadataHttp): List<EnrichedComment>
}

/** The picture on a Last.fm profile page, for API keys that may not read accounts; read from the website, so full build only. */
fun interface LastFmProfilePictureSource {
    /** Null when the page couldn't be read. */
    suspend fun pictureUrl(username: String): String?
}

/** Everything the provider modules add to enrichment. The play build passes [None]. */
data class MetadataExtensions(
    val comments: List<OnlineCommentSource> = emptyList(),
    val lyrics: List<LyricsSource> = emptyList(),
    val translations: List<TranslationSource> = emptyList(),
    val albumCovers: List<AlbumCoverSource> = emptyList(),
    val artistPageImages: List<ArtistPageImageSource> = emptyList(),
    val listeners: ListenerCountSource? = null,
    val pageComments: LastFmPageCommentsSource? = null,
    /** Options this build must never use, whatever the user's saved settings say. */
    val blockedOptions: Set<MetadataEnricherOption> = emptySet(),
) {
    val availableOptions: Set<MetadataEnricherOption> by lazy {
        val contributed = buildSet {
            lyrics.mapTo(this) { it.option }
            albumCovers.mapTo(this) { it.option }
            comments.forEach { source ->
                add(
                    when (source.service) {
                        com.tanos.inami.network.comments.OnlineCommentService.YOUTUBE -> MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC
                        com.tanos.inami.network.comments.OnlineCommentService.SOUNDCLOUD -> MetadataEnricherOption.COMMENTS_SOUNDCLOUD
                    },
                )
            }
            if (pageComments != null) add(MetadataEnricherOption.COMMENTS_LAST_FM)
        }
        (BUILT_IN_OPTIONS + contributed) - blockedOptions
    }

    /** A display name for every available option, in the order settings list them. */
    val optionLabels: Map<MetadataEnricherOption, String> by lazy {
        val contributed = buildMap {
            lyrics.forEach { put(it.option, it.label) }
            albumCovers.forEach { put(it.option, it.label) }
            comments.forEach { source ->
                when (source.service) {
                    com.tanos.inami.network.comments.OnlineCommentService.YOUTUBE ->
                        put(MetadataEnricherOption.COMMENTS_YOUTUBE_MUSIC, "YouTube Music")
                    com.tanos.inami.network.comments.OnlineCommentService.SOUNDCLOUD ->
                        put(MetadataEnricherOption.COMMENTS_SOUNDCLOUD, "SoundCloud")
                }
            }
            if (pageComments != null) put(MetadataEnricherOption.COMMENTS_LAST_FM, "Last.fm")
        }
        (BUILT_IN_LABELS + contributed)
            .filterKeys { it in availableOptions }
            .toSortedMap(compareBy { it.ordinal })
    }

    val availableTranslations: Set<TranslationProvider> by lazy {
        setOf(TranslationProvider.MYMEMORY) + translations.map { it.provider }
    }

    companion object {
        val None = MetadataExtensions()

        val BUILT_IN_LABELS: Map<MetadataEnricherOption, String> = mapOf(
            MetadataEnricherOption.LYRICS_LRCLIB to "LRCLIB",
            MetadataEnricherOption.LYRICS_VOCADB to "VocaDB",
            MetadataEnricherOption.LYRICS_UNISON to "Unison",
            MetadataEnricherOption.COVERS_ITUNES to "iTunes",
            MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE to "Cover Art Archive",
            MetadataEnricherOption.COVERS_DEEZER to "Deezer",
            MetadataEnricherOption.TAGS_ITUNES to "iTunes",
            MetadataEnricherOption.TAGS_LAST_FM to "Last.fm",
            MetadataEnricherOption.TAGS_MUSICBRAINZ to "MusicBrainz",
            MetadataEnricherOption.TAGS_DISCOGS to "Discogs",
            MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA to "Wikimedia",
            MetadataEnricherOption.ARTIST_IMAGES_DEEZER to "Deezer",
        )

        val BUILT_IN_OPTIONS: Set<MetadataEnricherOption> = setOf(
            MetadataEnricherOption.LYRICS_LRCLIB,
            MetadataEnricherOption.LYRICS_VOCADB,
            MetadataEnricherOption.LYRICS_UNISON,
            MetadataEnricherOption.COVERS_ITUNES,
            MetadataEnricherOption.COVERS_COVER_ART_ARCHIVE,
            MetadataEnricherOption.COVERS_DEEZER,
            MetadataEnricherOption.TAGS_ITUNES,
            MetadataEnricherOption.TAGS_LAST_FM,
            MetadataEnricherOption.TAGS_MUSICBRAINZ,
            MetadataEnricherOption.TAGS_DISCOGS,
            MetadataEnricherOption.ARTIST_IMAGES_WIKIMEDIA,
            MetadataEnricherOption.ARTIST_IMAGES_DEEZER,
            MetadataEnricherOption.ARTIST_IMAGES_TUMBLR,
        )
    }
}

/** Build policy for metadata sources, e.g. the play build blocking iTunes Search over its promotional-use terms. */
data class MetadataPolicy(val blockedOptions: Set<MetadataEnricherOption> = emptySet())
