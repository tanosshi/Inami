package com.tanos.inami.feature.shell.news

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.data.StoreUpdates
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.shell.R
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Optional
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@HiltViewModel
internal class StoreUpdateHintViewModel @Inject constructor(private val store: Optional<StoreUpdates>) : ViewModel() {
    val ready: StateFlow<Boolean> = if (store.isPresent) store.get().readyToInstall else MutableStateFlow(false)

    fun install() = store.ifPresent(StoreUpdates::install)
}

/** Says once per opening that a new version is downloaded. Restarting stops the music, so it never happens by itself. */
@Composable
internal fun StoreUpdateHint(
    quiet: Boolean,
    modifier: Modifier = Modifier,
    viewModel: StoreUpdateHintViewModel = hiltViewModel(),
) {
    val ready by viewModel.ready.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val snackbar = remember { SnackbarHostState() }
    val message = stringResource(R.string.news_store_update_ready)
    val restart = stringResource(R.string.news_restart)
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        val result = snackbar.showSnackbar(message, restart, withDismissAction = true, duration = SnackbarDuration.Indefinite)
        if (result == SnackbarResult.ActionPerformed) {
            haptic.quickClick()
            viewModel.install()
        }
    }
    if (quiet) SnackbarHost(snackbar, modifier.fillMaxWidth())
}
