package com.tanos.inami.feature.widget.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.feature.widget.data.WidgetStudioState
import com.tanos.inami.feature.widget.glance.WidgetReceivers
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetPresets
import com.tanos.inami.feature.widget.model.WidgetStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LayoutChooserScreen(
    viewModel: WidgetStudioViewModel,
    appWidgetId: Int,
    studio: WidgetStudioState,
    snapshot: NowPlayingSnapshot,
    onDone: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val context = LocalContext.current
    val family = WidgetReceivers.familyOf(context, appWidgetId)
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val previewSnapshot = snapshot.takeIf { it.hasMedia } ?: viewModel.previewSnapshot()
    val all = studio.presets + WidgetPresets.all
    val fitting = all.filter { it.layout.family == family }
    val others = all.filter { it.layout.family != family }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Pick a look") }) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(onClick = { viewModel.customizeWidget(appWidgetId) }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                        Text("Customize")
                    }
                    Button(onClick = { haptic.successPulse(); onDone() }, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                        Text("Done")
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp)) {
            item { StudioHeader("Made for ${family.label.lowercase()} widgets") }
            items(fitting, key = { "fit-${it.id}" }) { style ->
                ChooserCard(style, previewSnapshot, viewModel, picked == style.id) {
                    haptic.quickClick()
                    picked = style.id
                    viewModel.applyToWidget(appWidgetId, style)
                }
            }
            item { StudioHeader("Other sizes") }
            items(others, key = { "other-${it.id}" }) { style ->
                ChooserCard(style, previewSnapshot, viewModel, picked == style.id) {
                    haptic.quickClick()
                    picked = style.id
                    viewModel.applyToWidget(appWidgetId, style)
                }
            }
        }
    }
}

@Composable
private fun ChooserCard(style: WidgetStyle, snapshot: NowPlayingSnapshot, viewModel: WidgetStudioViewModel, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            WidgetPreview(style, snapshot, style.layout.family.typicalSize(), viewModel.artwork, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 6.dp)) {
                    Text(style.displayName(), style = MaterialTheme.typography.titleMedium)
                    Text(style.layout.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = "Applied", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
