package com.tanos.inami.model

import java.text.Normalizer
import java.util.Locale

/**
 * What counts as a genre. Spellings of one genre ("jpop", "J-Pop", "J Pop") share a [key] and one display name,
 * and tags that are not genres at all ("Music", "yyyy", an artist's name) are rejected.
 */
object GenreRules {
    private val nonAlphanumeric = Regex("[^\\p{L}\\p{N}]+")
    private val repeatedLetter = Regex("(\\p{L})\\1{2,}", RegexOption.IGNORE_CASE)
    private val whitespace = Regex("\\s+")

    /** Not genres, whatever the tag says. */
    private val notGenres = setOf("music", "musica", "musik", "genre", "genres", "unknown", "unknowngenre", "none", "nogenre")

    /** One display name per genre; keys are [key]s. */
    private val canonicalNames: Map<String, String> = buildMap {
        put("jpop", "J-Pop")
        put("jrock", "J-Rock")
        put("kpop", "K-Pop")
        put("krock", "K-Rock")
        put("cpop", "C-Pop")
        put("mandopop", "Mandopop")
        put("cantopop", "Cantopop")
        listOf("electro", "electronic", "electronica", "electronicmusic").forEach { put(it, "Electronic") }
        listOf("hiphop", "hiphoprap").forEach { put(it, "Hip-Hop") }
        listOf("rb", "rnb", "randb", "rhythmandblues").forEach { put(it, "R&B") }
        listOf("lofi", "lofihiphop").forEach { put(it, "Lo-Fi") }
        listOf("dnb", "drumandbass", "drumnbass").forEach { put(it, "Drum & Bass") }
        put("edm", "EDM")
        put("synthpop", "Synth-Pop")
        put("altrock", "Alternative Rock")
        put("alternativerock", "Alternative Rock")
        put("postrock", "Post-Rock")
        put("postpunk", "Post-Punk")
        put("triphop", "Trip-Hop")
        put("vaporwave", "Vaporwave")
    }

    /**
     * Broad genre words that never count as an artist's name: a band called "Metal" does not make "Metal" or
     * "Heavy Metal" stop being genres.
     */
    private val genreWords = setOf(
        "pop", "rock", "metal", "jazz", "blues", "soul", "punk", "house", "techno", "trance", "folk", "country",
        "rap", "hiphop", "indie", "classical", "ambient", "electronic", "dance", "disco", "funk", "reggae", "ska",
        "emo", "grunge", "trap", "drill", "garage", "gospel", "opera", "lofi", "chill", "soundtrack", "anime",
        "vocaloid", "acoustic", "instrumental", "hardcore", "dubstep", "core", "wave", "noise", "industrial",
    )

    /** Spellings of one genre share this: lowercase letters and digits only. */
    fun key(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace(nonAlphanumeric, "")

    /** Lowercase words of an artist name or genre, for matching one inside the other. */
    fun words(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace(nonAlphanumeric, " ").trim()

    /** The name this genre is stored and shown under, or null when the tag is not a genre at all. */
    fun canonical(name: String): String? {
        val trimmed = name.trim().replace(whitespace, " ")
        val key = key(trimmed)
        if (key.isEmpty() || key in notGenres || repeatedLetter.containsMatchIn(trimmed)) return null
        return canonicalNames[key] ?: trimmed
    }

    /**
     * True when the genre names an artist from the library, like "Taylor Swift" or "daft punk tracks". [artistWords]
     * are [words] of each artist name.
     */
    fun namesArtist(genre: String, artistWords: Collection<String>): Boolean {
        val genreKey = key(genre)
        if (genreKey in genreWords || genreKey in canonicalNames) return false
        val padded = " ${words(genre)} "
        return artistWords.any { artist ->
            val artistKey = artist.replace(" ", "")
            artistKey.length >= MIN_ARTIST_KEY && artistKey !in genreWords &&
                (genreKey == artistKey || padded.contains(" $artist "))
        }
    }

    private const val MIN_ARTIST_KEY = 3
}
