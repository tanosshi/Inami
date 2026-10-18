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
    fun libraryAndPlayer() = rule.collect(packageName = PACKAGE) {
        launchToMainScreen()

        optionalStep("tracks scroll") {
            openTab("Tracks")
            flingList(TRACKS_LIST)
        }
        listOf("Albums", "Artists", "Playlists", "Home", "Tracks").forEach { tab ->
            optionalStep("tab $tab") { openTab(tab) }
        }
        listOf("Albums", "Artists", "Playlists").forEach { tab ->
            optionalStep("first item in $tab") { openFirstItemIn(tab) }
        }
        optionalStep("player") {
            if (openPlayer()) {
                repeat(3) { tapIfPresent(By.desc("Next")) }
                if (tapIfPresent(By.desc("Show lyrics"))) device.pressBack()
                if (tapIfPresent(By.desc("Comments"))) device.pressBack()
                tapIfPresent(By.desc("Pause"))
            }
        }
        closeFullPlayer()
    }
}
