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
    private val latinMarks = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val unprintable = Regex("[\\p{Cc}\\p{Cf}\\p{Co}\\p{Cn}\\p{Cs}\\uFFFD]")

    /** Not genres, whatever the tag says. */
    private val notGenres = setOf(
        "music", "musica", "musik", "musique", "muziek", "genre", "genres", "unknown", "unknowngenre", "none", "nogenre",
        "other", "others", "misc", "miscellaneous", "various", "variousartists", "default", "untitled",
        "peopleblogs", "entertainment", "filmanimation", "comedy", "education", "howtostyle", "newspolitics",
        "nonprofitsactivism", "petsanimals", "sciencetechnology", "sports", "travelevents", "autosvehicles", "gaming",
    )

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
        listOf(
            "alternative", "alternatif", "alternativ", "alternativa", "alternativo", "alternativeindie",
            "alternativeandindie", "alternativeenindie", "alternatifetinde", "alternativoeindie", "alternativaeindie",
            "alternativoindie", "alternativaindie", "indiealternative", "alternativeundindie", "alternativeenindiemuziek",
        ).forEach { put(it, "Alternative") }
        listOf("electronique", "elektronisch", "elektronische", "elektronik", "elettronica", "eletronica", "electronicadance")
            .forEach { put(it, "Electronic") }
        listOf(
            "soundtrack", "soundtracks", "originalsoundtrack", "ost", "score", "scores", "filmscore", "filmscores",
            "films", "film", "filmmusic", "filmmuziek", "filmmusik", "movie", "movies", "moviesoundtrack",
            "stagescreen", "bandeoriginale", "bandeoriginaledefilm", "bandesoriginales", "bandasonora", "colonnasonora",
            "trilhasonora", "musiquedefilm",
        ).forEach { put(it, "Soundtrack") }
        listOf(
            "videogamemusic", "videogame", "videogames", "games", "game", "gamemusic", "gamesoundtrack", "vgm",
            "musiquedejeuxvideo", "jeuxvideo", "videospellen", "videospielmusik",
        ).forEach { put(it, "Video Game Music") }
        listOf("classique", "musiqueclassique", "klassiek", "klassieke", "klassik", "klassisk", "clasica", "classica", "classico")
            .forEach { put(it, "Classical") }
        listOf("rbsoul", "rnbsoul", "soulrb", "rhythmandbluessoul").forEach { put(it, "R&B") }
        listOf(
            "asian", "asianmusic", "aziatischemuziek", "aziatisch", "musiqueasiatique", "asiatischemusik",
            "musicaasiatica", "asia",
        ).forEach { put(it, "Asian Music") }
        listOf("world", "worldmusic", "wereldmuziek", "musiquesdumonde", "musiquedumonde", "weltmusik", "musicadelmundo")
            .forEach { put(it, "World") }
        listOf("hiphoprap", "rapethiphop", "raphiphop", "hiphopenrap", "hiphopundrap").forEach { put(it, "Hip-Hop") }
        listOf("dancemuziek", "danse").forEach { put(it, "Dance") }
        listOf("singersongwriter", "auteurcompositeur", "auteurcompositeurinterprete", "cantautor", "cantautore", "liedermacher")
            .forEach { put(it, "Singer-Songwriter") }
        listOf("anime", "animemusic", "animesong", "animesongs", "animesoundtrack").forEach { put(it, "Anime") }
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
    fun key(name: String): String {
        val unaccented = Normalizer.normalize(name, Normalizer.Form.NFKD).replace(latinMarks, "")
        return Normalizer.normalize(unaccented, Normalizer.Form.NFC).lowercase(Locale.ROOT).replace(nonAlphanumeric, "")
    }

    /** Lowercase words of an artist name or genre, for matching one inside the other. */
    fun words(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace(nonAlphanumeric, " ").trim()

    fun canonical(name: String): String? {
        val trimmed = name.trim().replace(whitespace, " ")
        if (trimmed.length > MAX_LENGTH || unprintable.containsMatchIn(trimmed)) return null
        val key = key(trimmed)
        if (key in notGenres || key.count(Char::isLetter) < MIN_LETTERS || repeatedLetter.containsMatchIn(trimmed)) return null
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
    private const val MIN_LETTERS = 2
    private const val MAX_LENGTH = 48
}
