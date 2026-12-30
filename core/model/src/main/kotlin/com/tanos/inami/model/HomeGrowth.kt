package com.tanos.inami.model

import kotlinx.serialization.Serializable

/** How far "Grow Home with me" got: Home adds a section by itself once there is something to show in it. */
@Serializable
data class HomeGrowth(
    /** What the person picked; null follows the default, which is on until they arrange Home themselves. */
    val choice: Boolean? = null,
    /** Sections Home added by itself. Each is offered once, so a hidden one never comes back on its own. */
    val offered: Set<HomeSection> = emptySet(),
    /** The section that still shows why it is there. */
    val fresh: HomeSection? = null,
    val lastEpochDay: Long = 0L,
) {
    /** One section at a time, with a week to get used to it. A clock that went backwards doesn't block growing. */
    fun isDue(epochDay: Long): Boolean = epochDay - lastEpochDay !in 0 until DAYS_BETWEEN

    companion object {
        const val DAYS_BETWEEN = 7L

        /** What Home can add, in the order it is tried. */
        val SECTIONS = listOf(HomeSection.YOUR_WEEK, HomeSection.FORGOTTEN_FAVOURITES, HomeSection.ON_THIS_DAY)
    }
}

/** Sections that could still be added. */
val HomeLayout.growable: List<HomeSection>
    get() = HomeGrowth.SECTIONS.filter { it !in growth.offered && !isVisible(it) }

/** Shows [section] as the new one. Unchanged when it was offered before, is already visible or comes too soon. */
fun HomeLayout.grown(section: HomeSection, epochDay: Long): HomeLayout {
    if (section !in growable || !growth.isDue(epochDay)) return this
    return withVisible(section, true)
        .copy(growth = growth.copy(offered = growth.offered + section, fresh = section, lastEpochDay = epochDay))
}

fun HomeLayout.withoutGrowthNote(): HomeLayout = if (growth.fresh == null) this else copy(growth = growth.copy(fresh = null))

/** The default sections again, in the style that was picked. A switched off growth stays off, and the next section keeps its distance. */
fun HomeLayout.reset(): HomeLayout = HomeLayout(
    dataSources = dataSources,
    growth = HomeGrowth(choice = growth.choice, lastEpochDay = growth.lastEpochDay),
    style = style,
)
