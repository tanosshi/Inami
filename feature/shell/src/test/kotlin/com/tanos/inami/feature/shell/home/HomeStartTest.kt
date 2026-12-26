package com.tanos.inami.feature.shell.home

import com.tanos.inami.data.ScanState
import com.tanos.inami.feature.shell.home.HomeStartOption.ALLOW_ACCESS
import com.tanos.inami.feature.shell.home.HomeStartOption.CHOOSE_FOLDER
import com.tanos.inami.feature.shell.home.HomeStartOption.FIND_ONLINE
import com.tanos.inami.feature.shell.home.HomeStartOption.RELAX
import com.tanos.inami.model.UserGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeStartTest {
    private fun options(vararg goals: UserGoal, allowed: Boolean = true, online: Boolean = true) =
        homeStartOptions(goals.toSet(), allowed, online)

    @Test
    fun `without an answer the phone's own music comes first`() {
        assertEquals(listOf(CHOOSE_FOLDER, FIND_ONLINE, RELAX), options())
    }

    @Test
    fun `the order follows what someone wants Inami for`() {
        assertEquals(listOf(FIND_ONLINE, CHOOSE_FOLDER, RELAX), options(UserGoal.FIND_ONLINE))
        assertEquals(listOf(RELAX, CHOOSE_FOLDER, FIND_ONLINE), options(UserGoal.RELAX))
        assertEquals(listOf(CHOOSE_FOLDER, RELAX, FIND_ONLINE), options(UserGoal.MY_MUSIC, UserGoal.RELAX))
    }

    @Test
    fun `without permission it is asked for, and a folder still works`() {
        assertEquals(listOf(ALLOW_ACCESS, CHOOSE_FOLDER, FIND_ONLINE, RELAX), options(allowed = false))
    }

    @Test
    fun `nothing online is offered where there is nothing online`() {
        assertEquals(listOf(CHOOSE_FOLDER, RELAX), options(UserGoal.FIND_ONLINE, online = false))
    }

    @Test
    fun `a car offers music only`() {
        val options = homeStartOptions(setOf(UserGoal.RELAX), audioAllowed = true, canFindOnline = true, inCar = true)
        assertEquals(listOf(HomeStartOption.CHOOSE_FOLDER, HomeStartOption.FIND_ONLINE), options)
        assertEquals("There are no songs in this car yet.", homeStartDetail(ScanState.Idle, allowed = true, folderFailed = false, inCar = true))
    }

    @Test
    fun `the sentence says what is going on`() {
        assertEquals("45 of 320 songs", homeStartDetail(ScanState.Scanning(45, 320), allowed = true, folderFailed = true))
        assertNull(homeStartDetail(ScanState.Idle, allowed = false, folderFailed = false))
        assertEquals("There are no songs on this phone yet.", homeStartDetail(ScanState.Idle, allowed = true, folderFailed = false))
    }
}
