package com.tanos.inami.feature.library.browse

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.Church
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Cyclone
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nightlife
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Stadium
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Keyword rules, most specific first: "folk metal" must hit metal before folk. Keywords match whole
 * words of the normalized name, so "dancehall" never reads as dance and "dubstep" never as dub.
 */
private val GenreIconRules: List<Pair<List<String>, ImageVector>> = listOf(
    listOf("christmas", "holiday", "xmas", "winter") to Icons.Rounded.AcUnit,
    listOf("children", "kids", "nursery", "lullaby") to Icons.Rounded.ChildCare,
    listOf("gospel", "christian", "worship", "religious", "hymn", "spiritual") to Icons.Rounded.Church,
    listOf("anime", "vocaloid") to Icons.Rounded.Animation,
    listOf("soundtrack", "score", "film", "ost", "cinematic", "trailer") to Icons.Rounded.Movie,
    listOf("musical", "broadway", "opera", "cabaret") to Icons.Rounded.TheaterComedy,
    listOf("video game", "game", "chiptune", "8 bit", "8bit", "bitpop") to Icons.Rounded.SportsEsports,
    listOf("synthwave", "vaporwave", "retrowave", "outrun", "darksynth", "darkwave", "coldwave", "city pop") to
        Icons.Rounded.WbTwilight,
    listOf("metal", "metalcore", "djent", "deathcore", "grindcore", "mathcore", "thrash", "doom", "sludge") to
        Icons.Rounded.ElectricBolt,
    listOf("punk", "hardcore", "emo", "emocore", "screamo", "riot grrrl", "oi") to Icons.Rounded.Whatshot,
    listOf("shoegaze", "dream pop", "dreampop", "post rock", "space rock", "slowcore") to Icons.Rounded.Cloud,
    listOf("psychedelic", "psych", "acid", "stoner", "krautrock") to Icons.Rounded.Cyclone,
    listOf("experimental", "avant garde", "noise", "glitch", "musique concrete") to Icons.Rounded.Science,
    listOf("techno", "industrial", "ebm", "idm", "electro") to Icons.Rounded.Memory,
    listOf(
        "electronic", "electronica", "edm", "house", "trance", "dubstep", "drumstep", "drum and bass", "drum bass", "dnb",
        "jungle", "uk garage", "breakbeat", "hardstyle", "bass", "future bass", "dance", "club", "eurodance",
    ) to Icons.Rounded.GraphicEq,
    listOf("disco", "funk", "boogie", "nu disco") to Icons.Rounded.Nightlife,
    listOf("hip hop", "hiphop", "rap", "trap", "drill", "grime", "phonk", "boom bap") to Icons.Rounded.Mic,
    listOf("r b", "rnb", "soul", "motown", "neo soul", "quiet storm") to Icons.Rounded.Favorite,
    listOf("k pop", "kpop", "j pop", "jpop", "c pop", "cpop", "idol") to Icons.Rounded.Stars,
    listOf("hyperpop", "pop", "synthpop", "electropop", "dance pop", "bubblegum", "teen pop") to Icons.Rounded.AutoAwesome,
    listOf("lo fi", "lofi", "chillhop", "jazzhop", "study") to Icons.Rounded.Coffee,
    listOf("ambient", "chill", "chillout", "chillwave", "downtempo", "new age", "meditation", "relax", "drone", "trip hop") to Icons.Rounded.Spa,
    listOf("jazz", "swing", "bebop", "bossa", "big band", "fusion") to Icons.Rounded.Nightlife,
    listOf("blues") to Icons.Rounded.NightsStay,
    listOf("classical", "orchestral", "baroque", "romantic era", "piano", "instrumental", "chamber", "neoclassical") to
        Icons.Rounded.Piano,
    listOf("reggae", "ska", "dancehall", "dub", "tropical", "island") to Icons.Rounded.BeachAccess,
    listOf("latin", "reggaeton", "salsa", "samba", "tango", "flamenco", "cumbia", "bachata", "mpb", "party") to
        Icons.Rounded.Celebration,
    listOf("country", "bluegrass", "americana", "western", "honky tonk") to Icons.Rounded.Landscape,
    listOf("folk", "acoustic", "celtic", "traditional", "indie folk") to Icons.Rounded.Park,
    listOf("singer songwriter", "songwriter", "poetry") to Icons.Rounded.EditNote,
    listOf("spoken word", "comedy", "podcast", "audiobook", "female vocalists", "male vocalists", "vocal", "a cappella") to
        Icons.Rounded.RecordVoiceOver,
    listOf("world", "afrobeat", "afrobeats", "african", "arabic", "indian", "bollywood", "turkish", "balkan") to
        Icons.Rounded.Public,
    listOf("indie", "alternative", "alt", "bedroom", "underground") to Icons.Rounded.Headphones,
    listOf("rock", "grunge", "britpop", "garage", "surf", "rockabilly", "post grunge") to Icons.Rounded.Speaker,
    listOf("live", "seen live", "stadium", "concert") to Icons.Rounded.Stadium,
    listOf("50s", "60s", "70s", "80s", "90s", "00s", "oldies", "retro", "classic", "vintage") to Icons.Rounded.History,
    listOf("workout", "gym", "running", "energetic", "motivation") to Icons.Rounded.FitnessCenter,
    listOf("sleep", "night", "nocturnal", "late night") to Icons.Rounded.Bedtime,
    listOf("summer", "sunny", "sunshine") to Icons.Rounded.WbSunny,
    listOf("rain", "rainy", "autumn") to Icons.Rounded.Umbrella,
    listOf("sad", "melancholy", "melancholic", "depressive") to Icons.Rounded.WaterDrop,
    listOf("love", "romantic", "romance") to Icons.Rounded.Favorite,
    listOf("happy", "feel good", "upbeat", "fun") to Icons.Rounded.Mood,
)

private val NonWordRun = Regex("[^a-z0-9]+")

private fun normalizedGenre(name: String): String =
    name.lowercase().replace("&", " ").replace(NonWordRun, " ").trim()

fun genreIcon(name: String): ImageVector {
    val normalized = normalizedGenre(name)
    if (normalized.isEmpty()) return Icons.Rounded.MusicNote
    val padded = " $normalized "
    return GenreIconRules.firstOrNull { (keywords, _) ->
        keywords.any { keyword -> padded.contains(" $keyword ") }
    }?.second ?: Icons.Rounded.MusicNote
}

data class GenreTone(val container: Color, val content: Color)

fun genreTone(name: String, colors: ColorScheme): GenreTone =
    when (Math.floorMod(normalizedGenre(name).hashCode(), 4)) {
        0 -> GenreTone(colors.primaryContainer, colors.onPrimaryContainer)
        1 -> GenreTone(colors.secondaryContainer, colors.onSecondaryContainer)
        2 -> GenreTone(colors.tertiaryContainer, colors.onTertiaryContainer)
        else -> GenreTone(colors.surfaceContainerHighest, colors.onSurface)
    }
