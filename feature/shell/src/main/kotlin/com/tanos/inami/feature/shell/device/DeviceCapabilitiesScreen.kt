package com.tanos.inami.feature.shell.device

import android.content.ClipData
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiErrorState
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.InamiTopBar
import com.tanos.inami.designsystem.component.MorphingShapeBadge
import com.tanos.inami.designsystem.component.predictiveBack
import com.tanos.inami.designsystem.component.rememberPredictiveBack
import com.tanos.inami.designsystem.component.scrollTopFade
import com.tanos.inami.designsystem.theme.badgeShape
import com.tanos.inami.designsystem.theme.cardShape
import com.tanos.inami.feature.shell.LocalOverlayBottomClearance
import com.tanos.inami.feature.shell.R
import com.tanos.inami.feature.shell.storage.MetricTile
import com.tanos.inami.feature.shell.storage.SectionCard
import com.tanos.inami.feature.shell.storage.SectionGap
import com.tanos.inami.feature.shell.storage.SectionTileShape
import com.tanos.inami.feature.shell.storage.formatBytes
import com.tanos.inami.feature.shell.storage.mimeLabel
import com.tanos.inami.playback.audio.AndroidOutputKind
import kotlinx.coroutines.launch

@Composable
fun DeviceCapabilitiesRoute(
    onNavigateUp: () -> Unit,
    onOpenExternalAudio: () -> Unit = {},
    viewModel: DeviceCapabilitiesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val backPreview = rememberPredictiveBack(onBack = onNavigateUp)
    Box(Modifier.predictiveBack(backPreview)) {
        DeviceCapabilitiesScreen(state, onNavigateUp, onOpenExternalAudio, viewModel::load)
    }
}

@Composable
private fun DeviceCapabilitiesScreen(
    state: DeviceCapabilitiesUiState,
    onNavigateUp: () -> Unit,
    onOpenExternalAudio: () -> Unit,
    onReload: () -> Unit,
) {
    val haptic = LocalHapticController.current
    val bottomClearance = LocalOverlayBottomClearance.current
    Scaffold(
        topBar = {
            InamiTopBar(
                title = stringResource(R.string.shell_device_capabilities),
                onNavigateUp = onNavigateUp,
                actions = {
                    InamiTooltip(stringResource(R.string.shell_check_again)) {
                        IconButton(
                            onClick = { haptic.quickClick(); onReload() },
                            enabled = !state.loading,
                            shapes = IconButtonDefaults.shapes(),
                        ) { Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.shell_check_again)) }
                    }
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val horizontal = if (maxWidth >= 840.dp) 32.dp else 16.dp
            val twoColumns = maxWidth >= 600.dp
            val listState = rememberLazyListState()
            when {
                state.failed && state.formats.isEmpty() -> InamiErrorState(
                    message = stringResource(R.string.device_couldnt_read_this_phones_audio),
                    actionLabel = stringResource(R.string.shell_try_again),
                    onAction = onReload,
                )
                state.loading && state.formats.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingIndicator(Modifier.size(64.dp))
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().widthIn(max = 840.dp).scrollTopFade(listState),
                    contentPadding = PaddingValues(
                        start = horizontal,
                        end = horizontal,
                        top = 8.dp,
                        bottom = bottomClearance + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(SectionGap),
                ) {
                    item(key = "hero") { ReadinessHero(state) }
                    item(key = "output") { OutputCard(state, onOpenExternalAudio) }
                    item(key = "findings") { FindingsCard(state.findings) }
                    item(key = "formats") { FormatsCard(state, twoColumns) }
                    if (state.outputs.isNotEmpty()) item(key = "outputs") { OutputsCard(state.outputs) }
                    state.device?.let { device -> item(key = "device") { DeviceCard(device) } }
                    item(key = "report") { ReportCard(state) }
                }
            }
        }
    }
}

