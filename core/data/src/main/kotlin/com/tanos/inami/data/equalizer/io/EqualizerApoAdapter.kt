package com.tanos.inami.data.equalizer.io

import com.tanos.inami.model.BandQBehavior
import com.tanos.inami.model.CanonicalEqualizerBundle
import com.tanos.inami.model.EqualizerAutomaticQ
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerBandLayouts
import com.tanos.inami.model.EqualizerBandwidthMode
import com.tanos.inami.model.EqualizerChannelTarget
import com.tanos.inami.model.EqualizerFilterType
import com.tanos.inami.model.EqualizerFormatId
import com.tanos.inami.model.EqualizerFormatMatch
import com.tanos.inami.model.EqualizerImportFidelity
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerSourceMetadata
import com.tanos.inami.model.PreampConfig
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

internal object EqualizerApoAdapter : EqualizerFormatAdapter {
    private val filterHeader = Regex(
        """(?i)^Filter\s+\d+\s*:\s*(ON|OFF)\s+(PK|PEQ|LS|LSC|HS|HSC|LP|LPQ|HP|HPQ|NO|NOTCH|BP|AP)\s+Fc\s+([^\s]+)\s*Hz(.*)$""",
    )
    private val preampPattern = Regex("""(?i)^Preamp\s*:\s*([^\s]+)\s*dB""")
    private val channelPattern = Regex("""(?i)^Channel\s*:\s*(.+)$""")
    private val gainPattern = Regex("""(?i)\bGain\s+([^\s]+)\s*dB""")
    private val qPattern = Regex("""(?i)\bQ\s+([^\s]+)""")
    private val bandwidthPattern = Regex("""(?i)\bBW\s+Oct\s+([^\s]+)""")

    override val id = EqualizerFormatId.EQUALIZER_APO
    override val displayName = "Equalizer APO / REW / AutoEq"

    override fun sniff(input: EqualizerImportInput): EqualizerFormatMatch {
        val lines = input.text.lineSequence().take(2_000).toList()
        val reasons = buildList {
            if (lines.any { it.trimStart().startsWith("GraphicEQ:", ignoreCase = true) }) add("GraphicEQ command")
            if (lines.any { filterHeader.matches(it.trim()) }) add("parametric Filter command")
            if (lines.any { preampPattern.matches(it.trim()) }) add("Preamp command")
            if (lines.any { channelPattern.matches(it.trim()) }) add("Channel command")
            if (input.fileName.contains("ParametricEQ", ignoreCase = true) ||
                input.fileName.contains("FixedBandEQ", ignoreCase = true) ||
                input.fileName.contains("GraphicEQ", ignoreCase = true)
            ) add("AutoEq filename")
            if (input.text.contains("Room EQ Wizard", ignoreCase = true)) add("REW header")
        }
        val score = listOf(
            if ("GraphicEQ command" in reasons) 40 else 0,
            if ("parametric Filter command" in reasons) 40 else 0,
            if ("Preamp command" in reasons) 20 else 0,
            if ("Channel command" in reasons) 10 else 0,
            if ("AutoEq filename" in reasons || "REW header" in reasons) 10 else 0,
        ).sum().coerceAtMost(100)
        val format = classify(input, lines)
        return EqualizerFormatMatch(format, format.displayName(), score, reasons)
    }

