package com.tanos.inami.feature.shell

import android.os.SystemClock
import android.util.Log
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tanos.inami.common.diagnostics.PerfDiagnostics
import com.tanos.inami.feature.shell.nav.ArtistDetail
import com.tanos.inami.feature.shell.nav.PlaylistDetail
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.settings.TelemetryViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Counts which tabs and pages are used, for the listening stats. */
@Composable
internal fun TrackShellUse(pages: ShellPages, backStack: TopLevelBackStack, ready: Boolean) {
    if (ready) {
        val telemetryViewModel: TelemetryViewModel = hiltViewModel()
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(telemetryViewModel, lifecycle) {
            // Time counts only while the app is on screen; leaving it closes the running tab span.
            var lastTab: String? = null
            var lastAt = SystemClock.elapsedRealtime()
            try {
                combine(
                    snapshotFlow { backStack.topLevelRoute::class.simpleName ?: "Tab" },
                    lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }.distinctUntilChanged(),
                ) { tab, visible -> tab.takeIf { visible } }
                    .distinctUntilChanged()
                    .collect { tab ->
                        val now = SystemClock.elapsedRealtime()
                        lastTab?.let { telemetryViewModel.tabTime(it, now - lastAt) }
                        lastTab = tab
                        lastAt = now
                    }
            } finally {
                lastTab?.let { telemetryViewModel.tabTime(it, SystemClock.elapsedRealtime() - lastAt) }
            }
        }
        LaunchedEffect(telemetryViewModel) {
            snapshotFlow { backStack.currentTop }.collect { top ->
                Log.i("InamiNav", "page: ${top?.let { it::class.simpleName }}")
                when {
                    top == null || top == backStack.topLevelRoute -> Unit
                    top is ArtistDetail -> {
                        telemetryViewModel.pageOpened("ArtistDetail")
                        telemetryViewModel.artistViewed(top.artistName ?: top.artistId)
                    }
                    top is PlaylistDetail -> {
                        telemetryViewModel.pageOpened("PlaylistDetail")
                        telemetryViewModel.playlistOpened(top.id.toString())
                    }
                    else -> telemetryViewModel.pageOpened(top::class.simpleName ?: "Screen")
                }
            }
        }
        LaunchedEffect(pages.showSettings, telemetryViewModel) {
            if (pages.showSettings) telemetryViewModel.pageOpened("Settings")
        }
        LaunchedEffect(pages.showSearch, telemetryViewModel) {
            if (pages.showSearch) telemetryViewModel.pageOpened("Search")
        }
        LaunchedEffect(pages.showFullPlayer, telemetryViewModel) {
            if (pages.showFullPlayer) telemetryViewModel.pageOpened("Player")
        }
    }
    if (PerfDiagnostics.enabled) {
        LaunchedEffect(backStack) {
            snapshotFlow {
                when {
                    pages.showFullPlayer -> "Player"
                    pages.showSearch -> "Search"
                    pages.showPerfLab -> "PerfLab"
                    pages.showDebug -> "Debug"
                    pages.showSettings -> "Settings"
                    else -> backStack.currentTop?.let { it::class.simpleName } ?: "Home"
                }
            }.collect(PerfDiagnostics::screen)
        }
    }
}
