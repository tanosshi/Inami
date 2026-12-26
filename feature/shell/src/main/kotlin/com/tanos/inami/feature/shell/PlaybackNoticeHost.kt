package com.tanos.inami.feature.shell

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.tanos.inami.designsystem.LocalHapticController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.map

@Composable
internal fun PlaybackNoticeHost(viewModel: PlayerBarViewModel) {
    val context = LocalContext.current
    val haptic = LocalHapticController.current
    LaunchedEffect(viewModel) {
        var shown: Toast? = null
        viewModel.state
            .map { it.playbackNotice }
            .distinctUntilChanged()
            .filterNot { it.isNullOrBlank() }
            .collect { notice ->
                haptic.elasticBounce()
                // Several skipped songs in a row replace each other's message instead of queueing up.
                shown?.cancel()
                shown = Toast.makeText(context, notice, Toast.LENGTH_LONG).also(Toast::show)
                viewModel.consumeNotice()
            }
    }
}
