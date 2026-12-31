package com.tanos.inami.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    init {
        capIdleWaits()
    }

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.pkg(PACKAGE).depth(0)), TIMEOUT_MS)
    }

    @Test
    fun libraryAndPlayer() {
        val steps = JourneySteps()
        rule.collect(packageName = PACKAGE, maxIterations = LIBRARY_ROUNDS) {
            launchToMainScreen()
            with(steps) {
                step("tracks scroll") {
                    openTab("Tracks")
                    flingList(TRACKS_LIST)
                }
                listOf("Albums", "Artists", "Playlists", "Home", "Tracks").forEach { tab ->
                    step("tab $tab") { openTab(tab) }
                }
                listOf("Albums", "Artists", "Playlists").forEach { tab ->
                    step("first item in $tab") { openFirstItemIn(tab) }
                }
                step("player") {
                    check(openPlayer()) { "the player didn't open" }
                    repeat(3) { tapIfPresent(By.desc("Next")) }
                    if (tapIfPresent(By.desc("Show lyrics"))) device.pressBack()
                    if (tapIfPresent(By.desc("Comments"))) device.pressBack()
                    tapIfPresent(By.desc("Pause"))
                }
            }
            closeFullPlayer()
        }
        // Only after the profile is written, so a missing page doesn't cost the rest of the recording.
        steps.requireAllDone()
    }

    private companion object {
        /** Over a minute each; a large library keeps turning up a few new rules for much longer. */
        const val LIBRARY_ROUNDS = 6
    }
}
