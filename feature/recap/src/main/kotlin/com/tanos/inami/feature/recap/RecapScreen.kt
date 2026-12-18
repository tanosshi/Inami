package com.tanos.inami.feature.recap

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.recap.ui.MonoLabel
import com.tanos.inami.feature.recap.ui.PosterSheet
import com.tanos.inami.feature.recap.ui.RecapStoryPlayer
import com.tanos.inami.feature.recap.ui.rememberAmbientPhase
import com.tanos.inami.feature.recap.ui.shapeRing

@Composable
fun RecapRoute(viewModel: RecapViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showPoster by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val is24Hour = remember { DateFormat.is24HourFormat(context) }
    AnimatedContent(
        targetState = state,
        contentKey = { it::class },
        transitionSpec = InamiMotion.current.crossfade(),
        label = "recapState",
    ) { current ->
        when (current) {
            RecapUiState.Loading -> RecapLoading()
            RecapUiState.Empty -> RecapMessage(
                title = "Nothing to look back on yet",
                body = "Play some music and your year starts collecting here, on this phone.",
                primary = "Close" to onClose,
            )
            is RecapUiState.Failed -> RecapMessage(
                title = "Your year didn't load",
                body = "Something went wrong reading your listening history. Nothing was changed.",
                primary = "Try again" to viewModel::retry,
                secondary = "Close" to onClose,
            )
            is RecapUiState.Ready -> {
                RecapStoryPlayer(
                    ready = current,
                    onClose = onClose,
                    onSelectYear = viewModel::selectYear,
                    onSeen = viewModel::markSeen,
                    onSharePoster = { showPoster = true },
                )
                if (showPoster) PosterSheet(current, is24Hour, onDismiss = { showPoster = false })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecapLoading() {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            LoadingIndicator(Modifier.size(48.dp))
            MonoLabel("Gathering your year", MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RecapMessage(
    title: String,
    body: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>? = null,
) {
    val haptic = LocalHapticController.current
    val scheme = MaterialTheme.colorScheme
    val orbit by rememberAmbientPhase(periodMs = 50_000)
    Box(
        Modifier
            .fillMaxSize()
            .background(scheme.surfaceContainerLowest)
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Canvas(Modifier.size(160.dp)) {
                shapeRing(
                    count = 12,
                    filled = 0,
                    radius = size.minDimension * 0.42f,
                    token = size.minDimension * 0.1f,
                    color = scheme.primary,
                    outline = scheme.outline,
                    rotation = orbit * 2f * Math.PI.toFloat(),
                    reveal = 1f,
                )
            }
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(body, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Button(
                onClick = {
                    haptic.quickClick()
                    primary.second()
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(0.7f).heightIn(min = 48.dp),
            ) { Text(primary.first) }
            secondary?.let { (label, action) ->
                TextButton(onClick = action, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
            }
        }
    }
}
