package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class HomeSection(val label: String, val description: String, val defaultVisible: Boolean = true) {
    SHORTCUTS("Shortcuts", "Recently played, added, most played and favourites"),
    NEW_RELEASES("New releases", "Fresh music from the artists you play the most", defaultVisible = false),
    ON_THIS_DAY("On this day", "What you played on this date in earlier years"),
    REDISCOVER("Rediscover", "Old favourites you haven't played in a while"),
    SPEED_DIAL("Speed dial", "Swipeable pages of the songs you reach for most"),
    QUICK_PLAYLISTS("Quick playlists", "Jump straight into your playlists", defaultVisible = false),
    MADE_FOR_YOU("Made for you", "A carousel of picks from what you play the most"),
    QUICK_PICKS("Quick picks", "Songs you played recently, ready to go again", defaultVisible = false),
    TOP_ARTISTS("Top artists", "Artists you listen to the most"),
    YOUR_TASTE("Your taste", "Genre cloud weighted by your listening"),
    RECENTLY_ADDED("Recently added", "Newest songs in your library"),
    LAST_FM("Last.fm", "Scrobbles, weekly charts, discover and loved tracks"),
}

@Serializable
enum class HomeDataSource(val label: String, val description: String) {
    STREAMED("Streamed in Inami", "Online songs you play often here"),
    LAST_FM("Last.fm", "Your scrobbled favourites, even ones not on this device"),
    YOUTUBE_MUSIC("YouTube Music", "Your YouTube Music history and liked songs"),
}

@Serializable
data class HomeSectionSetting(val section: HomeSection, val visible: Boolean = true)

@Serializable
data class HomeLayout(
    val sections: List<HomeSectionSetting> = DEFAULT_SECTIONS,
    /** Show a hint card where a section has nothing to show yet instead of hiding it. */
    val showPlaceholders: Boolean = true,
    val dataSources: Set<HomeDataSource> = HomeDataSource.entries.toSet(),
    val newReleases: NewReleaseSettings = NewReleaseSettings(),
) {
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

    companion object {
        val DEFAULT_SECTIONS: List<HomeSectionSetting> = listOf(
            HomeSection.SHORTCUTS,
            HomeSection.NEW_RELEASES,
            HomeSection.ON_THIS_DAY,
            HomeSection.MADE_FOR_YOU,
            HomeSection.REDISCOVER,
            HomeSection.SPEED_DIAL,
            HomeSection.QUICK_PLAYLISTS,
            HomeSection.TOP_ARTISTS,
            HomeSection.YOUR_TASTE,
            HomeSection.QUICK_PICKS,
            HomeSection.RECENTLY_ADDED,
            HomeSection.LAST_FM,
        ).map { HomeSectionSetting(it, it.defaultVisible) }
    }
}
