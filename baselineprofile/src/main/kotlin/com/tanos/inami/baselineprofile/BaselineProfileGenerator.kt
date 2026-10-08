package com.tanos.inami.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses the device's existing library and player look; missing UI steps are skipped. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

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
        pressHome()
        startActivityAndWait()

        openTab("Tracks")
        flingList()
        listOf("Albums", "Artists", "Playlists", "Home", "Tracks").forEach { openTab(it) }

        openFirstItemIn("Albums")
        openFirstItemIn("Artists")
        openFirstItemIn("Playlists")

        openPlayer()
        repeat(3) { click(By.desc("Next")) }
        if (click(By.desc("Show lyrics"))) {
            device.waitForIdle()
            device.pressBack()
        }
        if (click(By.desc("Comments"))) {
            device.waitForIdle()
            device.pressBack()
        }
        click(By.desc("Pause"))
        device.pressBack()
    }

    private fun MacrobenchmarkScope.openTab(title: String) {
        click(By.text(Pattern.compile(Pattern.quote(title), Pattern.CASE_INSENSITIVE)))
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.flingList() {
        val list = device.wait(Until.findObject(By.scrollable(true)), TIMEOUT_MS) ?: return
        list.setGestureMargin(device.displayWidth / 5)
        repeat(3) { list.fling(Direction.DOWN) }
        repeat(2) { list.fling(Direction.UP) }
    }

    private fun MacrobenchmarkScope.openFirstItemIn(tab: String) {
        openTab(tab)
        val item = firstListItem() ?: return
        item.click()
        device.waitForIdle()
        flingList()
        device.pressBack()
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.openPlayer() {
        if (device.findObject(MiniPlayer) == null) {
            openTab("Tracks")
            firstListItem()?.click()
        }
        if (click(MiniPlayer)) device.waitForIdle()
    }

    private fun MacrobenchmarkScope.firstListItem(): UiObject2? =
        device.wait(Until.findObject(By.scrollable(true)), TIMEOUT_MS)?.findObject(By.clickable(true))

    private fun MacrobenchmarkScope.click(selector: BySelector): Boolean {
        val target = device.wait(Until.findObject(selector), TIMEOUT_MS) ?: return false
        target.click()
        device.waitForIdle()
        return true
    }

    private companion object {
        const val PACKAGE = "com.tanos.inami"
        const val TIMEOUT_MS = 3_000L
        val MiniPlayer: BySelector = By.res("mini_player")
    }
}
