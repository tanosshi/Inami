package com.tanos.inami.feature.shell.settings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.feature.shell.R
import kotlinx.coroutines.delay

/** Raw dump of every locally collected counter, with a deliberate 5-tap reset. */
@Composable
fun TelemetryRoute(
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: TelemetryViewModel = hiltViewModel(),
) {
    val report by viewModel.report.collectAsStateWithLifecycle()
    var resetTaps by remember { mutableIntStateOf(0) }
    var eraseFailed by remember { mutableStateOf(false) }
    val haptics = LocalHapticController.current

    LaunchedEffect(Unit) { viewModel.refresh() }
    // The reset counter cools down back to zero when the taps stop.
    LaunchedEffect(resetTaps) {
        if (resetTaps in 1..4) {
            delay(3_000)
            resetTaps = 0
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = {
                    resetTaps++
                    if (resetTaps >= 5) {
                        viewModel.reset { erased ->
                            eraseFailed = !erased
                            if (erased) haptics.successPulse() else haptics.elasticBounce()
                        }
                        resetTaps = 0
                    } else {
                        haptics.quickClick()
                    }
                },
                modifier = Modifier.weight(1f),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.settings_erase_the_stats_5, resetTaps))
            }
            OutlinedButton(onClick = viewModel::refresh, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.settings_refresh)) }
        }
        if (eraseFailed) {
            Text(
                text = stringResource(R.string.settings_erase_the_stats_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        val listState = rememberLazyListState()
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .scrollTopFade(listState)
                .horizontalScroll(rememberScrollState()),
            state = listState,
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(report.lines()) { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    softWrap = false,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
