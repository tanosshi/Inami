package com.tanos.inami.feature.shell.settings.songinfo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.SnackbarHost
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.settings.CustomProviderEditorScreen
import com.tanos.inami.feature.shell.settings.CustomProviderViewModel
import com.tanos.inami.feature.shell.settings.ProviderTestScreen
import com.tanos.inami.feature.shell.settings.ProviderTestViewModel
import com.tanos.inami.feature.shell.settings.SettingsGroupedColumn
import kotlinx.coroutines.flow.collectLatest

/** One page behind the Song info settings. */
@Composable
fun SongInfoRoute(
    page: SongInfoDestination,
    onOpen: (SongInfoDestination) -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenSong: (Long) -> Unit,
    onNavigateUp: () -> Unit,
) {
    when (page) {
        SongInfoDestination.COVERS,
        SongInfoDestination.LYRICS,
        SongInfoDestination.TAGS,
        SongInfoDestination.ARTIST_PHOTOS,
        SongInfoDestination.COMMENTS,
        -> SourcesScreen(checkNotNull(page.kind), onOpenPlugins = onOpenPlugins, onNavigateUp = onNavigateUp)

        SongInfoDestination.OWN_SOURCES -> OwnSourcesScreen(
            onAdd = { onOpen(SongInfoDestination.ADD_SOURCE) },
            onNavigateUp = onNavigateUp,
        )
        SongInfoDestination.ADD_SOURCE -> AddSourceRoute(onNavigateUp)
        SongInfoDestination.TEST_SOURCES -> TestSourcesRoute(onNavigateUp)
        SongInfoDestination.SCHEDULE -> LookupMomentsScreen(onNavigateUp)
        SongInfoDestination.MISSES -> MissesScreen(onOpenSong = onOpenSong, onNavigateUp = onNavigateUp)
        SongInfoDestination.FILES -> WriteToFilesScreen(onNavigateUp)
    }
}

@Composable
private fun AddSourceRoute(
    onNavigateUp: () -> Unit,
    sources: SongInfoSourcesViewModel = hiltViewModel(),
    editor: CustomProviderViewModel = hiltViewModel(),
) {
    val testState by editor.testState.collectAsStateWithLifecycle()
    CustomProviderEditorScreen(
        testState = testState,
        onTest = editor::test,
        onResetTest = editor::resetTest,
        onSave = { source ->
            sources.addOwnSource(source)
            onNavigateUp()
        },
        onNavigateUp = onNavigateUp,
    )
}

@Composable
private fun TestSourcesRoute(
    onNavigateUp: () -> Unit,
    sources: SongInfoSourcesViewModel = hiltViewModel(),
    test: ProviderTestViewModel = hiltViewModel(),
) {
    val settings by sources.settings.collectAsStateWithLifecycle()
    val state by test.state.collectAsStateWithLifecycle()
    LaunchedEffect(settings?.metadataEnricherOptions, settings?.customMetadataProviders) {
        settings?.let { test.open(it.metadataEnricherOptions, it.customMetadataProviders) }
    }
    ProviderTestScreen(state = state, onRetest = test::retest, onNavigateUp = onNavigateUp)
}

/** A page of grouped settings rows below its own top bar, with a place for "Undo". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongInfoScaffold(
    title: String,
    onNavigateUp: () -> Unit,
    subtitle: String? = null,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    content: @Composable () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            InamiTopBar(
                title = title,
                subtitle = subtitle,
                onNavigateUp = onNavigateUp,
                navigationLabel = stringResource(R.string.shell_back),
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            SettingsGroupedColumn(
                Modifier.fillMaxWidth().widthIn(max = 720.dp).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                content,
            )
        }
    }
}

/** Shows what just changed and offers the way back; a newer change takes the place of the one before it. */
@Composable
internal fun rememberUndoSnackbar(viewModel: SongInfoSourcesViewModel): SnackbarHostState {
    val host = remember { SnackbarHostState() }
    val haptic = LocalHapticController.current
    LaunchedEffect(viewModel) {
        viewModel.notices.collectLatest { notice ->
            val result = host.showSnackbar(notice.text, actionLabel = "Undo", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) {
                haptic.quickClick()
                viewModel.undo(notice)
            }
        }
    }
    return host
}
