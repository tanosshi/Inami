package com.tanos.inami.data.perflab

import kotlin.random.Random

/** Word pools for generated libraries: realistic lengths, mixed scripts and a long genre tail. */
internal class FakeNames(private val random: Random, private val unicode: Boolean) {

    fun artist(): String = when (random.nextInt(10)) {
        0, 1 -> "${pick(FIRST_NAMES)} ${pick(LAST_NAMES)}"
        2 -> "The ${pick(ADJECTIVES)} ${pick(PLURAL_NOUNS)}"
        3 -> "${pick(NOUNS)} ${pick(PLURAL_NOUNS)}"
        4 -> pick(ADJECTIVES) + pick(NOUNS).lowercase()
        5 -> "${pick(FIRST_NAMES)} & the ${pick(PLURAL_NOUNS)}"
        6 -> "DJ ${pick(NOUNS)}"
        7 -> if (unicode) pick(UNICODE_ARTISTS) else "${pick(NOUNS)} ${pick(NOUNS)}"
        8 -> "${pick(LAST_NAMES)} ${pick(ENSEMBLES)}"
        else -> "${pick(ADJECTIVES)} ${pick(NOUNS)}"
    }

    fun album(): String = when (random.nextInt(9)) {
        0 -> "${pick(ADJECTIVES)} ${pick(NOUNS)}"
        1 -> "${pick(NOUNS)} of ${pick(PLURAL_NOUNS)}"
        2 -> "The ${pick(NOUNS)} Sessions"
        3 -> "${pick(PLACES)} ${random.nextInt(1970, 2026)}"
        4 -> "${pick(NOUNS)} (Deluxe Edition)"
        5 -> if (unicode) pick(UNICODE_TITLES) else pick(NOUNS)
        6 -> "${pick(VERBS)} the ${pick(NOUNS)}"
        7 -> "${pick(ADJECTIVES)} ${pick(PLURAL_NOUNS)}, Vol. ${random.nextInt(1, 5)}"
        else -> pick(NOUNS)
    }

    fun title(): String {
        val base = when (random.nextInt(12)) {
            0 -> "${pick(VERBS)} ${pick(PREPOSITIONS)} the ${pick(NOUNS)}"
            1 -> "${pick(ADJECTIVES)} ${pick(NOUNS)}"
            2 -> pick(NOUNS)
            3 -> "${pick(NOUNS)} ${pick(PREPOSITIONS)} ${pick(PLACES)}"
            4 -> "I ${pick(VERBS).lowercase()} ${pick(PRONOUNS)}"
            5 -> "${pick(ADJECTIVES)} ${pick(NOUNS)} ${pick(NOUNS)}"
            6 -> if (unicode) pick(UNICODE_TITLES) else pick(NOUNS)
            7 -> "${pick(NOUNS)}, Pt. ${random.nextInt(1, 4)}"
            8 -> "${pick(VERBS)} ${pick(PRONOUNS)} ${pick(ADVERBS)}"
            9 -> "${random.nextInt(1, 100)} ${pick(PLURAL_NOUNS)}"
            10 -> "${pick(NOUNS)} (${pick(VERSIONS)})"
            else -> "${pick(ADJECTIVES)} ${pick(PLURAL_NOUNS)} ${pick(PREPOSITIONS)} ${pick(PLACES)}"
        }
        return if (random.nextInt(14) == 0) "$base (feat. ${pick(FIRST_NAMES)} ${pick(LAST_NAMES)})" else base
    }

    fun playlist(): String = when (random.nextInt(6)) {
        0 -> "${pick(ADJECTIVES)} ${pick(TIMES)}"
        1 -> "${pick(NOUNS)} mix"
        2 -> "${pick(PLACES)} drive"
        3 -> "${pick(GENRES)} essentials"
        4 -> "Songs for ${pick(TIMES).lowercase()}"
        else -> "${pick(ADJECTIVES)} ${pick(GENRES).lowercase()}"
    }

    fun genres(): List<String> {
        val count = when (random.nextInt(10)) {
            in 0..5 -> 1
            in 6..8 -> 2
            else -> 3
        }
        return List(count) { pickSkewed(GENRES) }.distinct()
    }

    fun <T> pick(values: List<T>): T = values[random.nextInt(values.size)]

    /** Heavy head, long tail, like real genre and artist distributions. */
    fun <T> pickSkewed(values: List<T>): T {
        val x = random.nextDouble()
        return values[(x * x * values.size).toInt().coerceAtMost(values.lastIndex)]
    }

