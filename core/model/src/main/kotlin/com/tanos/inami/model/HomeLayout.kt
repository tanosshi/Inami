package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class HomeSection(val label: String, val description: String, val defaultVisible: Boolean = true) {
    SHORTCUTS("Shortcuts", "Recently played, added, most played and favourites"),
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
data class HomeSectionSetting(val section: HomeSection, val visible: Boolean = true)

@Serializable
data class HomeLayout(
    val sections: List<HomeSectionSetting> = DEFAULT_SECTIONS,
    /** Show a hint card where a section has nothing to show yet instead of hiding it. */
    val showPlaceholders: Boolean = true,
) {
    /** Saved order plus any section added in a newer version, so updates never lose a section. */
    val ordered: List<HomeSectionSetting>
        get() {
            val saved = sections.distinctBy { it.section }
            val missing = HomeSection.entries.filter { section -> saved.none { it.section == section } }
                .map { HomeSectionSetting(it, it.defaultVisible) }
            return saved + missing
        }

    fun isVisible(section: HomeSection): Boolean = ordered.firstOrNull { it.section == section }?.visible ?: section.defaultVisible

    companion object {
        val DEFAULT_SECTIONS: List<HomeSectionSetting> = listOf(
            HomeSection.SHORTCUTS,
            HomeSection.MADE_FOR_YOU,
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