    override fun import(input: EqualizerImportInput): AdapterImportResult {
        val lines = input.text.lineSequence().map(String::trim).filter(String::isNotEmpty).take(50_001).toList()
        require(lines.size <= 50_000) { "Preset exceeds 50,000 line limit" }
        val match = sniff(input)
        var preampDb = 0.0
        var channel = EqualizerChannelTarget.ALL
        val bands = mutableListOf<EqualizerBand>()
        val warnings = linkedSetOf<String>()
        val unsupported = linkedSetOf<String>()

        lines.forEach { line ->
            preampPattern.matchEntire(line)?.let { matchResult ->
                preampDb = matchResult.groupValues[1].finiteNumber("preamp")
                return@forEach
            }
            channelPattern.matchEntire(line)?.let { matchResult ->
                channel = parseChannel(matchResult.groupValues[1], warnings)
                return@forEach
            }
            if (line.startsWith("GraphicEQ:", ignoreCase = true)) {
                bands += parseGraphicEq(line.substringAfter(':'), warnings)
                return@forEach
            }
            filterHeader.matchEntire(line)?.let { matchResult ->
                if (bands.size >= 2_000) error("Preset exceeds 2,000 filter limit")
                val enabled = matchResult.groupValues[1].equals("ON", ignoreCase = true)
                val type = parseType(matchResult.groupValues[2])
                val frequency = matchResult.groupValues[3].finiteNumber("frequency")
                val tail = matchResult.groupValues[4]
                val gain = gainPattern.find(tail)?.groupValues?.get(1)?.finiteNumber("gain") ?: 0.0
                val q = qPattern.find(tail)?.groupValues?.get(1)?.finiteNumber("Q")
                val bandwidth = bandwidthPattern.find(tail)?.groupValues?.get(1)?.finiteNumber("bandwidth")
                bands += EqualizerBand(
                    id = "import:${UUID.randomUUID()}",
                    enabled = enabled,
                    type = type,
                    frequencyHz = frequency,
                    gainDb = gain,
                    q = q ?: 1.0,
                    bandwidthOctaves = bandwidth,
                    bandwidthMode = if (bandwidth != null) EqualizerBandwidthMode.OCTAVES else EqualizerBandwidthMode.Q,
                    channelTarget = channel,
                )
                return@forEach
            }
            when {
                line.startsWith("#") -> Unit
                line.startsWith("Include:", true) -> unsupported += "Include"
                line.startsWith("Convolution:", true) -> unsupported += "Convolution"
                line.startsWith("Delay:", true) -> unsupported += "Delay"
                line.startsWith("Copy:", true) -> unsupported += "Channel routing"
                line.startsWith("Device:", true) -> unsupported += "Device selection"
                line.startsWith("Stage:", true) -> unsupported += "Stage"
            }
        }
        require(bands.isNotEmpty()) { "No supported equalizer filters found" }
        val isGraphic = lines.any { it.startsWith("GraphicEQ:", true) }
        val limitedBands = bands.take(64)
        if (bands.size > limitedBands.size) warnings += "Only 64 filters can be active; remaining filters were omitted."
        if (unsupported.isNotEmpty()) warnings += "Unsupported commands: ${unsupported.joinToString()}"
        val preset = EqualizerPreset(
            id = "import:${UUID.randomUUID()}",
            name = input.fileName.substringBeforeLast('.').ifBlank { match.format.displayName() },
            description = "Imported from ${match.format.displayName()}",
            preamp = PreampConfig(userPreampDb = preampDb, autoHeadroomEnabled = false),
            bandLayout = EqualizerBandLayouts.infer(limitedBands),
            bands = if (isGraphic) EqualizerAutomaticQ.apply(limitedBands) else limitedBands,
        )
        val fidelity = when {
            isGraphic -> EqualizerImportFidelity.APPROXIMATED
            unsupported.isNotEmpty() -> EqualizerImportFidelity.PARTIAL
            else -> EqualizerImportFidelity.FUNCTIONALLY_EQUIVALENT
        }
        return AdapterImportResult(
            bundle = CanonicalEqualizerBundle(
                source = EqualizerSourceMetadata(
                    adapterId = match.format.name.lowercase(),
                    sourceApp = match.format.displayName(),
                    sourceFileName = input.fileName,
                    importedAtEpochMs = input.importedAtEpochMs,
                    originalHashSha256 = input.sha256,
                    originalEncoding = input.encoding,
                ),
                presets = listOf(preset),
            ),
            fidelity = fidelity,
            warnings = warnings.toList(),
        )
    }