    companion object {
        val GENRES = listOf(
            "Pop", "Rock", "Hip-Hop", "Electronic", "Indie", "R&B", "Jazz", "Classical", "Alternative", "Metal",
            "Folk", "Soul", "House", "Techno", "Ambient", "Country", "Punk", "Funk", "Reggae", "Blues", "J-Pop",
            "K-Pop", "Lo-Fi", "Trap", "Drum and Bass", "Dubstep", "Synthwave", "Shoegaze", "Post-Rock", "Disco",
            "Trance", "Grime", "Garage", "Bossa Nova", "Latin", "Reggaeton", "Afrobeats", "Gospel", "Soundtrack",
            "Chillwave", "Dream Pop", "Emo", "Hardcore", "Grunge", "Britpop", "City Pop", "Vaporwave", "IDM",
            "Downtempo", "Trip-Hop", "Neo-Soul", "Bluegrass", "Ska", "Dancehall", "Industrial", "Noise", "Math Rock",
            "Progressive Rock", "Psychedelic", "Krautrock", "Baroque", "Opera", "Minimal", "Breakbeat", "Jungle",
            "Hyperpop", "Phonk", "Drill", "Amapiano", "Flamenco", "Fado", "Tango", "Salsa", "Cumbia", "Highlife",
            "Enka", "Anime", "Video Game", "Chiptune", "Acid Jazz", "Free Jazz", "Swing", "Big Band", "Doo-Wop",
            "Motown", "Northern Soul", "Dub", "Roots", "Americana", "Celtic", "Nordic Folk", "Throat Singing",
            "Gamelan", "Qawwali", "Bhangra", "Carnatic", "Hindustani", "Mandopop", "Cantopop", "Visual Kei",
        )
        private val ADJECTIVES = listOf(
            "Golden", "Silent", "Electric", "Velvet", "Broken", "Crimson", "Neon", "Hollow", "Endless", "Paper",
            "Wild", "Midnight", "Frozen", "Burning", "Lonely", "Distant", "Bright", "Quiet", "Hidden", "Fading",
            "Lucid", "Restless", "Glass", "Static", "Sacred", "Northern", "Tender", "Violet", "Silver", "Cosmic",
            "Rusty", "Gentle", "Faded", "Liquid", "Savage", "Hazy", "Coral", "Amber", "Weightless", "Analog",
        )
        private val NOUNS = listOf(
            "Heart", "River", "Signal", "Mirror", "Garden", "Ocean", "Highway", "Echo", "Shadow", "Window",
            "Satellite", "Lantern", "Harbor", "Engine", "Paradise", "Thunder", "Atlas", "Orbit", "Horizon", "Memory",
            "Ember", "Canyon", "Static", "Polaroid", "Cathedral", "Carousel", "Monsoon", "Avalanche", "Comet",
            "Lighthouse", "Telegram", "Velocity", "Daydream", "Prism", "Wildfire", "Gravity", "Mosaic", "Tide",
            "Spiral", "Meadow", "Oracle", "Voltage", "Feather", "Frontier", "Labyrinth", "Nebula", "Reverie",
        )
        private val PLURAL_NOUNS = listOf(
            "Wolves", "Lovers", "Machines", "Strangers", "Ghosts", "Satellites", "Rivers", "Kings", "Echoes",
            "Daughters", "Sons", "Animals", "Pilots", "Saints", "Thieves", "Dreamers", "Giants", "Shadows", "Waves",
        )
        private val VERBS = listOf(
            "Chasing", "Falling", "Running", "Waiting", "Dancing", "Burning", "Breaking", "Holding", "Leaving",
            "Calling", "Drifting", "Fighting", "Finding", "Losing", "Dreaming", "Counting", "Saving", "Wasting",
        )
        private val PREPOSITIONS = listOf("in", "on", "under", "over", "through", "beyond", "into", "after", "before")
        private val PRONOUNS = listOf("you", "me", "us", "them", "her", "him", "it")
        private val ADVERBS = listOf("tonight", "again", "slowly", "forever", "away", "home", "now", "alone")
        private val PLACES = listOf(
            "Tokyo", "Berlin", "Lisbon", "Seoul", "Brooklyn", "Paris", "Osaka", "Reykjavik", "Lagos", "Havana",
            "Kyoto", "Marrakesh", "Montreal", "Istanbul", "Mumbai", "Oslo", "Buenos Aires", "Nairobi", "Sapporo",
        )
        private val TIMES = listOf("Mornings", "Late Nights", "Sundays", "Rainy Days", "Summer", "Winter", "Commute")
        private val VERSIONS = listOf("Remix", "Live", "Acoustic", "Demo", "Radio Edit", "Extended Mix", "Remastered 2011")
        private val ENSEMBLES = listOf("Quartet", "Trio", "Orchestra", "Collective", "Band", "Ensemble", "Project")
        private val FIRST_NAMES = listOf(
            "Ava", "Leo", "Mila", "Noah", "Yuki", "Aria", "Kai", "Nina", "Omar", "Lena", "Hugo", "Sofia", "Ezra",
            "Ines", "Felix", "Hana", "Mateo", "Zara", "Theo", "Maya", "Jonas", "Amara", "Rafael", "Elif", "Soren",
        )
        private val LAST_NAMES = listOf(
            "Moreau", "Tanaka", "Silva", "Novak", "Kim", "Okafor", "Lindqvist", "Rossi", "Haddad", "Fischer",
            "Nakamura", "Costa", "Ivanova", "Park", "Mensah", "Larsen", "Duarte", "Sato", "Kowalski", "Reyes",
        )
        private val UNICODE_ARTISTS = listOf(
            "坂本 美雨", "아이유 오케스트라", "Сергей Волков", "Ελένη Παππά", "عمر الشريف", "夜の街", "星野 灯",
            "빛과 소금", "Мария Лебедева", "Δημήτρης Ζ.", "فرقة النيل", "雨のち晴れ", "Björk Æsir", "Zoë & Chloé",
        )
        private val UNICODE_TITLES = listOf(
            "夜明けのうた", "사랑의 노래", "Белые ночи", "Θάλασσα", "حبيبي", "東京の雨", "꿈의 정원", "Звёзды",
            "Καλοκαίρι", "ليلة", "桜の下で", "다시 만나요", "Café Noir", "Déjà Vu", "Für immer", "✨ Stardust ✨",
            "🌙 Moonlight", "Señorita", "Ñandú", "Çok Güzel", "Ostrava ↗", "Übermensch",
        )
    }
}
