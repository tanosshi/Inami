package com.tanos.inami.model

/** An answer to "What do you want Inami for?". It never locks, removes or switches on a feature. */
enum class UserGoal { MY_MUSIC, FIND_ONLINE, MOVE_IN, SOULSEEK, BEST_SOUND, RELAX, SING_ALONG, STATS }

/** The starting values behind the answers. Nothing that talks to a server is switched on here. */
object GoalDefaults {
    private val factory = AppSettings()

    /** Moves what still has a starting value over to [goals]; whatever the person changed since stays. */
    fun answer(settings: AppSettings, goals: Set<UserGoal>): AppSettings {
        if (goals == settings.goals) return settings
        val sections = settle(
            current = settings.homeLayout.ordered,
            factory = factory.homeLayout.ordered,
            before = homeSections(settings.goals),
            after = homeSections(goals),
        )
        return settings.copy(
            goals = goals,
            lyricsSource = settle(settings.lyricsSource, factory.lyricsSource, lyrics(settings.goals), lyrics(goals)),
            homeLayout = if (sections == settings.homeLayout.ordered) settings.homeLayout else settings.homeLayout.copy(sections = sections),
        )
    }

    /** What depends on choices made after the question, so it waits until setup ends. */
    fun finish(settings: AppSettings): AppSettings {
        val lossless = UserGoal.BEST_SOUND in settings.goals && settings.soulseekEnabled &&
            settings.streamLikeDownloadSource == factory.streamLikeDownloadSource
        return if (lossless) settings.copy(streamLikeDownloadSource = StreamLikeDownloadSource.SOULSEEK) else settings
    }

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