    fun exportApo(preset: EqualizerPreset): ByteArray = buildString {
        appendLine("Preamp: ${preset.preamp.userPreampDb.db()} dB")
        var activeChannel = EqualizerChannelTarget.ALL
        preset.bands.forEachIndexed { index, band ->
            if (band.channelTarget != activeChannel) {
                appendLine("Channel: ${band.channelTarget.apoChannel()}")
                activeChannel = band.channelTarget
            }
            append("Filter ${index + 1}: ${if (band.enabled) "ON" else "OFF"} ${band.type.apoType()} ")
            append("Fc ${band.frequencyHz.number()} Hz")
            if (band.type.supportsGain()) append(" Gain ${band.gainDb.db()} dB")
            val bandwidthOctaves = band.bandwidthOctaves
            if (band.bandwidthMode == EqualizerBandwidthMode.OCTAVES && bandwidthOctaves != null) {
                append(" BW Oct ${bandwidthOctaves.number()}")
            } else {
                append(" Q ${band.q.number()}")
            }
            appendLine()
        }
    }.encodeToByteArray()

    fun exportWavelet(preset: EqualizerPreset): ByteArray {
        val ordered = preset.bands.filter { it.enabled }.sortedBy { it.frequencyHz }
        val values = WAVELET_FREQUENCIES.joinToString("; ") { frequency ->
            val gain = interpolateGain(ordered, frequency.toDouble()) + preset.preamp.userPreampDb
            "$frequency ${gain.db(3)}"
        }
        return "GraphicEQ: $values\n".encodeToByteArray()
    }

    private fun parseGraphicEq(body: String, warnings: MutableSet<String>): List<EqualizerBand> {
        val points = body.split(';').mapNotNull { token ->
            val values = token.trim().split(Regex("""\s+"""))
            if (values.size < 2) return@mapNotNull null
            val frequency = values[0].toDoubleOrNull()
            val gain = values[1].toDoubleOrNull()
            if (frequency == null || gain == null || !frequency.isFinite() || !gain.isFinite() || frequency <= 0.0) null
            else frequency to gain
        }
        require(points.isNotEmpty()) { "GraphicEQ contains no valid points" }
        val selected = if (points.size <= 64) points else List(64) { index ->
            points[((index.toDouble() / 63.0) * (points.lastIndex)).roundToInt()]
        }
        if (points.size > 64) warnings += "Graphic curve was fitted to 64 parametric points."
        return selected.mapIndexed { index, (frequency, gain) ->
            EqualizerBand(
                id = "graphic:${UUID.randomUUID()}",
                type = EqualizerFilterType.PEAK,
                frequencyHz = frequency,
                gainDb = gain,
                q = 4.318,
                qBehavior = BandQBehavior.AUTOMATIC_FROM_SPACING,
                generatedByLayout = true,
                layoutPosition = index,
                generatedBySimpleMode = true,
                label = "Graphic ${index + 1}",
            )
        }
    }

    private fun classify(input: EqualizerImportInput, lines: List<String>): EqualizerFormatId = when {
        lines.singleOrNull { it.startsWith("GraphicEQ:", true) }
            ?.substringAfter(':')
            ?.split(';')
            ?.mapNotNull { it.trim().substringBefore(' ').toIntOrNull() }
            == WAVELET_FREQUENCIES -> EqualizerFormatId.WAVELET
        input.text.contains("Room EQ Wizard", ignoreCase = true) -> EqualizerFormatId.REW
        input.fileName.contains("ParametricEQ", true) || input.fileName.contains("FixedBandEQ", true) ||
            input.fileName.contains("GraphicEQ", true) -> EqualizerFormatId.AUTO_EQ
        else -> EqualizerFormatId.EQUALIZER_APO
    }

    private fun parseChannel(value: String, warnings: MutableSet<String>): EqualizerChannelTarget {
        val normalized = value.trim().uppercase(Locale.US)
        return when (normalized) {
            "L", "LEFT" -> EqualizerChannelTarget.LEFT
            "R", "RIGHT" -> EqualizerChannelTarget.RIGHT
            "L R", "R L", "ALL" -> EqualizerChannelTarget.ALL
            else -> {
                warnings += "Channel '$value' was imported as all channels."
                EqualizerChannelTarget.ALL
            }
        }
    }

