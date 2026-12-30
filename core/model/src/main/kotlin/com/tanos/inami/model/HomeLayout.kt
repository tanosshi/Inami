package com.tanos.inami.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

@Serializable
enum class HomeSection(
    val label: String,
    val description: String,
    val defaultVisible: Boolean = true,
    /** The listening window the section ranks from by default; null for sections without one. */
    val defaultRange: HomeRange? = null,
) {
    SHORTCUTS("Shortcuts", "Recently played, added, most played and favourites"),
    RELAXING_SOUNDS("Relaxing sounds", "Rain, ocean, streams and noise, playing with one tap", defaultVisible = false),
    NEW_RELEASES("New releases", "Fresh music from the artists you play the most", defaultVisible = false, defaultRange = HomeRange.YEAR),
    ON_THIS_DAY("On this day", "What you played on this date in earlier years", defaultVisible = false),
    YOUR_WEEK("Your week", "Listening time per day; tap a day to hear it again", defaultVisible = false),
    LINE_FOR_TODAY("A line for today", "A lyric from a song you have on repeat these days", defaultVisible = false),
    SPEED_DIAL("Speed dial", "Swipeable pages of the songs you reach for most", defaultRange = HomeRange.MONTH),
    QUICK_PLAYLISTS("Quick playlists", "Jump straight into your playlists", defaultVisible = false),
    MADE_FOR_YOU("Made for you", "A carousel of picks from what you play the most", defaultRange = HomeRange.THREE_MONTHS),
    QUICK_PICKS("Quick picks", "Songs you played recently, ready to go again", defaultVisible = false),
    TOP_ARTISTS("Top artists", "Artists you listen to the most", defaultRange = HomeRange.SIX_MONTHS),
    YOUR_TASTE("Your taste", "Genre cloud weighted by your listening", defaultRange = HomeRange.MONTH),
    FORGOTTEN_FAVOURITES("Forgotten favourites", "Songs you once loved and haven't played for a while", defaultVisible = false),
    ALMOST_THERE("Almost there", "Songs about to reach a round number of plays", defaultVisible = false),
    MATCH_MY_PACE("Match my pace", "Songs that fit the speed you walk or run at", defaultVisible = false),
    STILL_UNHEARD("Still unheard", "Songs in your library you never played", defaultVisible = false),
    RECENTLY_ADDED("Recently added", "Newest songs in your library"),
    LAST_FM("Last.fm", "Scrobbles, weekly charts, discover and loved tracks"),
    ;

    val hasRange: Boolean get() = defaultRange != null
}

/** How far back a Home section looks at your listening, here and on Last.fm. */
@Serializable
enum class HomeRange(val label: String, val shortLabel: String, val days: Long?, val lastFmPeriod: LastFmPeriod) {
    WEEK("This week", "Week", 7, LastFmPeriod.WEEK),
    MONTH("This month", "Month", 30, LastFmPeriod.MONTH),
    THREE_MONTHS("Last 3 months", "3 months", 90, LastFmPeriod.QUARTER),
    SIX_MONTHS("Last 6 months", "6 months", 182, LastFmPeriod.HALF_YEAR),
    YEAR("This year", "Year", 365, LastFmPeriod.YEAR),
    ALL_TIME("All time", "All time", null, LastFmPeriod.OVERALL),
    ;

    /** The window as it reads after a section name: "Top artists this week", "Top artists past 3 months". */
    val sectionSuffix: String
        get() = when (this) {
            WEEK -> "this week"
            MONTH -> "this month"
            THREE_MONTHS -> "past 3 months"
            SIX_MONTHS -> "past 6 months"
            YEAR -> "this year"
            ALL_TIME -> "all time"
        }

    /** Start of the window in epoch seconds, or null for all time. */
    fun sinceSec(nowSec: Long): Long? = days?.let { nowSec - it * SECONDS_PER_DAY }

    private companion object {
        const val SECONDS_PER_DAY = 86_400L
    }
}

@Serializable
enum class HomeDataSource(val label: String, val description: String) {
    STREAMED("Streamed in Inami", "Online songs you play often here"),
    LAST_FM("Last.fm", "Your scrobbled favourites, even ones not on this device"),
    YOUTUBE_MUSIC("YouTube Music", "Your YouTube Music history and liked songs"),
}

