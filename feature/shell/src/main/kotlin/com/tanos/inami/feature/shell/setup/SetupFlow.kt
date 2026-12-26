package com.tanos.inami.feature.shell.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import com.tanos.inami.feature.shell.R
import kotlin.math.absoluteValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.PagerSwipeHaptics
import com.tanos.inami.feature.profile.viewmodel.LastFmConnectViewModel

/**
 * The first-run setup: a page per topic, each applying its choices as they are made so the app around it
 * (theme, colours, haptics) changes live. Skipping keeps what was already chosen.
 */
@Composable
internal fun SetupFlow(
    onAudioPermissionGranted: () -> Unit,
    onExplore: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SetupViewModel = hiltViewModel(),
    importViewModel: SetupImportViewModel = hiltViewModel(),
    lastFm: LastFmConnectViewModel = hiltViewModel(),
) {
    val settingsState by viewModel.settings.collectAsStateWithLifecycle()
    val page by viewModel.page.collectAsStateWithLifecycle()
    val importState by importViewModel.state.collectAsStateWithLifecycle()
    val profile by lastFm.profile.collectAsStateWithLifecycle()
    val songCount by viewModel.songCount.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val motion = InamiMotion.current
    val haptic = LocalHapticController.current
    var finishing by rememberSaveable { mutableStateOf(false) }
    var lastPage by remember { mutableStateOf(page) }

    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val currentPages by rememberUpdatedState(pages)
    BackHandler(enabled = page != pages.first() && !finishing) { viewModel.back() }

    val pagerState = rememberPagerState(initialPage = pages.indexOf(page).coerceAtLeast(0)) { pages.size }
    PagerSwipeHaptics(pagerState)
    // The page a swipe just reported. The next swipe may already be flinging past it, so the pager must not return to it.
    var swipedTo by remember { mutableStateOf<SetupPage?>(null) }
    // Buttons, back and the roundup rows move the ViewModel's page; the pager follows it.
    // A swipe moved the pager itself and played its detent click, so it needs neither.
    LaunchedEffect(page) {
        val bySwipe = page == swipedTo
        val changed = page != lastPage
        swipedTo = null
        lastPage = page
        if (bySwipe) return@LaunchedEffect
        val index = pages.indexOf(page)
        if (changed && pagerState.settledPage != index) haptic.screenTransition()
        if (index < 0 || pagerState.targetPage == index) return@LaunchedEffect
        if (motion.enabled) pagerState.animateScrollToPage(index, animationSpec = motion.slowSpatial())
        else pagerState.scrollToPage(index)
    }
    // A swipe that settles on another page moves the ViewModel's page.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { settled ->
            val target = currentPages.getOrNull(settled) ?: return@collect
            if (target == viewModel.page.value) return@collect
            swipedTo = target
            viewModel.goTo(target)
        }
    }

    val settings = settingsState
    // The Surface provides onSurface as the content colour; without it untinted text falls back to black.
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize()) {
            if (settings == null) return@Box
            val complete = {
                if (!finishing) {
                    finishing = true
                    haptic.successPulse()
                    viewModel.complete()
                }
            }
            SetupBackdrop(page)
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                SetupTopBar(page = page, pages = pages, onBack = viewModel::back, onSkip = complete, enabled = !finishing)
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !finishing,
                    key = { pages.getOrNull(it)?.name ?: it },
                    modifier = Modifier.weight(1f),
                ) { index ->
                    val target = pages.getOrNull(index) ?: return@HorizontalPager
                    val pageModifier = Modifier.graphicsLayer {
                        val distance = ((pagerState.currentPage - index) + pagerState.currentPageOffsetFraction)
                            .absoluteValue
                            .coerceIn(0f, 1f)
                        alpha = 1f - distance * 0.6f
                        scaleX = 1f - distance * 0.06f
                        scaleY = 1f - distance * 0.06f
                    }
                    Box(pageModifier) {
                        when (target) {
                            SetupPage.WELCOME -> SetupWelcomePage()
                            SetupPage.LIBRARY -> SetupLibraryPage(viewModel, onAudioPermissionGranted)
                            SetupPage.IMPORT -> SetupImportPage(importViewModel)
                            SetupPage.GOALS -> SetupGoalsPage(goals, viewModel::toggleGoal)
                            SetupPage.SOURCES -> SetupSourcesPage(settings, soulseekHasOwnPage = SetupPage.SOULSEEK in pages)
                            SetupPage.SOULSEEK -> SetupSoulseekPage()
                            SetupPage.LYRICS -> SetupLyricsPage(settings, viewModel)
                            SetupPage.LAST_FM -> SetupLastFmPage(settings, viewModel, lastFm, onNext = viewModel::next)
                            SetupPage.PERSONALIZE -> SetupPersonalizePage(settings, viewModel)
                            SetupPage.LAYOUT -> SetupLayoutPage(settings, viewModel)
                            SetupPage.ENRICHER -> SetupEnricherPage(settings, viewModel.fillIns, lyricsHavePage = SetupPage.LYRICS in pages)
                            SetupPage.ROUNDUP -> SetupRoundupPage(
                                settings = settings,
                                viewModel = viewModel,
                                importState = importState,
                                lastFmProfile = profile,
                                onExplore = {
                                    onExplore()
                                    complete()
                                },
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    SetupPrimaryButton(
                        label = when (page) {
                            SetupPage.WELCOME -> stringResource(R.string.setup_get_started)
                            SetupPage.GOALS -> if (goals.isEmpty()) stringResource(R.string.setup_just_play_my_music) else stringResource(R.string.setup_continue)
                            SetupPage.SOULSEEK -> if (settings.soulseekEnabled) stringResource(R.string.setup_continue) else stringResource(R.string.shell_not_now)
                            SetupPage.LIBRARY -> if (songCount > 0 || folders.isNotEmpty()) stringResource(R.string.setup_continue) else stringResource(R.string.setup_skip_for_now)
                            SetupPage.IMPORT -> if (importState.receipts.isEmpty()) stringResource(R.string.setup_skip) else stringResource(R.string.setup_continue)
                            SetupPage.LAST_FM -> if (profile.isLoggedIn) stringResource(R.string.setup_continue) else stringResource(R.string.shell_not_now)
                            SetupPage.ROUNDUP -> stringResource(R.string.setup_finish_setup)
                            else -> stringResource(R.string.setup_continue)
                        },
                        onClick = { if (page == pages.last()) complete() else viewModel.next() },
                        enabled = !finishing,
                    )
                }
            }
        }
    }
}