    private fun parseType(code: String): EqualizerFilterType = when (code.uppercase(Locale.US)) {
        "PK", "PEQ" -> EqualizerFilterType.PEAK
        "LS", "LSC" -> EqualizerFilterType.LOW_SHELF
        "HS", "HSC" -> EqualizerFilterType.HIGH_SHELF
        "LP", "LPQ" -> EqualizerFilterType.LOW_PASS
        "HP", "HPQ" -> EqualizerFilterType.HIGH_PASS
        "NO", "NOTCH" -> EqualizerFilterType.NOTCH
        "BP" -> EqualizerFilterType.BAND_PASS_SKIRT
        "AP" -> EqualizerFilterType.ALL_PASS
        else -> error("Unsupported filter type $code")
    }

    private fun EqualizerFormatId.displayName(): String = when (this) {
        EqualizerFormatId.REW -> "Room EQ Wizard"
        EqualizerFormatId.AUTO_EQ -> "AutoEq"
        EqualizerFormatId.WAVELET -> "Wavelet"
        else -> "Equalizer APO"
    }

    private fun String.finiteNumber(label: String): Double =
        toDoubleOrNull()?.takeIf(Double::isFinite) ?: error("Invalid $label value '$this'")

    private fun Double.number(decimals: Int = 4): String =
        String.format(Locale.US, "%.${decimals}f", this).trimEnd('0').trimEnd('.')

    private fun Double.db(decimals: Int = 3): String = number(decimals).let { if (this >= 0.0) "+$it" else it }

    private fun EqualizerChannelTarget.apoChannel(): String = when (this) {
        EqualizerChannelTarget.LEFT -> "L"
        EqualizerChannelTarget.RIGHT -> "R"
        else -> "ALL"
    }

    private fun EqualizerFilterType.apoType(): String = when (this) {
        EqualizerFilterType.PEAK -> "PK"
        EqualizerFilterType.LOW_SHELF -> "LS"
        EqualizerFilterType.HIGH_SHELF -> "HS"
        EqualizerFilterType.LOW_PASS -> "LPQ"
        EqualizerFilterType.HIGH_PASS -> "HPQ"
        EqualizerFilterType.NOTCH -> "NO"
        EqualizerFilterType.BAND_PASS_SKIRT, EqualizerFilterType.BAND_PASS_PEAK -> "BP"
        EqualizerFilterType.ALL_PASS -> "AP"
        EqualizerFilterType.TILT -> "PK"
    }

    private fun EqualizerFilterType.supportsGain(): Boolean = this in setOf(
        EqualizerFilterType.PEAK,
        EqualizerFilterType.LOW_SHELF,
        EqualizerFilterType.HIGH_SHELF,
        EqualizerFilterType.TILT,
    )

    private fun interpolateGain(bands: List<EqualizerBand>, frequency: Double): Double {
        if (bands.isEmpty()) return 0.0
        val nearest = bands.minBy { kotlin.math.abs(kotlin.math.ln(it.frequencyHz / frequency)) }
        return nearest.gainDb
    }

    val WAVELET_FREQUENCIES = listOf(
        20, 21, 22, 23, 24, 26, 27, 29, 30, 32, 34, 36, 38, 40, 43, 45, 48, 50, 53, 56,
        59, 63, 66, 70, 74, 78, 83, 87, 92, 97, 103, 109, 115, 121, 128, 136, 143, 151, 160,
        169, 178, 188, 199, 210, 222, 235, 248, 262, 277, 292, 309, 326, 345, 364, 385, 406,
        429, 453, 479, 506, 534, 565, 596, 630, 665, 703, 743, 784, 829, 875, 924, 977, 1032,
        1090, 1151, 1216, 1284, 1357, 1433, 1514, 1599, 1689, 1784, 1885, 1991, 2103, 2221,
        2347, 2479, 2618, 2766, 2921, 3086, 3260, 3443, 3637, 3842, 4058, 4287, 4528, 4783,
        5052, 5337, 5637, 5955, 6290, 6644, 7018, 7414, 7831, 8272, 8738, 9230, 9749, 10298,
        10878, 11490, 12137, 12821, 13543, 14305, 15110, 15961, 16860, 17809, 18812, 19871,
    )
}
