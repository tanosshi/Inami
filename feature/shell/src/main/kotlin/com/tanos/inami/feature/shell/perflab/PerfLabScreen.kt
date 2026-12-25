package com.tanos.inami.feature.shell.perflab

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tanos.inami.common.diagnostics.QueryShapeStats
import com.tanos.inami.data.FakeArtworkMode
import com.tanos.inami.data.FakeLibraryConfig
import com.tanos.inami.data.FakeLibraryStats
import com.tanos.inami.data.PerfLabJob
import com.tanos.inami.data.QueryBenchmarkResult
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.LocalAnimationSpeed
import com.tanos.inami.designsystem.LocalHapticController
import com.tanos.inami.designsystem.component.InamiConnectedChoiceGroup
import com.tanos.inami.designsystem.component.InamiTooltip
import com.tanos.inami.designsystem.component.MetricChip
import com.tanos.inami.designsystem.component.Slider
import com.tanos.inami.designsystem.component.WorkflowSection
import com.tanos.inami.designsystem.component.WorkflowStatusCard
import com.tanos.inami.designsystem.component.rememberLastShown
import com.tanos.inami.designsystem.theme.cardShapes
import com.tanos.inami.feature.shell.settings.SwitchRow
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PerfLabRoute(
    contentPadding: PaddingValues = PaddingValues(),
    viewModel: PerfLabViewModel = hiltViewModel(),
) {
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val job by viewModel.job.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val benchmark by viewModel.benchmark.collectAsStateWithLifecycle()
    val decode by viewModel.decode.collectAsStateWithLifecycle()
    val profiler by viewModel.profiler.collectAsStateWithLifecycle()
    val tools by viewModel.tools.collectAsStateWithLifecycle()
    val hudVisible by viewModel.hudVisible.collectAsStateWithLifecycle()
    val haptic = LocalHapticController.current
    val jobRunning = job is PerfLabJob.Running

    LaunchedEffect(job) {
        when (job) {
            is PerfLabJob.Finished -> haptic.successPulse()
            is PerfLabJob.Failed -> haptic.heavyCameraShutter()
            else -> Unit
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "build") {
            BuildCard(viewModel.buildLabel, viewModel.perfscopeCommand, viewModel.diagnosticsOn)
        }
        item(key = "message") {
            val shownMessage = rememberLastShown(tools.message)
            AnimatedVisibility(
                visible = tools.message != null,
                enter = fadeIn(InamiMotion.current.effects()) + expandVertically(InamiMotion.current.spatial()),
                exit = fadeOut(InamiMotion.current.effects()) + shrinkVertically(InamiMotion.current.spatial()),
            ) {
                MessageCard(shownMessage.orEmpty(), onDismiss = viewModel::dismissMessage)
            }
        }
        item(key = "library") {
            FakeLibrarySection(
                stats = stats,
                job = job,
                config = config,
                onConfig = viewModel::updateConfig,
                onGenerate = viewModel::generate,
                onCancel = viewModel::cancelJob,
                onRemove = viewModel::remove,
            )
        }
        item(key = "hud") {
            WorkflowSection(
                title = "Live overlay",
                supportingText = "Frames the app drew per second, janky share, worst frame and heap, on top of every screen.",
                animationSpeed = LocalAnimationSpeed.current,
            ) {
                SwitchRow(
                    title = "Frame HUD",
                    subtitle = if (viewModel.diagnosticsOn) "Updates twice a second; costs one tiny text layer" else "Needs perf diagnostics",
                    checked = hudVisible,
                    onCheckedChange = viewModel::setHudVisible,
                    enabled = viewModel.diagnosticsOn,
                )
            }
        }
        item(key = "database") {
            DatabaseSection(
                benchmark = benchmark,
                profiler = profiler,
                busy = jobRunning,
                onRounds = viewModel::setBenchmarkRounds,
                onRun = viewModel::runBenchmark,
                onResetProfiler = viewModel::resetProfiler,
            )
        }
        item(key = "stress") {
            StressSection(
                stats = stats,
                decode = decode,
                tools = tools,
                busy = jobRunning,
                onQueue = viewModel::queueFakeSongs,
                onDecode = viewModel::runDecodeStorm,
                onStall = viewModel::stallMainThread,
                onInflate = viewModel::inflateMemory,
                onRelease = viewModel::releaseMemory,
                onGc = viewModel::collectGarbage,
                onClearCaches = viewModel::clearImageCaches,
            )
        }
        item(key = "markers") {
            MarkerSection(tools.marker, onStart = viewModel::startMarker, onStop = viewModel::stopMarker)
        }
    }
}

