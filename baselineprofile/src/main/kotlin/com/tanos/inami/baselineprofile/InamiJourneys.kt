package com.tanos.inami.baselineprofile

import android.util.Log
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

internal const val PACKAGE = "com.tanos.inami.full"
internal const val TIMEOUT_MS = 3_000L
private const val SETTLE_MS = 1_000L
private const val FLING_DP_PER_S = 7_500
private const val STALE_RETRIES = 3
private const val LOG_TAG = "InamiJourneys"
internal const val TRACKS_LIST = "tracks_list"
internal const val ALBUMS_GRID = "albums_grid"
internal val MiniPlayer: BySelector = By.res("mini_player")
internal val FullPlayer: BySelector = By.res("full_player")

private val ListTags = mapOf("tracks" to TRACKS_LIST, "albums" to ALBUMS_GRID)
private val LibraryTab: BySelector = By.res("tab_library")
private val AnyTab: BySelector = By.res(Pattern.compile("tab_.*"))

// Android restores `showFullPlayer` after a kill; a round ending in the player would start every later round there.
internal fun MacrobenchmarkScope.launchToMainScreen() {
    pressHome()
    startActivityAndWait()
    closeFullPlayer()
}

internal fun MacrobenchmarkScope.closeFullPlayer() {
    repeat(3) {
        if (!device.hasObject(FullPlayer)) return
        device.pressBack()
        device.wait(Until.gone(FullPlayer), TIMEOUT_MS)
    }
}

internal fun MacrobenchmarkScope.openTab(title: String) {
    if (!device.hasObject(By.pkg(PACKAGE))) {
        startActivityAndWait()
        closeFullPlayer()
    }
    val selector = By.res("tab_" + title.lowercase())
    // A page opened from the Library tab hides the tabs.
    if (!device.wait(Until.hasObject(AnyTab), TIMEOUT_MS)) {
        device.pressBack()
        device.wait(Until.hasObject(AnyTab), TIMEOUT_MS)
    }
    staleSafe { (device.findObject(selector) ?: revealTab(selector))?.click() } ?: openFromLibrary(title)
    settle()
    ListTags[title.lowercase()]?.let { device.wait(Until.hasObject(By.res(it)), TIMEOUT_MS) }
}

/** New installs only have Home and Library as tabs; the other pages open from Library. */
private fun MacrobenchmarkScope.openFromLibrary(title: String) {
    tapIfPresent(LibraryTab)
    click(By.text(Pattern.compile(Pattern.quote(title), Pattern.CASE_INSENSITIVE)))
}

internal fun MacrobenchmarkScope.tapIfPresent(selector: BySelector): Boolean {
    staleSafe { device.findObject(selector)?.click() } ?: return false
    settle()
    return true
}

private fun MacrobenchmarkScope.revealTab(selector: BySelector): UiObject2? {
    for (direction in listOf(Direction.RIGHT, Direction.LEFT)) {
        repeat(2) {
            val row = device.findObject(By.scrollable(true).hasDescendant(AnyTab)) ?: return null
            try {
                row.scroll(direction, 1f)
            } catch (_: StaleObjectException) {
                return@repeat
            }
            settle()
            device.findObject(selector)?.let { return it }
        }
    }
    return null
}

internal fun MacrobenchmarkScope.requireList(tag: String) {
    check(device.wait(Until.hasObject(By.res(tag)), TIMEOUT_MS)) { "$tag is not on screen (empty library or other layout?)" }
}

internal fun MacrobenchmarkScope.flingList(listTag: String? = null, down: Int = 3, up: Int = 2) {
    repeat(down) { fling(listTag, Direction.DOWN) }
    repeat(up) { fling(listTag, Direction.UP) }
}

internal fun MacrobenchmarkScope.openFirstItemIn(tab: String) {
    openTab(tab)
    staleSafe { firstListItem(ListTags[tab.lowercase()])?.click() } ?: return
    // Back on a top-level tab leaves the app; only go back if the tap really opened a page.
    if (!device.wait(Until.gone(AnyTab), TIMEOUT_MS)) return
    flingList()
    device.pressBack()
    device.wait(Until.hasObject(AnyTab), TIMEOUT_MS)
}

