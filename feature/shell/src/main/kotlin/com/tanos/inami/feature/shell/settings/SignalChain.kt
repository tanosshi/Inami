package com.tanos.inami.feature.shell.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tanos.inami.designsystem.InamiMotion
import com.tanos.inami.designsystem.component.tabularFigures
import com.tanos.inami.feature.shell.R
import com.tanos.inami.playback.audio.AudioLevels
import kotlinx.coroutines.delay
import kotlin.math.log10
import kotlin.math.max

internal enum class StageState { ACTIVE, UNTOUCHED, PROCESSING, WARNING, IDLE }

internal data class SignalStage(
    val icon: ImageVector,
    val title: String,
    val value: String,
    val detail: String?,
    val state: StageState,
)

/**
 * The audio path as a vertical chain of stages, each with a shaped node coloured by what it does to
 * the signal: primary carries it, secondary leaves it untouched, tertiary changes it, error flags
 * trouble. Connectors between nodes make the order of processing explicit.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SignalChain(stages: List<SignalStage>) {
    Column(Modifier.fillMaxWidth()) {
        stages.forEachIndexed { index, stage ->
            val colors = stageColors(stage.state)
            val container by animateColorAsState(colors.first, InamiMotion.current.effects(), label = "stageNode")
            val content by animateColorAsState(colors.second, InamiMotion.current.effects(), label = "stageIcon")
            val connector = MaterialTheme.colorScheme.outlineVariant
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.width(40.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    if (index < stages.lastIndex) {
                        Canvas(Modifier.fillMaxHeight().width(2.dp)) {
                            drawRect(connector, topLeft = Offset(0f, 20.dp.toPx()), size = Size(size.width, size.height))
                        }
                    }
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = stageShape(stage.state).toShape(),
                        color = container,
                        contentColor = content,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(stage.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Column(Modifier.weight(1f).padding(bottom = if (index < stages.lastIndex) 18.dp else 0.dp)) {
                    Text(
                        stage.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(stage.value, style = MaterialTheme.typography.titleSmallEmphasized)
                    stage.detail?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun stageColors(state: StageState): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (state) {
        StageState.ACTIVE -> scheme.primary to scheme.onPrimary
        StageState.UNTOUCHED -> scheme.secondaryContainer to scheme.onSecondaryContainer
        StageState.PROCESSING -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        StageState.WARNING -> scheme.errorContainer to scheme.onErrorContainer
        StageState.IDLE -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun stageShape(state: StageState) = when (state) {
    StageState.ACTIVE -> MaterialShapes.Cookie6Sided
    StageState.UNTOUCHED -> MaterialShapes.Circle
    StageState.PROCESSING -> MaterialShapes.Cookie4Sided
    StageState.WARNING -> MaterialShapes.Triangle
    StageState.IDLE -> MaterialShapes.Square
}

/**
 * Per-channel peak and RMS meters with VU-style ballistics: instant attack, 24 dB/s release and a
 * 1.5 s peak hold. Bars redraw every frame from draw-phase reads; the numeric readouts refresh a few
 * times a second so they stay legible.
 */
@Composable
internal fun LiveLevelMeter(levels: State<AudioLevels>, playing: Boolean) {
    val meter = remember { MeterBallistics() }
    var frame by remember { mutableLongStateOf(0L) }
    var readout by remember { mutableStateOf(MeterReadout()) }
    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(playing) {
        while (playing || meter.hasSignal) {
            withFrameNanos { now ->
                meter.step(levels.value, now, playing)
                frame = now
            }
        }
        meter.reset()
        frame = 0L
    }
    LaunchedEffect(Unit) {
        while (true) {
            readout = meter.readout(levels.value.clippedSamples)
            delay(READOUT_INTERVAL_MS)
        }
    }

    val channels = readout.channelCount.coerceAtLeast(2)
    Column(
        Modifier.fillMaxWidth().semantics { contentDescription = readout.description() },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(channels) { channel ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    channelLabel(channel, channels),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.width(18.dp),
                )
                Canvas(Modifier.weight(1f).height(14.dp)) {
                    frame
                    val radius = CornerRadius(size.height / 2f)
                    drawRoundRect(scheme.surfaceContainerHighest, cornerRadius = radius)
                    val peak = dbToFraction(meter.peakDb(channel))
                    val rms = dbToFraction(meter.rmsDb(channel))
                    val hold = dbToFraction(meter.holdDb(channel))
                    val hot = meter.holdDb(channel) > -0.1f
                    val fill = if (hot) scheme.error else scheme.primary
                    if (peak > 0f) drawRoundRect(fill.copy(alpha = 0.38f), size = Size(size.width * peak, size.height), cornerRadius = radius)
                    if (rms > 0f) drawRoundRect(fill, size = Size(size.width * rms, size.height), cornerRadius = radius)
                    if (hold > 0f) {
                        val x = (size.width * hold - 3.dp.toPx()).coerceAtLeast(0f)
                        drawRoundRect(
                            if (hot) scheme.error else scheme.tertiary,
                            topLeft = Offset(x, 0f),
                            size = Size(3.dp.toPx(), size.height),
                            cornerRadius = CornerRadius(1.5f.dp.toPx()),
                        )
                    }
                }
                Text(
                    readout.peaks.getOrNull(channel)?.formatDb() ?: "−∞",
                    style = MaterialTheme.typography.labelLarge.tabularFigures(),
                    modifier = Modifier.width(48.dp),
                )
            }
        }
        Text(
            stringResource(R.string.settings_peak_rms_dbfs_crest_overs, readout.peak.formatDb(), readout.rms.formatDb(), readout.crest, readout.overs),
            style = MaterialTheme.typography.bodySmall.tabularFigures(),
            color = if (readout.overs > 0) scheme.error else scheme.onSurfaceVariant,
        )
    }
}

