package com.tanos.inami.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalDefaultsTest {
    private val fresh = AppSettings()

    private fun answer(vararg goals: UserGoal) = GoalDefaults.answer(fresh, goals.toSet())

    @Test
    fun `home grows one section a week and offers each only once`() {
        val first = HomeLayout().grown(HomeSection.YOUR_WEEK, 20_000)
        assertTrue(first.isVisible(HomeSection.YOUR_WEEK))
        assertEquals(HomeSection.YOUR_WEEK, first.growth.fresh)
        assertSame(first, first.grown(HomeSection.ON_THIS_DAY, 20_006))
        assertTrue(first.grown(HomeSection.ON_THIS_DAY, 20_007).isVisible(HomeSection.ON_THIS_DAY))

        val hidden = first.withVisible(HomeSection.YOUR_WEEK, false)
        assertTrue(GoalDefaults.growsHome(hidden, emptySet()))
        assertSame(hidden, hidden.grown(HomeSection.YOUR_WEEK, 20_100))
    }

    @Test
    fun `an arranged home only grows when asked to`() {
        val simple = answer(UserGoal.MY_MUSIC)
        assertTrue(GoalDefaults.growsHome(simple.homeLayout, simple.goals))

        val arranged = HomeLayout().moved(HomeSection.TOP_ARTISTS, HomeSection.SHORTCUTS, after = false)
        assertFalse(GoalDefaults.growsHome(arranged, emptySet()))
        assertTrue(GoalDefaults.growsHome(arranged.copy(growth = HomeGrowth(choice = true)), emptySet()))
    }

    private fun AppSettings.shownOnHome() = homeLayout.ordered.filter { it.visible }.map { it.section }

    @Test
    fun `my music alone gets a short home and stays offline`() {
        val settings = answer(UserGoal.MY_MUSIC)

        assertEquals(listOf(HomeSection.SHORTCUTS, HomeSection.QUICK_PICKS, HomeSection.RECENTLY_ADDED), settings.shownOnHome())
        assertEquals(LyricsSource.LOCAL_ONLY, settings.lyricsSource)
    }

    @Test
    fun `goals that live online look for lyrics online`() {
        listOf(UserGoal.FIND_ONLINE, UserGoal.MOVE_IN, UserGoal.SING_ALONG).forEach { goal ->
            assertEquals(goal.name, LyricsSource.PREFER_ONLINE, answer(goal).lyricsSource)
        }
    }

    @Test
    fun `other goals leave lyrics alone`() {
        listOf(UserGoal.SOULSEEK, UserGoal.RELAX, UserGoal.STATS).forEach { goal ->
            assertEquals(goal.name, LyricsSource.LOCAL_ONLY, answer(goal).lyricsSource)
        }
    }

    @Test
    fun `relaxing puts the sounds on home`() {
        assertTrue(answer(UserGoal.RELAX).homeLayout.isVisible(HomeSection.RELAXING_SOUNDS))
        assertFalse(fresh.homeLayout.isVisible(HomeSection.RELAXING_SOUNDS))
        assertEquals(
            listOf(HomeSection.SHORTCUTS, HomeSection.RELAXING_SOUNDS, HomeSection.QUICK_PICKS, HomeSection.RECENTLY_ADDED),
            answer(UserGoal.MY_MUSIC, UserGoal.RELAX).shownOnHome(),
        )
    }

    @Test
    fun `the ambience button comes with relaxing, or by hand`() {
        assertFalse(fresh.ambienceInPlayer)
        assertFalse(answer(UserGoal.MY_MUSIC, UserGoal.FIND_ONLINE).ambienceInPlayer)
        assertTrue(answer(UserGoal.MY_MUSIC, UserGoal.RELAX).ambienceInPlayer)
        fun AppSettings.withButton(shown: Boolean) = copy(ambience = ambience.copy(showInPlayer = shown))
        assertTrue(answer(UserGoal.MY_MUSIC).withButton(true).ambienceInPlayer)
        assertFalse(answer(UserGoal.RELAX).withButton(false).ambienceInPlayer)
    }

    @Test
    fun `stats bring back what was played on this day`() {
        assertTrue(answer(UserGoal.STATS).homeLayout.isVisible(HomeSection.ON_THIS_DAY))
    }

    @Test
    fun `no goal switches anything online on`() {
        val settings = GoalDefaults.answer(fresh, UserGoal.entries.toSet())

        assertFalse(settings.streamingEnabled)
        assertFalse(settings.soundCloudSearchEnabled)
        assertFalse(settings.soulseekEnabled)
        assertFalse(settings.autoEnrichEnabled)
        assertFalse(settings.scrobblingEnabled)
        assertEquals(fresh.metadataEnricherOptions, settings.metadataEnricherOptions)
    }

    @Test
    fun `a new answer replaces the old starting values`() {
        val changedMind = GoalDefaults.answer(answer(UserGoal.FIND_ONLINE, UserGoal.RELAX), setOf(UserGoal.MY_MUSIC))

        assertEquals(LyricsSource.LOCAL_ONLY, changedMind.lyricsSource)
        assertEquals(answer(UserGoal.MY_MUSIC).homeLayout, changedMind.homeLayout)
    }

    @Test
    fun `what someone chose themselves stays`() {
        val hidden = fresh.homeLayout.ordered.map { if (it.section == HomeSection.LAST_FM) it.copy(visible = false) else it }
        val own = fresh.copy(lyricsSource = LyricsSource.NONE, homeLayout = fresh.homeLayout.copy(sections = hidden))

        val settings = GoalDefaults.answer(own, setOf(UserGoal.FIND_ONLINE, UserGoal.RELAX))

        assertEquals(LyricsSource.NONE, settings.lyricsSource)
        assertEquals(own.homeLayout, settings.homeLayout)
    }

    @Test
    fun `the same answer again changes nothing, even after going back to a starting value`() {
        val back = answer(UserGoal.FIND_ONLINE).copy(lyricsSource = LyricsSource.LOCAL_ONLY)

        assertSame(back, GoalDefaults.answer(back, setOf(UserGoal.FIND_ONLINE)))
    }
}
