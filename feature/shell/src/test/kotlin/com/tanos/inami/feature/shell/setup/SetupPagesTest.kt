package com.tanos.inami.feature.shell.setup

import com.tanos.inami.model.UserGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupPagesTest {
    private val basics = listOf(
        SetupPage.WELCOME, SetupPage.GOALS, SetupPage.LIBRARY, SetupPage.PERSONALIZE, SetupPage.LAYOUT, SetupPage.ROUNDUP,
    )

    private fun pages(vararg goals: UserGoal, online: Boolean = true) =
        setupPages(goals.toSet(), hasSearch = online, hasSoulseek = online)

    @Test
    fun `playing your own music needs only the basics`() {
        assertEquals(basics, pages())
        assertEquals(basics, pages(UserGoal.MY_MUSIC))
    }

    @Test
    fun `the layout is asked about whatever was picked`() {
        UserGoal.entries.forEach { goal -> assertTrue(goal.name, SetupPage.LAYOUT in pages(goal, online = false)) }
    }

    @Test
    fun `every goal brings the page it is about`() {
        mapOf(
            UserGoal.FIND_ONLINE to SetupPage.SOURCES,
            UserGoal.MOVE_IN to SetupPage.IMPORT,
            UserGoal.SOULSEEK to SetupPage.SOULSEEK,
            UserGoal.SING_ALONG to SetupPage.LYRICS,
            UserGoal.STATS to SetupPage.LAST_FM,
        ).forEach { (goal, page) ->
            assertTrue(goal.name, page in pages(goal))
            assertFalse(goal.name, page in pages(UserGoal.MY_MUSIC))
        }
    }

    @Test
    fun `songs are read before playlists are matched against them`() {
        val shown = pages(UserGoal.MOVE_IN)

        assertTrue(shown.indexOf(SetupPage.LIBRARY) < shown.indexOf(SetupPage.IMPORT))
        assertTrue(shown.indexOf(SetupPage.IMPORT) < shown.indexOf(SetupPage.SOURCES))
    }

    @Test
    fun `sounds to relax with are on Home and need no page here`() {
        assertEquals(basics, pages(UserGoal.RELAX))
    }

    @Test
    fun `nobody is asked to sign in to Last fm when it refuses the key`() {
        assertFalse(SetupPage.LAST_FM in setupPages(setOf(UserGoal.STATS), hasSearch = true, hasSoulseek = true, lastFmWorks = false))
    }

    @Test
    fun `an odd first tile takes a whole row`() {
        assertEquals(listOf(listOf(1), listOf(2, 3), listOf(4, 5)), tileRows(listOf(1, 2, 3, 4, 5), columns = 2))
        assertEquals(listOf(listOf(1, 2), listOf(3, 4)), tileRows(listOf(1, 2, 3, 4), columns = 2))
        assertEquals(listOf(listOf(1), listOf(2)), tileRows(listOf(1, 2), columns = 1))
    }

    @Test
    fun `every page belongs to someone`() {
        assertEquals(SetupPage.entries, pages(*UserGoal.entries.toTypedArray()))
    }

    @Test
    fun `a build without online music never asks about it`() {
        val shown = pages(*UserGoal.entries.toTypedArray(), online = false)

        assertFalse(SetupPage.SOURCES in shown)
        assertFalse(SetupPage.SOULSEEK in shown)
    }
}