@Composable
private fun BuildCard(buildLabel: String, command: String, diagnosticsOn: Boolean) {
    val clipboard = LocalClipboard.current
    val haptic = LocalHapticController.current
    val scope = rememberCoroutineScope()
    Column {
        WorkflowStatusCard(
            statusKey = diagnosticsOn,
            icon = Icons.Filled.Science,
            title = "Testers build",
            supportingText = if (diagnosticsOn) "$buildLabel\nPerf loggers, query profiler and StrictMode are on." else "$buildLabel\nPerf diagnostics are off in this build.",
            animationSpeed = LocalAnimationSpeed.current,
        )
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            shape = cardShapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    command,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                )
                InamiTooltip("Copy perfscope command") {
                    IconButton(onClick = {
                        haptic.quickClick()
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("perfscope", command))) }
                    }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy perfscope command")
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageCard(message: String, onDismiss: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = cardShapes.large,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("OK") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FakeLibrarySection(
    stats: FakeLibraryStats,
    job: PerfLabJob,
    config: FakeLibraryConfig,
    onConfig: ((FakeLibraryConfig) -> FakeLibraryConfig) -> Unit,
    onGenerate: () -> Unit,
    onCancel: () -> Unit,
    onRemove: (Int?) -> Unit,
) {
    val haptic = LocalHapticController.current
    val running = job is PerfLabJob.Running
    var confirmRemoveAll by remember { mutableStateOf(false) }
    var removeCount by rememberSaveable { mutableIntStateOf(1_000) }
    val removable = stats.songs
    LaunchedEffect(removable) { removeCount = removeCount.coerceIn(minOf(1, removable), removable.coerceAtLeast(1)) }

    WorkflowSection(
        title = "Fake library",
        supportingText = "Generated songs with random titles, albums, artists, genres, covers, plays and playlists. " +
            "They never touch your files, survive rescans and play a quiet tone.",
        animationSpeed = LocalAnimationSpeed.current,
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricChip(Icons.Filled.MusicNote, count(stats.songs), label = "songs")
            MetricChip(Icons.Filled.Album, count(stats.albums), label = "albums")
            MetricChip(Icons.Filled.Person, count(stats.artists), label = "artists")
            MetricChip(Icons.Filled.Category, count(stats.genres), label = "genres")
            MetricChip(Icons.Filled.History, count(stats.plays), label = "plays")
            MetricChip(Icons.AutoMirrored.Filled.PlaylistPlay, count(stats.playlists), label = "playlists")
            MetricChip(Icons.Filled.Photo, "${count(stats.artworkFiles)} · ${megabytes(stats.artworkBytes)}", label = "covers")
        }

        val shownJob = rememberLastShown(job.takeIf { it !is PerfLabJob.Idle })
        AnimatedVisibility(visible = job !is PerfLabJob.Idle) {
            JobCard(shownJob ?: job, onCancel)
        }

        Text("Add ${count(config.songCount)} songs", style = MaterialTheme.typography.titleSmall)
        Slider(
            value = config.songCount.toFloat(),
            onValueChange = { value ->
                val rounded = (value / SONG_STEP).toInt().coerceAtLeast(1) * SONG_STEP
                if (rounded != config.songCount) {
                    haptic.infiniteScrollTick()
                    onConfig { it.copy(songCount = rounded) }
                }
            },
            valueRange = SONG_STEP.toFloat()..MAX_SONGS.toFloat(),
            steps = MAX_SONGS / SONG_STEP - 2,
            enabled = !running,
        )
        Text("Covers", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        InamiConnectedChoiceGroup(
            options = FakeArtworkMode.entries,
            selected = config.artworkMode,
            onSelect = { mode -> onConfig { it.copy(artworkMode = mode) } },
            label = {
                when (it) {
                    FakeArtworkMode.NONE -> "None"
                    FakeArtworkMode.PER_ALBUM -> "Per album"
                    FakeArtworkMode.PER_SONG -> "Per song"
                }
            },
            disabledReason = { if (running) "Generation running" else null },
        )
        InamiConnectedChoiceGroup(
            options = ARTWORK_SIZES,
            selected = config.artworkSizePx,
            onSelect = { size -> onConfig { it.copy(artworkSizePx = size) } },
            label = { "$it px" },
            disabledReason = {
                when {
                    running -> "Generation running"
                    config.artworkMode == FakeArtworkMode.NONE -> "No covers"
                    else -> null
                }
            },
        )
        SwitchRow(
            title = "Listening history",
            subtitle = "Skewed plays over the last years, for Home, stats and smart playlists",
            checked = config.listeningHistory,
            onCheckedChange = { checked -> onConfig { it.copy(listeningHistory = checked) } },
            enabled = !running,
        )
        SwitchRow(
            title = "Playlists",
            subtitle = "12 to 60 playlists with up to 800 songs each",
            checked = config.playlists,
            onCheckedChange = { checked -> onConfig { it.copy(playlists = checked) } },
            enabled = !running,
        )
        SwitchRow(
            title = "Mixed scripts",
            subtitle = "Japanese, Korean, Cyrillic, Greek, Arabic and emoji titles for font fallback and sorting",
            checked = config.unicodeTitles,
            onCheckedChange = { checked -> onConfig { it.copy(unicodeTitles = checked) } },
            enabled = !running,
        )
        Button(
            onClick = {
                haptic.quickClick()
                onGenerate()
            },
            enabled = !running,
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text("Generate ${count(config.songCount)} songs")
        }

        Text(
            if (removable == 0) "Nothing to remove" else "Remove newest ${count(removeCount)} of ${count(removable)}",
            style = MaterialTheme.typography.titleSmall,
        )
        if (removable > 1) {
            Slider(
                value = removeCount.toFloat().coerceIn(1f, removable.toFloat()),
                onValueChange = { value ->
                    val step = removeStep(removable)
                    val rounded = ((value / step).toInt() * step).coerceIn(1, removable)
                    if (rounded != removeCount) {
                        haptic.infiniteScrollTick()
                        removeCount = rounded
                    }
                },
                valueRange = 1f..removable.toFloat(),
                enabled = !running,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { onRemove(removeCount.coerceAtMost(removable)) },
                enabled = !running && removable > 0,
                modifier = Modifier.weight(1f),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text("Remove ${count(removeCount.coerceAtMost(removable))}", maxLines = 1)
            }
            OutlinedButton(
                onClick = { confirmRemoveAll = true },
                enabled = !running && (removable > 0 || stats.playlists > 0 || stats.artworkFiles > 0),
                modifier = Modifier.weight(1f),
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text("Remove all fakes", maxLines = 1)
            }
        }
    }

    if (confirmRemoveAll) {
        AlertDialog(
            onDismissRequest = { confirmRemoveAll = false },
            title = { Text("Remove every fake?") },
            text = {
                Text(
                    "Deletes ${count(removable)} generated songs, their plays, playlists, albums, artists, genres " +
                        "and cover files. Real songs and anything they use stay.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemoveAll = false
                        haptic.heavyCameraShutter()
                        onRemove(null)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Remove all", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveAll = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun JobCard(job: PerfLabJob, onCancel: () -> Unit) {
    val (title, supporting, icon) = when (job) {
        is PerfLabJob.Running -> Triple(
            "${job.action}: ${job.phase}",
            if (job.total > 0) "${count(job.done)} of ${count(job.total)}" else "Working…",
            Icons.Filled.LibraryMusic,
        )
        is PerfLabJob.Finished -> Triple("Done in ${seconds(job.elapsedMs)}", job.message, Icons.Filled.CheckCircle)
        is PerfLabJob.Failed -> Triple("Failed", job.message, Icons.Filled.ErrorOutline)
        PerfLabJob.Idle -> Triple("", "", Icons.Filled.LibraryMusic)
    }
    WorkflowStatusCard(
        statusKey = job::class,
        icon = icon,
        title = title,
        supportingText = supporting,
        animationSpeed = LocalAnimationSpeed.current,
        progress = (job as? PerfLabJob.Running)?.fraction,
        indeterminateProgress = job is PerfLabJob.Running && job.fraction == null,
        actions = {
            if (job is PerfLabJob.Running) {
                TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun DatabaseSection(
    benchmark: BenchmarkUi,
    profiler: ProfilerUi,
    busy: Boolean,
    onRounds: (Int) -> Unit,
    onRun: () -> Unit,
    onResetProfiler: () -> Unit,
) {
    WorkflowSection(
        title = "Database",
        supportingText = "Library query shapes against the real database, and every query the app ran since start or reset.",
        animationSpeed = LocalAnimationSpeed.current,
    ) {
        InamiConnectedChoiceGroup(
            options = BENCHMARK_ROUNDS,
            selected = benchmark.rounds,
            onSelect = onRounds,
            label = { "$it rounds" },
            disabledReason = { if (benchmark.running) "Benchmark running" else null },
        )
        Button(
            onClick = onRun,
            enabled = !benchmark.running && !busy,
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(if (benchmark.running) "Running ${benchmark.done} of ${benchmark.total}" else "Run query benchmark")
        }
        if (benchmark.running && benchmark.total > 0) {
            LinearWavyProgressIndicator(progress = { benchmark.done.toFloat() / benchmark.total }, modifier = Modifier.fillMaxWidth())
        }
        if (benchmark.results.isNotEmpty()) {
            Text(
                "Median · p95 per query, ${benchmark.rounds} rounds, ${seconds(benchmark.totalMs.toLong())} total",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            benchmark.results.forEach { BenchmarkRow(it) }
        }

        Text("Live profiler", style = MaterialTheme.typography.titleSmall)
        val totals = profiler.totals
        Text(
            "${count(totals.queries.toInt())} queries · ${seconds(totals.totalMs.toLong())} total · " +
                "${count(totals.slowQueries.toInt())} slow (≥16 ms) · ${count(totals.mainThreadQueries.toInt())} on main thread",
            style = MaterialTheme.typography.bodyMedium,
            color = if (totals.mainThreadQueries > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (profiler.shapes.isEmpty()) {
            Text(
                "No queries recorded yet. Browse the library, then come back.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            profiler.shapes.forEach { ProfilerRow(it) }
        }
        OutlinedButton(onClick = onResetProfiler, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
            Text("Reset profiler")
        }
    }
}

@Composable
private fun BenchmarkRow(result: QueryBenchmarkResult) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(result.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${count(result.rows)} rows · max ${millis(result.maxMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            "${millis(result.medianMs)} · ${millis(result.p95Ms)}",
            style = MaterialTheme.typography.labelLarge,
            color = costColor(result.p95Ms),
        )
    }
}

@Composable
private fun ProfilerRow(shape: QueryShapeStats) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            shape.sql,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "×${count(shape.count)} · ${millis(shape.totalMs)} total · avg ${millis(shape.averageMs)} · max ${millis(shape.maxMs)}" +
                if (shape.mainThreadCount > 0) " · ${shape.mainThreadCount} on main" else "",
            style = MaterialTheme.typography.labelMedium,
            color = if (shape.mainThreadCount > 0) MaterialTheme.colorScheme.error else costColor(shape.maxMs),
        )
    }
}

@Composable
private fun StressSection(
    stats: FakeLibraryStats,
    decode: DecodeUi,
    tools: PerfLabToolsUi,
    busy: Boolean,
    onQueue: (Int) -> Unit,
    onDecode: (Int, Int) -> Unit,
    onStall: (Long) -> Unit,
    onInflate: () -> Unit,
    onRelease: () -> Unit,
    onGc: () -> Unit,
    onClearCaches: () -> Unit,
) {
    val haptic = LocalHapticController.current
    var queueSize by rememberSaveable { mutableIntStateOf(QUEUE_SIZES[1]) }
    var decodeCount by rememberSaveable { mutableIntStateOf(DECODE_COUNTS[1]) }
    var decodeSize by rememberSaveable { mutableIntStateOf(ARTWORK_SIZES[1]) }
    val toolBusy = tools.busyTool != null

    WorkflowSection(
        title = "Stress tools",
        supportingText = "Each tool logs an InamiPerf line, so perfscope reports line up with what you triggered.",
        animationSpeed = LocalAnimationSpeed.current,
    ) {
        ToolHeader("Huge queue", "Replaces the queue with random fake songs and starts playback.")
        InamiConnectedChoiceGroup(QUEUE_SIZES, queueSize, { queueSize = it }, label = { count(it) })
        FilledTonalButton(
            onClick = { onQueue(queueSize) },
            enabled = !toolBusy && !busy && stats.songs > 0,
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            Text(if (stats.songs == 0) "Generate fakes first" else "Queue ${count(minOf(queueSize, stats.songs))} songs")
        }

        ToolHeader("Cold artwork decode", "Decodes fake covers with both image caches off, six at a time.")
        InamiConnectedChoiceGroup(DECODE_COUNTS, decodeCount, { decodeCount = it }, label = { count(it) })
        InamiConnectedChoiceGroup(ARTWORK_SIZES, decodeSize, { decodeSize = it }, label = { "$it px" })
        FilledTonalButton(
            onClick = { onDecode(decodeCount, decodeSize) },
            enabled = !decode.running && stats.artworkFiles > 0,
            modifier = Modifier.fillMaxWidth(),
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(
                when {
                    decode.running -> "Decoding ${decode.done} of ${decode.total}"
                    stats.artworkFiles == 0 -> "Generate covers first"
                    else -> "Decode ${count(minOf(decodeCount, stats.artworkFiles))} covers"
                },
            )
        }
        if (decode.running && decode.total > 0) {
            LinearWavyProgressIndicator(progress = { decode.done.toFloat() / decode.total }, modifier = Modifier.fillMaxWidth())
        }
        decode.summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        ToolHeader("Main-thread stall", "Blocks the UI thread once; check that perfscope flags it as jank and a slow message.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            STALLS_MS.forEach { ms ->
                OutlinedButton(
                    onClick = {
                        haptic.quickClick()
                        onStall(ms)
                    },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonDefaults.shapes(),
                ) { Text("$ms ms", maxLines = 1) }
            }
        }

        ToolHeader(
            "Memory pressure",
            if (tools.balloonMb == 0) "Holds extra heap until released, across screens, to trigger trims and GCs."
            else "Holding ${tools.balloonMb} MB. Browse the app, then release.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onInflate, enabled = !toolBusy, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                Text("+64 MB", maxLines = 1)
            }
            OutlinedButton(
                onClick = onRelease,
                enabled = !toolBusy && tools.balloonMb > 0,
                modifier = Modifier.weight(1f),
                shapes = ButtonDefaults.shapes(),
            ) { Text("Release", maxLines = 1) }
            OutlinedButton(onClick = onGc, enabled = !toolBusy, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                Text("GC now", maxLines = 1)
            }
        }

        ToolHeader("Image caches", "Empties Coil's memory and disk caches so the next scroll loads every cover cold.")
        OutlinedButton(onClick = onClearCaches, enabled = !toolBusy, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
            Text("Clear image caches")
        }
    }
}

@Composable
private fun MarkerSection(marker: MarkerUi?, onStart: (String) -> Unit, onStop: () -> Unit) {
    var label by rememberSaveable { mutableStateOf("") }
    WorkflowSection(
        title = "Markers",
        supportingText = "Brackets a scenario with a named trace slice and two log lines, so it is easy to find in a perfscope session.",
        animationSpeed = LocalAnimationSpeed.current,
    ) {
        if (marker == null) {
            OutlinedTextField(
                value = label,
                onValueChange = { label = it.take(60) },
                label = { Text("Scenario name") },
                placeholder = { Text("fling songs tab") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onStart(label) }),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { onStart(label) }, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                Text("Start marker")
            }
        } else {
            var elapsedMs by remember(marker) { mutableLongStateOf(0L) }
            LaunchedEffect(marker) {
                while (true) {
                    elapsedMs = android.os.SystemClock.elapsedRealtime() - marker.startedAtMs
                    delay(1_000)
                }
            }
            Text("\"${marker.label}\" running for ${elapsedMs / 1000} s", style = MaterialTheme.typography.bodyLarge)
            Button(
                onClick = onStop,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
            ) {
                Text("Stop marker")
            }
        }
    }
}

@Composable
private fun ToolHeader(title: String, subtitle: String) {
    Column(Modifier.padding(top = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun costColor(ms: Double) = when {
    ms >= 16.0 -> MaterialTheme.colorScheme.error
    ms >= 8.0 -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun count(value: Int): String = String.format(Locale.getDefault(), "%,d", value)

private fun millis(value: Double): String = if (value >= 100) "%.0f ms".format(value) else "%.1f ms".format(value)

private fun seconds(ms: Long): String = if (ms < 1_000) "$ms ms" else "%.1f s".format(ms / 1000.0)

private fun megabytes(bytes: Long): String = "%.0f MB".format(bytes / 1_048_576.0)

private fun removeStep(total: Int): Int = when {
    total > 20_000 -> 1_000
    total > 2_000 -> 100
    total > 200 -> 10
    else -> 1
}

private const val SONG_STEP = 1_000
private const val MAX_SONGS = 50_000
private val ARTWORK_SIZES = listOf(256, 512, 1024)
private val BENCHMARK_ROUNDS = listOf(3, 5, 10)
private val QUEUE_SIZES = listOf(1_000, 5_000, 20_000)
private val DECODE_COUNTS = listOf(100, 300, 1_000)
private val STALLS_MS = listOf(32L, 120L, 700L)
