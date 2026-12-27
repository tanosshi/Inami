package com.tanos.inami.model

/** An answer to "What do you want Inami for?". It never locks, removes or switches on a feature. */
enum class UserGoal { MY_MUSIC, FIND_ONLINE, MOVE_IN, SOULSEEK, RELAX, SING_ALONG, STATS }

/** The starting values behind the answers. Nothing that talks to a server is switched on here. */
object GoalDefaults {
    private val factory = AppSettings()

    /** Moves what still has a starting value over to [goals]; whatever the person changed since stays. */
    fun answer(settings: AppSettings, goals: Set<UserGoal>): AppSettings {
        if (goals == settings.goals) return settings
        val layout = settings.homeLayout
        val sections = if (isArranged(layout, settings.goals)) {
            layout.ordered
        } else {
            homeSections(goals).map { if (it.section in layout.growth.offered) it.copy(visible = layout.isVisible(it.section)) else it }
        }
        return settings.copy(
            goals = goals,
            lyricsSource = settle(settings.lyricsSource, factory.lyricsSource, lyrics(settings.goals), lyrics(goals)),
            homeLayout = if (sections == layout.ordered) layout else layout.copy(sections = sections),
        )
    }

    /** Whether the person moved, showed or hid sections. What the goals or [HomeGrowth] changed doesn't count. */
    fun isArranged(layout: HomeLayout, goals: Set<UserGoal>): Boolean {
        fun List<HomeSectionSetting>.own() = map { if (it.section in layout.growth.offered) it.copy(visible = true) else it }
        val current = layout.ordered.own()
        return current != factory.homeLayout.ordered.own() && current != homeSections(goals).own()
    }

    /** "Grow Home with me": on by default, but a Home someone arranged is left alone unless they switch it on. */
    fun growsHome(layout: HomeLayout, goals: Set<UserGoal>): Boolean = layout.growth.choice ?: !isArranged(layout, goals)

    private fun <T> settle(current: T, factory: T, before: T, after: T): T =
        if (current == factory || current == before) after else current

    private fun lyrics(goals: Set<UserGoal>): LyricsSource =
        if (goals.any(wantLyrics::contains)) LyricsSource.PREFER_ONLINE else factory.lyricsSource

    private fun homeSections(goals: Set<UserGoal>): List<HomeSectionSetting> {
        val justMyMusic = goals - UserGoal.RELAX == setOf(UserGoal.MY_MUSIC)
        return factory.homeLayout.ordered.map { setting ->
            setting.copy(
                visible = when (setting.section) {
                    HomeSection.RELAXING_SOUNDS -> UserGoal.RELAX in goals
                    HomeSection.ON_THIS_DAY -> UserGoal.STATS in goals
                    else -> if (justMyMusic) setting.section in simpleHome else setting.visible
                },
            )
        }
    }

    private val wantLyrics = setOf(UserGoal.FIND_ONLINE, UserGoal.MOVE_IN, UserGoal.SING_ALONG)
    private val simpleHome = setOf(HomeSection.SHORTCUTS, HomeSection.QUICK_PICKS, HomeSection.RECENTLY_ADDED)
}
