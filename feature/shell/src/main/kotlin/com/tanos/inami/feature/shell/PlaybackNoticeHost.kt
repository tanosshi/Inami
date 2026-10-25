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
        viewModel.state
            .map { it.playbackNotice }
            .distinctUntilChanged()
            .filterNot { it.isNullOrBlank() }
            .collect { notice ->
                haptic.elasticBounce()
                Toast.makeText(context, notice, Toast.LENGTH_LONG).show()
                viewModel.consumeNotice()
            }
    }
}