internal fun MacrobenchmarkScope.ensureMiniPlayer(): Boolean {
    closeFullPlayer()
    if (device.findObject(MiniPlayer) != null) return true
    openTab("Tracks")
    staleSafe { firstListItem(TRACKS_LIST)?.click() }
    return device.wait(Until.hasObject(MiniPlayer), TIMEOUT_MS)
}

internal fun MacrobenchmarkScope.openPlayer(): Boolean {
    if (!ensureMiniPlayer() || !click(MiniPlayer)) return false
    return device.wait(Until.hasObject(FullPlayer), TIMEOUT_MS)
}

// The playing player never goes idle, so every UI Automator idle wait would hit its 10s default.
internal fun capIdleWaits() {
    Configurator.getInstance().setWaitForIdleTimeout(SETTLE_MS)
}

internal fun MacrobenchmarkScope.settle() {
    device.waitForIdle(SETTLE_MS)
}

internal fun MacrobenchmarkScope.click(selector: BySelector): Boolean {
    staleSafe { device.wait(Until.findObject(selector), TIMEOUT_MS)?.click() } ?: return false
    settle()
    return true
}

internal fun MacrobenchmarkScope.optionalStep(name: String, block: MacrobenchmarkScope.() -> Unit) {
    try {
        block()
    } catch (error: Exception) {
        Log.w(LOG_TAG, "step '$name' skipped: $error")
        closeFullPlayer()
        if (!device.hasObject(AnyTab)) launchToMainScreen()
    }
}

// Compose replaces nodes while animating, so a found node can already be stale.
private inline fun <T> staleSafe(block: () -> T?): T? {
    repeat(STALE_RETRIES) {
        try {
            return block()
        } catch (_: StaleObjectException) {
        }
    }
    return null
}

private fun MacrobenchmarkScope.firstListItem(listTag: String?): UiObject2? =
    findList(listTag)?.findObject(By.clickable(true))

// Not UiObject2.fling: it waits 5s for an end-of-list event a large library never sends.
private fun MacrobenchmarkScope.fling(listTag: String?, direction: Direction) {
    val swipe = if (direction == Direction.DOWN) Direction.UP else Direction.DOWN
    repeat(2) {
        val list = findList(listTag) ?: return
        try {
            setSafeGestureMargins(list)
            val density = device.displayWidth / device.displaySizeDp.x.toFloat()
            list.swipe(swipe, 1f, (FLING_DP_PER_S * density).toInt())
            settle()
            return
        } catch (_: StaleObjectException) {
            settle()
        }
    }
}

// A swipe starting on the mini player opens the full player; stay between tab row and mini player.
private fun MacrobenchmarkScope.setSafeGestureMargins(list: UiObject2) {
    val bounds = list.visibleBounds
    val pad = bounds.height() / 10
    val tabBottom = device.findObject(AnyTab)?.visibleBounds?.bottom ?: bounds.top
    val miniTop = device.findObject(MiniPlayer)?.visibleBounds?.top ?: bounds.bottom
    list.setGestureMargins(
        bounds.width() / 10,
        (tabBottom - bounds.top).coerceAtLeast(0) + pad,
        bounds.width() / 5,
        (bounds.bottom - miniTop).coerceAtLeast(0) + pad,
    )
}

// The first scrollable in the tree is usually the tab row or pager, so take the innermost tall one.
private fun MacrobenchmarkScope.findList(tag: String?): UiObject2? {
    if (tag != null) {
        val root = device.wait(Until.findObject(By.res(tag)), TIMEOUT_MS) ?: return null
        return if (root.isScrollable) root else root.findObject(By.scrollable(true)) ?: root
    }
    device.wait(Until.hasObject(By.scrollable(true)), TIMEOUT_MS)
    return device.findObjects(By.scrollable(true)).lastOrNull {
        runCatching { it.visibleBounds.height() > device.displayHeight / 3 }.getOrDefault(false)
    }
}