/** How Home draws its sections. Which ones show, and in what order, is the same in every style. */
@Serializable
enum class HomeStyle { STANDARD, BIG_BUTTON, TWO_COLUMNS, TITLE, SENTENCE, CHART }

@Serializable
data class HomeSectionSetting(val section: HomeSection, val visible: Boolean = true)

/** Skips sections a later version removed, so a layout saved before that still loads instead of resetting. */
internal object HomeSectionListSerializer :
    JsonTransformingSerializer<List<HomeSectionSetting>>(ListSerializer(HomeSectionSetting.serializer())) {
    private val known = HomeSection.entries.mapTo(HashSet()) { it.name }

    override fun transformDeserialize(element: JsonElement): JsonElement {
        if (element !is JsonArray) return element
        return JsonArray(element.filter { entry -> ((entry as? JsonObject)?.get("section") as? JsonPrimitive)?.content in known })
    }
}

@Serializable
data class HomeLayout(
    @Serializable(with = HomeSectionListSerializer::class)
    val sections: List<HomeSectionSetting> = DEFAULT_SECTIONS,
    val dataSources: Set<HomeDataSource> = HomeDataSource.entries.toSet(),
    val newReleases: NewReleaseSettings = NewReleaseSettings(),
    val ranges: Map<HomeSection, HomeRange> = emptyMap(),
    /** Beats a minute last picked in Match my pace. */
    val paceBpm: Int = DEFAULT_PACE_BPM,
    val growth: HomeGrowth = HomeGrowth(),
    val style: HomeStyle = HomeStyle.STANDARD,
) {
    fun rangeOf(section: HomeSection): HomeRange? = section.defaultRange?.let { ranges[section] ?: it }

    /**
     * Saved order plus any section added in a newer version, so updates never lose a section. A new section lands
     * right after the section it follows by default, rather than at the bottom.
     */
    val ordered: List<HomeSectionSetting>
        get() {
            val result = sections.distinctBy { it.section }.toMutableList()
            DEFAULT_SECTIONS.forEachIndexed { index, default ->
                if (result.any { it.section == default.section }) return@forEachIndexed
                val previous = DEFAULT_SECTIONS.subList(0, index).lastOrNull { prior -> result.any { it.section == prior.section } }
                val at = previous?.let { prior -> result.indexOfFirst { it.section == prior.section } + 1 } ?: result.size
                result.add(at, HomeSectionSetting(default.section, default.section.defaultVisible))
            }
            HomeSection.entries.filter { section -> result.none { it.section == section } }
                .forEach { result += HomeSectionSetting(it, it.defaultVisible) }
            return result
        }

    fun isVisible(section: HomeSection): Boolean = ordered.firstOrNull { it.section == section }?.visible ?: section.defaultVisible

    fun withVisible(section: HomeSection, visible: Boolean): HomeLayout =
        copy(sections = ordered.map { if (it.section == section) it.copy(visible = visible) else it })

    /** Puts [section] right before or after [neighbour], past any hidden sections between them. */
    fun moved(section: HomeSection, neighbour: HomeSection, after: Boolean): HomeLayout {
        if (section == neighbour) return this
        val (moving, others) = ordered.partition { it.section == section }
        val at = others.indexOfFirst { it.section == neighbour } + if (after) 1 else 0
        return copy(sections = others.take(at) + moving + others.drop(at))
    }

    companion object {
        const val DEFAULT_PACE_BPM = 120
        val PACE_RANGE = 60..200

        val DEFAULT_SECTIONS: List<HomeSectionSetting> = listOf(
            HomeSection.SHORTCUTS,
            HomeSection.RELAXING_SOUNDS,
            HomeSection.NEW_RELEASES,
            HomeSection.ON_THIS_DAY,
            HomeSection.YOUR_WEEK,
            HomeSection.LINE_FOR_TODAY,
            HomeSection.MADE_FOR_YOU,
            HomeSection.SPEED_DIAL,
            HomeSection.QUICK_PLAYLISTS,
            HomeSection.TOP_ARTISTS,
            HomeSection.YOUR_TASTE,
            HomeSection.QUICK_PICKS,
            HomeSection.FORGOTTEN_FAVOURITES,
            HomeSection.ALMOST_THERE,
            HomeSection.MATCH_MY_PACE,
            HomeSection.STILL_UNHEARD,
            HomeSection.RECENTLY_ADDED,
            HomeSection.LAST_FM,
        ).map { HomeSectionSetting(it, it.defaultVisible) }
    }
}
