package com.tanos.inami.feature.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.navigation3.runtime.NavKey
import com.tanos.inami.feature.shell.nav.TopLevelBackStack
import com.tanos.inami.feature.shell.nav.keyId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A page above the tabs that back returns to. */
internal enum class ReturnPage { SETTINGS, SEARCH }

/**
 * Moves between the pages above the tabs and the pages inside a tab, which lie below them. Fading both at once would
 * let the tab show through, so one of the two is always solid: a new page is drawn before the cover leaves, and a
 * page is only removed once the cover is back.
 */
internal class PageHandoff(
    private val pages: ShellPages,
    private val backStack: TopLevelBackStack,
    private val scope: CoroutineScope,
    private val closeOverlays: () -> Unit,
    private val awaitDetailDrawn: suspend () -> Unit,
) {
    private var opening: Job? = null
    private var returning: Job? = null

    /** False when [from] is already on its way to a page, so a double tap does not open two. */
    fun open(route: NavKey, from: ReturnPage? = null): Boolean {
        val previous = opening?.takeIf { it.isActive }
        if (previous != null && from != null) return false
        val pendingReturn = returning?.takeIf { it.isActive }
        if (!pages.coverTabs && previous == null && pendingReturn == null) {
            closeOverlays()
            backStack.add(route)
            return true
        }
        opening = scope.launch {
            previous?.cancelAndJoin()
            pendingReturn?.join()
            from?.let(::rememberReturn)
            pages.handingOver = true
            try {
                backStack.add(route)
                awaitDetailDrawn()
                closeOverlays()
            } finally {
                pages.handingOver = false
            }
        }
        return true
    }

    fun returnsToCover(): Boolean = returnTarget() != null

    /** Brings the page that back leads to in over the current one. False when back has nothing to do with it. */
    fun returnToCover(): Boolean {
        val target = returnTarget() ?: return false
        val leaving = backStack.currentTop ?: return false
        opening?.cancel()
        when (target) {
            ReturnPage.SETTINGS -> {
                pages.settingsReturnTab = null
                pages.showSettings = true
            }
            ReturnPage.SEARCH -> {
                pages.searchReturnTab = null
                pages.showSearch = true
            }
        }
        returning = scope.launch {
            snapshotFlow {
                when (target) {
                    ReturnPage.SETTINGS -> pages.settingsCovers || !pages.showSettings
                    ReturnPage.SEARCH -> pages.searchCovers || !pages.showSearch
                }
            }.first { it }
            backStack.removeFromCurrentTab(leaving)
        }
        return true
    }

    private fun rememberReturn(from: ReturnPage) {
        val tab = keyId(backStack.topLevelRoute)
        val depth = backStack.currentTabDepth
        when (from) {
            ReturnPage.SETTINGS -> {
                pages.settingsReturnTab = tab
                pages.settingsReturnDepth = depth
            }
            ReturnPage.SEARCH -> {
                pages.searchReturnTab = tab
                pages.searchReturnDepth = depth
            }
        }
    }

    private fun returnTarget(): ReturnPage? {
        fun due(tab: String?, depth: Int, shown: Boolean) = tab != null && (!shown || pages.handingOver) &&
            keyId(backStack.topLevelRoute) == tab && backStack.currentTabDepth - 1 <= depth
        return when {
            due(pages.settingsReturnTab, pages.settingsReturnDepth, pages.showSettings) -> ReturnPage.SETTINGS
            due(pages.searchReturnTab, pages.searchReturnDepth, pages.showSearch) -> ReturnPage.SEARCH
            else -> null
        }
    }
}

@Composable
internal fun rememberPageHandoff(
    pages: ShellPages,
    backStack: TopLevelBackStack,
    closeOverlays: () -> Unit,
): PageHandoff {
    val scope = rememberCoroutineScope()
    val close by rememberUpdatedState(closeOverlays)
    LaunchedEffect(pages) {
        // The app restarted between the two steps: the new page is there, only its cover was still to leave.
        if (pages.handingOver) {
            pages.handingOver = false
            close()
        }
    }
    return remember(pages, backStack, scope) {
        PageHandoff(
            pages = pages,
            backStack = backStack,
            scope = scope,
            closeOverlays = { close() },
            awaitDetailDrawn = {
                // The limit only keeps a page that never settles from trapping the user under the cover.
                withTimeoutOrNull(DETAIL_DRAWN_LIMIT_MS) {
                    // A page pushed onto an open one is only composed a frame after the stack changes.
                    repeat(2) { withFrameNanos { } }
                    snapshotFlow { pages.detailShown || backStack.currentTabDepth <= 1 }.first { it }
                    withFrameNanos { }
                }
            },
        )
    }
}

private const val DETAIL_DRAWN_LIMIT_MS = 1_500L