@Composable
private fun ReadinessHero(state: DeviceCapabilitiesUiState) {
    val colors = MaterialTheme.colorScheme
    val motion = InamiMotion.current
    val attention = state.verdict == Verdict.ATTENTION
    val container = if (attention) colors.errorContainer else colors.primaryContainer
    val content = if (attention) colors.onErrorContainer else colors.onPrimaryContainer
    val accent = if (attention) colors.error else colors.primary
    val onAccent = if (attention) colors.onError else colors.onPrimary
    val hardware = state.formats.count { it.hardware }
    val decodable = state.formats.count { it.decoder }
    val playablePercent = if (state.librarySongs > 0) state.playableSongs * 100 / state.librarySongs else 100
    Surface(shape = cardShape(32.dp), color = container, contentColor = content, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MorphingShapeBadge(
                    from = MaterialShapes.Cookie9Sided,
                    to = if (state.verdict == Verdict.HI_RES) MaterialShapes.Sunny else MaterialShapes.Cookie4Sided,
                    morphed = state.verdict == Verdict.HI_RES || attention,
                    color = accent,
                    rotation = if (state.loading) 45f else 0f,
                    modifier = Modifier.size(76.dp),
                ) {
                    Icon(
                        if (attention) Icons.Filled.Warning else Icons.Filled.GraphicEq,
                        contentDescription = null,
                        tint = onAccent,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                    AnimatedContent(
                        targetState = state.verdict,
                        transitionSpec = {
                            (fadeIn(motion.effects()) + scaleIn(motion.spatial(), initialScale = 0.92f)) togetherWith
                                (fadeOut(motion.fastEffects()) + scaleOut(motion.fastSpatial(), targetScale = 1.04f))
                        },
                        label = "deviceVerdict",
                    ) { verdict ->
                        Text(verdict.title(), style = MaterialTheme.typography.headlineSmallEmphasized)
                    }
                    Text(
                        state.verdict.subtitle(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = content.copy(alpha = 0.82f),
                    )
                }
            }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile(
                    value = "$decodable/${state.formats.size}",
                    label = stringResource(R.string.device_formats_it_plays),
                    container = content.copy(alpha = 0.08f),
                    content = content,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                MetricTile(
                    value = hardware.toString(),
                    label = stringResource(R.string.device_hardware_decoders),
                    container = content.copy(alpha = 0.08f),
                    content = content,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                MetricTile(
                    value = "$playablePercent%",
                    label = stringResource(R.string.device_of_your_library_plays),
                    container = content.copy(alpha = 0.08f),
                    content = content,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun OutputCard(state: DeviceCapabilitiesUiState, onOpenExternalAudio: () -> Unit) {
    val haptic = LocalHapticController.current
    val route = state.route
    val audio = state.audio
    val colors = MaterialTheme.colorScheme
    SectionCard(
        title = route?.name ?: stringResource(R.string.device_phone_speaker),
        subtitle = stringResource(R.string.device_playing_through, route?.kind?.label() ?: "Speaker"),
        icon = route?.kind?.icon() ?: Icons.Filled.Speaker,
        iconShape = MaterialShapes.Clover8Leaf.toShape(),
        iconContainer = colors.primaryContainer,
        iconTint = colors.onPrimaryContainer,
    ) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                value = audio?.mixerRateHz?.let(::khz) ?: stringResource(R.string.shell_unknown),
                label = stringResource(R.string.device_output_rate),
                supporting = audio?.framesPerBuffer?.let { stringResource(R.string.device_frame_buffer, it) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            MetricTile(
                value = if (audio?.usbDriverVersion != null) stringResource(R.string.shell_ready) else stringResource(R.string.device_not_loaded),
                label = stringResource(R.string.device_inami_usb_engine),
                supporting = audio?.usbDriverVersion,
                container = if (audio?.usbDriverVersion != null) colors.tertiaryContainer else colors.surfaceContainerHigh,
                content = if (audio?.usbDriverVersion != null) colors.onTertiaryContainer else colors.onSurface,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CapabilityPill(stringResource(R.string.device_32_bit_float_dsp), true)
            CapabilityPill(stringResource(R.string.device_low_latency), audio?.lowLatency == true)
            CapabilityPill(stringResource(R.string.device_pro_audio), audio?.proAudio == true)
            CapabilityPill(
                when (audio?.spatialAudio) {
                    SpatialAudio.ON -> stringResource(R.string.device_spatial_audio_on)
                    SpatialAudio.AVAILABLE -> stringResource(R.string.device_spatial_audio_off)
                    else -> stringResource(R.string.device_no_spatial_audio)
                },
                audio?.spatialAudio == SpatialAudio.ON,
            )
            CapabilityPill(stringResource(R.string.device_bit_perfect_mixer), state.outputs.any { it.bitPerfect })
        }
        FilledTonalButton(
            onClick = { haptic.screenTransition(); onOpenExternalAudio() },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.device_external_audio_settings))
        }
    }
}

@Composable
private fun CapabilityPill(label: String, on: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = badgeShape,
        color = if (on) colors.secondaryContainer else colors.surfaceContainerHighest,
        contentColor = if (on) colors.onSecondaryContainer else colors.onSurfaceVariant,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(if (on) Icons.Filled.CheckCircle else Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun FindingsCard(findings: List<Finding>) {
    val colors = MaterialTheme.colorScheme
    val problems = findings.count { it.tone == FindingTone.PROBLEM || it.tone == FindingTone.WARNING }
    SectionCard(
        title = stringResource(R.string.device_your_library_on_this_phone),
        subtitle = if (problems == 0) stringResource(R.string.device_no_problems_found) else stringResource(R.string.device_to_look_at, problems),
        icon = if (problems == 0) Icons.Filled.CheckCircle else Icons.Filled.Warning,
        iconShape = MaterialShapes.Cookie6Sided.toShape(),
        iconContainer = if (problems == 0) colors.secondaryContainer else colors.tertiaryContainer,
        iconTint = if (problems == 0) colors.onSecondaryContainer else colors.onTertiaryContainer,
    ) {
        findings.forEach { finding -> FindingRow(finding) }
    }
}

@Composable
private fun FindingRow(finding: Finding) {
    val colors = MaterialTheme.colorScheme
    val (container, content, icon) = when (finding.tone) {
        FindingTone.GOOD -> Triple(colors.primaryContainer, colors.onPrimaryContainer, Icons.Filled.CheckCircle)
        FindingTone.INFO -> Triple(colors.secondaryContainer, colors.onSecondaryContainer, Icons.Filled.Info)
        FindingTone.WARNING -> Triple(colors.tertiaryContainer, colors.onTertiaryContainer, Icons.Filled.Warning)
        FindingTone.PROBLEM -> Triple(colors.errorContainer, colors.onErrorContainer, Icons.Filled.Error)
    }
    Surface(shape = SectionTileShape, color = container, contentColor = content, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(finding.title, style = MaterialTheme.typography.titleSmallEmphasized)
                Text(finding.body, style = MaterialTheme.typography.bodySmall, color = content.copy(alpha = 0.85f))
            }
        }
    }
}

@Composable
private fun FormatsCard(state: DeviceCapabilitiesUiState, twoColumns: Boolean) {
    val songsByLabel = remember(state.library) {
        state.library.groupBy { mimeLabel(it.mimeType) }.mapValues { (_, rows) -> rows.sumOf { it.songs } }
    }
    val (music, surround) = state.formats.partition { !it.surround }
    val columns = if (twoColumns) 3 else 2
    SectionCard(
        title = stringResource(R.string.shell_formats),
        subtitle = stringResource(R.string.device_what_this_phone_decodes_and_how),
        icon = Icons.Filled.GraphicEq,
        iconShape = MaterialShapes.Pill.toShape(),
    ) {
        FormatGrid(music, columns, songsByLabel)
        Text(stringResource(R.string.device_surround), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
        FormatGrid(surround, columns, songsByLabel)
    }
}

@Composable
private fun FormatGrid(formats: List<FormatSupport>, columns: Int, songsByLabel: Map<String, Int>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        formats.chunked(columns).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { format ->
                    FormatTile(format, songsByLabel[format.label] ?: 0, Modifier.weight(1f).fillMaxHeight())
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun FormatTile(format: FormatSupport, librarySongs: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val (dot, status) = when {
        !format.decoder && format.passthrough -> colors.tertiary to stringResource(R.string.device_passthrough)
        !format.decoder -> colors.error to stringResource(R.string.device_not_supported)
        format.inamiEngine -> colors.tertiary to stringResource(R.string.device_inami_engine)
        format.hardware -> colors.primary to stringResource(R.string.device_hardware)
        else -> colors.secondary to stringResource(R.string.device_software)
    }
    Surface(shape = SectionTileShape, color = colors.surfaceContainerHigh, modifier = modifier) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(10.dp).background(dot, CircleShape))
                Text(
                    format.label,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(status, style = MaterialTheme.typography.labelMedium, color = dot)
            val details = buildList {
                format.maxSampleRate?.takeIf { format.decoder }?.let { add(stringResource(R.string.device_up_to, khz(it))) }
                if (format.offload) add("offload")
                if (format.passthrough && format.decoder) add("passthrough")
                if (librarySongs > 0) add(stringResource(R.string.device_in_library, librarySongs))
            }
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OutputsCard(outputs: List<OutputDevice>) {
    val colors = MaterialTheme.colorScheme
    SectionCard(
        title = stringResource(R.string.device_connected_outputs),
        subtitle = stringResource(R.string.device_available_right_now, outputs.size),
        icon = Icons.Filled.Headphones,
        iconShape = MaterialShapes.Arch.toShape(),
    ) {
        outputs.forEach { output ->
            Surface(shape = SectionTileShape, color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(40.dp).background(colors.secondaryContainer, badgeShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(output.kind.icon(), contentDescription = null, tint = colors.onSecondaryContainer)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(output.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val details = buildList {
                            add(output.kind.label())
                            add(output.maxSampleRate?.let { stringResource(R.string.device_up_to, khz(it)) } ?: stringResource(R.string.device_any_rate))
                            output.maxChannels?.takeIf { it > 2 }?.let { add("$it channels") }
                            if (output.floatOutput) add("float")
                            if (output.bitPerfect) add("bit-perfect")
                            addAll(output.surroundFormats)
                        }
                        Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(device: DeviceFacts) {
    val context = LocalContext.current
    SectionCard(
        title = device.model,
        subtitle = device.android,
        icon = Icons.Filled.PhoneAndroid,
        iconShape = MaterialShapes.Square.toShape(),
    ) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                value = formatBytes(context, device.availableRamBytes),
                label = stringResource(R.string.device_free_memory),
                supporting = "of ${formatBytes(context, device.totalRamBytes)}",
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            MetricTile(
                value = "${device.cores} cores",
                label = device.chipset ?: stringResource(R.string.device_processor),
                supporting = device.mediaPerformanceClass?.let { stringResource(R.string.device_media_class, it) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Memory, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(device.abis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ReportCard(state: DeviceCapabilitiesUiState) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticController.current
    SectionCard(
        title = stringResource(R.string.device_share_a_report),
        subtitle = stringResource(R.string.device_plain_text_for_bug_reports_and_forums),
        icon = Icons.Filled.Share,
        iconShape = MaterialShapes.Bun.toShape(),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = {
                    haptic.successPulse()
                    val report = capabilitiesReport(context, state)
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Inami device report", report))) }
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.shell_copy))
            }
            Button(
                onClick = {
                    haptic.quickClick()
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Inami device report")
                        putExtra(Intent.EXTRA_TEXT, capabilitiesReport(context, state))
                    }
                    context.startActivity(Intent.createChooser(send, "Share report"))
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.shell_share))
            }
        }
    }
}

private fun capabilitiesReport(context: android.content.Context, state: DeviceCapabilitiesUiState): String = buildString {
    val device = state.device
    val audio = state.audio
    appendLine("Inami device report")
    device?.let {
        appendLine("Device: ${it.model} (${it.android})")
        appendLine("Chipset: ${it.chipset ?: "unknown"} · ${it.cores} cores · ${it.abis}")
        appendLine("Memory: ${formatBytes(context, it.availableRamBytes)} free of ${formatBytes(context, it.totalRamBytes)}")
    }
    appendLine("Verdict: ${state.verdict.title()}")
    appendLine()
    appendLine("Output: ${state.route?.name ?: "unknown"} (${state.route?.kind?.label() ?: "unknown"})")
    audio?.let {
        appendLine("Rate: ${it.mixerRateHz?.let(::khz) ?: "unknown"} · buffer ${it.framesPerBuffer ?: "?"} frames")
        appendLine("Low latency: ${it.lowLatency} · Pro audio: ${it.proAudio} · Spatial: ${it.spatialAudio}")
        appendLine("Inami USB engine: ${it.usbDriverVersion ?: "not loaded"}")
    }
    appendLine()
    appendLine("Formats")
    state.formats.forEach { format ->
        val how = when {
            format.inamiEngine -> "inami engine"
            !format.decoder -> if (format.passthrough) "passthrough" else "unsupported"
            format.hardware -> "hardware"
            else -> "software"
        }
        val extras = listOfNotNull(
            format.maxSampleRate?.let(::khz),
            "offload".takeIf { format.offload },
            "passthrough".takeIf { format.passthrough && format.decoder },
        )
        appendLine("  ${format.label}: $how${if (extras.isEmpty()) "" else " (${extras.joinToString()})"}")
    }
    appendLine()
    appendLine("Outputs")
    state.outputs.forEach { output ->
        appendLine(
            "  ${output.name} [${output.kind.label()}] max ${output.maxSampleRate?.let(::khz) ?: "any"}" +
                (if (output.bitPerfect) " bit-perfect" else "") +
                (if (output.surroundFormats.isEmpty()) "" else " ${output.surroundFormats.joinToString()}"),
        )
    }
    appendLine()
    appendLine("Library: ${state.librarySongs} songs, ${state.playableSongs} playable")
    state.findings.forEach { appendLine("  ${it.tone}: ${it.title}") }
}

private fun Verdict.title(): String = when (this) {
    Verdict.HI_RES -> "Ready for hi-res"
    Verdict.LOSSLESS -> "Ready for lossless"
    Verdict.BASIC -> "Ready for everyday music"
    Verdict.ATTENTION -> "Some songs need attention"
}

private fun Verdict.subtitle(): String = when (this) {
    Verdict.HI_RES -> "Lossless decoding and an output that keeps high sample rates"
    Verdict.LOSSLESS -> "Plays lossless files; high sample rates are resampled for this output"
    Verdict.BASIC -> "Common formats play; lossless needs a FLAC decoder"
    Verdict.ATTENTION -> "Parts of your library can't play on this phone"
}

private fun AndroidOutputKind.label(): String = when (this) {
    AndroidOutputKind.SPEAKER -> "Speaker"
    AndroidOutputKind.BLUETOOTH -> "Bluetooth"
    AndroidOutputKind.WIRED -> "Wired"
    AndroidOutputKind.USB -> "USB"
    AndroidOutputKind.OTHER -> "Other"
}

private fun AndroidOutputKind.icon(): ImageVector = when (this) {
    AndroidOutputKind.SPEAKER -> Icons.Filled.Speaker
    AndroidOutputKind.BLUETOOTH -> Icons.Filled.Bluetooth
    AndroidOutputKind.WIRED -> Icons.Filled.Headphones
    AndroidOutputKind.USB -> Icons.Filled.Usb
    AndroidOutputKind.OTHER -> Icons.Filled.GraphicEq
}

private fun OutputKind.label(): String = when (this) {
    OutputKind.SPEAKER -> "Speaker"
    OutputKind.WIRED -> "Wired"
    OutputKind.BLUETOOTH -> "Bluetooth"
    OutputKind.USB -> "USB"
    OutputKind.HDMI -> "HDMI"
    OutputKind.OTHER -> "Other"
}

private fun OutputKind.icon(): ImageVector = when (this) {
    OutputKind.SPEAKER -> Icons.Filled.Speaker
    OutputKind.WIRED -> Icons.Filled.Headphones
    OutputKind.BLUETOOTH -> Icons.Filled.Bluetooth
    OutputKind.USB -> Icons.Filled.Usb
    OutputKind.HDMI -> Icons.Filled.Tv
    OutputKind.OTHER -> Icons.Filled.GraphicEq
}