private class MeterBallistics {
    private val peak = FloatArray(MAX_CHANNELS) { FLOOR_DB }
    private val rms = FloatArray(MAX_CHANNELS) { FLOOR_DB }
    private val hold = FloatArray(MAX_CHANNELS) { FLOOR_DB }
    private val holdUntil = LongArray(MAX_CHANNELS)
    private var lastNanos = 0L
    private var lastLevelNanos = 0L
    var channels = 2
        private set

    val hasSignal: Boolean get() = (0 until channels).any { peak[it] > FLOOR_DB || hold[it] > FLOOR_DB }

    fun step(levels: AudioLevels, now: Long, playing: Boolean) {
        val seconds = if (lastNanos == 0L) 0f else (now - lastNanos) / 1_000_000_000f
        lastNanos = now
        val fresh = playing && levels.timestampNanos != lastLevelNanos && now - levels.timestampNanos < STALE_NANOS
        if (fresh) lastLevelNanos = levels.timestampNanos
        channels = levels.peaks.size.coerceIn(1, MAX_CHANNELS)
        val release = RELEASE_DB_PER_SECOND * seconds
        for (channel in 0 until channels) {
            val targetPeak = if (fresh) toDb(levels.peaks[channel]) else FLOOR_DB
            val targetRms = if (fresh) toDb(levels.rms[channel]) else FLOOR_DB
            peak[channel] = if (targetPeak > peak[channel]) targetPeak else max(targetPeak, peak[channel] - release)
            rms[channel] = if (targetRms > rms[channel]) targetRms else max(targetRms, rms[channel] - release)
            if (peak[channel] >= hold[channel]) {
                hold[channel] = peak[channel]
                holdUntil[channel] = now + HOLD_NANOS
            } else if (now > holdUntil[channel]) {
                hold[channel] = max(peak[channel], hold[channel] - release)
            }
        }
    }

    fun reset() {
        peak.fill(FLOOR_DB)
        rms.fill(FLOOR_DB)
        hold.fill(FLOOR_DB)
        lastNanos = 0L
    }

    fun peakDb(channel: Int) = peak.getOrElse(channel) { FLOOR_DB }
    fun rmsDb(channel: Int) = rms.getOrElse(channel) { FLOOR_DB }
    fun holdDb(channel: Int) = hold.getOrElse(channel) { FLOOR_DB }

    fun readout(overs: Long): MeterReadout {
        val peaks = (0 until channels).map { hold[it] }
        val loudestPeak = peaks.maxOrNull() ?: FLOOR_DB
        val loudestRms = (0 until channels).maxOfOrNull { rms[it] } ?: FLOOR_DB
        val crest = if (loudestPeak > FLOOR_DB && loudestRms > FLOOR_DB) "%.1f dB".format(loudestPeak - loudestRms) else "—"
        return MeterReadout(channels, peaks, loudestPeak, loudestRms, crest, overs)
    }
}

private data class MeterReadout(
    val channelCount: Int = 2,
    val peaks: List<Float> = emptyList(),
    val peak: Float = FLOOR_DB,
    val rms: Float = FLOOR_DB,
    val crest: String = "—",
    val overs: Long = 0,
) {
    fun description(): String =
        "Level meter. Peak ${peak.formatDb()} dBFS, RMS ${rms.formatDb()} dBFS, $overs clipped samples"
}

private fun channelLabel(channel: Int, count: Int): String = when {
    count == 2 && channel == 0 -> "L"
    count == 2 && channel == 1 -> "R"
    else -> "${channel + 1}"
}

private fun toDb(linear: Float): Float = if (linear <= 0f) FLOOR_DB else (20f * log10(linear)).coerceAtLeast(FLOOR_DB)

private fun dbToFraction(db: Float): Float = ((db - FLOOR_DB) / -FLOOR_DB).coerceIn(0f, 1f)

private fun Float.formatDb(): String = if (this <= FLOOR_DB) "−∞" else "%.1f".format(this).replace('-', '−')

private const val MAX_CHANNELS = 8
private const val FLOOR_DB = -60f
private const val RELEASE_DB_PER_SECOND = 24f
private const val HOLD_NANOS = 1_500_000_000L
private const val STALE_NANOS = 250_000_000L
private const val READOUT_INTERVAL_MS = 160L
