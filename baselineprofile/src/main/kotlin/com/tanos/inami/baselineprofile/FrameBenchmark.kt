package com.tanos.inami.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FrameBenchmark {

    init {
        capIdleWaits()
    }

    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun tracksScroll() = scroll("Tracks", TRACKS_LIST)

    @Test
    fun albumsScroll() = scroll("Albums", ALBUMS_GRID)

    @Test
    fun tracksScrollNoCompilation() = scroll("Tracks", TRACKS_LIST, CompilationMode.None())

    @Test
    fun playerOpenClose() = measure(setup = { check(ensureMiniPlayer()) { "no song to open the player with" } }) {
        repeat(2) {
            if (click(MiniPlayer) && device.wait(Until.hasObject(FullPlayer), TIMEOUT_MS)) {
                device.pressBack()
                device.wait(Until.gone(FullPlayer), TIMEOUT_MS)
            }
        }
    }

    private fun scroll(
        tab: String,
        listTag: String,
        compilation: CompilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
    ) = measure(compilation, setup = { openTab(tab); requireList(listTag) }) {
        flingList(listTag, down = 6, up = 6)
    }

    private fun measure(
        compilation: CompilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        setup: MacrobenchmarkScope.() -> Unit,
        block: MacrobenchmarkScope.() -> Unit,
    ) = rule.measureRepeated(
        packageName = PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = compilation,
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = {
            launchToMainScreen()
            setup()
        },
        measureBlock = block,
    )

    private companion object {
        const val ITERATIONS = 10
    }
}
