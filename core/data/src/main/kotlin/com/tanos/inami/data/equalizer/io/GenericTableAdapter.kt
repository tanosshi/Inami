package com.tanos.inami.data.equalizer.io

import com.tanos.inami.model.CanonicalEqualizerBundle
import com.tanos.inami.model.EqualizerBand
import com.tanos.inami.model.EqualizerChannelTarget
import com.tanos.inami.model.EqualizerFilterType
import com.tanos.inami.model.EqualizerFormatId
import com.tanos.inami.model.EqualizerFormatMatch
import com.tanos.inami.model.EqualizerImportFidelity
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerSourceMetadata
import java.util.Locale
import java.util.UUID

internal object GenericTableAdapter : EqualizerFormatAdapter {
    override val id = EqualizerFormatId.GENERIC_TABLE
    override val displayName = "Generic EQ table"

    override fun sniff(input: EqualizerImportInput): EqualizerFormatMatch {
        val lines = input.text.lineSequence().map(String::trim).filter(String::isNotEmpty).take(20).toList()
        if (lines.isEmpty()) return noMatch(id, displayName)
        val header = lines.first().lowercase()
        val hasHeader = "freq" in header && ("gain" in header || "db" in header)
        val numericRows = lines.drop(if (hasHeader) 1 else 0).count { row ->
            split(row, delimiter(row)).take(2).all { parseNumber(it, delimiter(row)) != null }
        }
        val score = when {
            hasHeader && numericRows >= 2 -> 82
            numericRows >= 3 -> 62
            else -> 0
        }
        return EqualizerFormatMatch(id, displayName, score, buildList {
            if (hasHeader) add("frequency/gain header")
            if (numericRows > 0) add("$numericRows numeric rows")
        })
    }

    override fun import(input: EqualizerImportInput): AdapterImportResult {
        val lines = input.text.lineSequence().map(String::trim).filter { it.isNotEmpty() && !it.startsWith('#') }
            .take(50_001).toList()
        require(lines.size <= 50_000) { "Table exceeds 50,000 line limit" }
        require(lines.isNotEmpty()) { "Table is empty" }
        val delimiter = delimiter(lines.first())
        val first = split(lines.first(), delimiter).map { it.lowercase() }
        val hasHeader = first.any { "freq" in it } && first.any { "gain" in it || it == "db" }
        val frequencyIndex = first.indexOfFirst { "freq" in it }.takeIf { it >= 0 } ?: 0
        val gainIndex = first.indexOfFirst { "gain" in it || it == "db" }.takeIf { it >= 0 } ?: 1
        val qIndex = first.indexOfFirst { it == "q" || "quality" in it }
        val typeIndex = first.indexOfFirst { "type" in it || "filter" in it }
        val channelIndex = first.indexOfFirst { "channel" in it }
        val warnings = linkedSetOf<String>()
        val bands = lines.drop(if (hasHeader) 1 else 0).mapIndexedNotNull { index, row ->
            val cells = split(row, delimiter)
            val frequency = cells.getOrNull(frequencyIndex)?.let { parseNumber(it, delimiter) }
            val gain = cells.getOrNull(gainIndex)?.let { parseNumber(it, delimiter) }
            if (frequency == null || gain == null || !frequency.isFinite() || !gain.isFinite() || frequency <= 0.0) {
                warnings += "Skipped malformed row ${index + 1 + if (hasHeader) 1 else 0}."
                return@mapIndexedNotNull null
            }
            EqualizerBand(
                id = "table:${UUID.randomUUID()}",
                type = cells.getOrNull(typeIndex)?.let(::parseType) ?: EqualizerFilterType.PEAK,
                frequencyHz = frequency,
                gainDb = gain,
                q = cells.getOrNull(qIndex)?.let { parseNumber(it, delimiter) }?.takeIf { it > 0.0 } ?: 1.0,
                channelTarget = cells.getOrNull(channelIndex)?.let(::parseChannel) ?: EqualizerChannelTarget.ALL,
            )
        }
        require(bands.isNotEmpty()) { "Table contains no valid EQ rows" }
        if (bands.size > 64) warnings += "Only the first 64 table rows were imported."
        val preset = EqualizerPreset(
            id = "import:${UUID.randomUUID()}",
            name = input.fileName.substringBeforeLast('.').ifBlank { "Imported table" },
            description = "Imported from a generic EQ table",
            bands = bands.take(64),
        )
        return AdapterImportResult(
            bundle = CanonicalEqualizerBundle(
                source = EqualizerSourceMetadata(
                    adapterId = "generic-table",
                    sourceFileName = input.fileName,
                    importedAtEpochMs = input.importedAtEpochMs,
                    originalHashSha256 = input.sha256,
                    originalEncoding = input.encoding,
                ),
                presets = listOf(preset),
            ),
            fidelity = if (qIndex >= 0) EqualizerImportFidelity.LOSSLESS else EqualizerImportFidelity.APPROXIMATED,
            warnings = warnings.toList(),
        )
    }

    fun export(preset: EqualizerPreset): ByteArray = buildString {
        appendLine("frequency_hz,gain_db,q,type,channel")
        preset.bands.forEach { band ->
            appendLine(listOf(
                band.frequencyHz.number(),
                band.gainDb.number(),
                band.q.number(),
                band.type.name,
                band.channelTarget.name,
            ).joinToString(","))
        }
    }.encodeToByteArray()

    private fun delimiter(line: String): Char = when {
        '\t' in line -> '\t'
        ';' in line -> ';'
        else -> ','
    }

    private fun split(line: String, delimiter: Char): List<String> = line.split(delimiter).map(String::trim)

    private fun parseNumber(value: String, delimiter: Char): Double? {
        val normalized = if (delimiter != ',') value.replace(',', '.') else value
        return normalized.toDoubleOrNull()?.takeIf(Double::isFinite)
    }

    private fun parseType(value: String): EqualizerFilterType = when (value.trim().uppercase(Locale.US)) {
        "PK", "PEAK", "BELL" -> EqualizerFilterType.PEAK
        "LS", "LOW_SHELF", "LOWSHELF" -> EqualizerFilterType.LOW_SHELF
        "HS", "HIGH_SHELF", "HIGHSHELF" -> EqualizerFilterType.HIGH_SHELF
        "LP", "LOW_PASS", "LOWPASS" -> EqualizerFilterType.LOW_PASS
        "HP", "HIGH_PASS", "HIGHPASS" -> EqualizerFilterType.HIGH_PASS
        "NO", "NOTCH" -> EqualizerFilterType.NOTCH
        "BP", "BAND_PASS", "BANDPASS" -> EqualizerFilterType.BAND_PASS_SKIRT
        "AP", "ALL_PASS", "ALLPASS" -> EqualizerFilterType.ALL_PASS
        else -> EqualizerFilterType.PEAK
    }

    private fun parseChannel(value: String): EqualizerChannelTarget = when (value.trim().uppercase(Locale.US)) {
        "L", "LEFT" -> EqualizerChannelTarget.LEFT
        "R", "RIGHT" -> EqualizerChannelTarget.RIGHT
        "MID", "M" -> EqualizerChannelTarget.MID
        "SIDE", "S" -> EqualizerChannelTarget.SIDE
        else -> EqualizerChannelTarget.ALL
    }

    private fun Double.number(): String = String.format(Locale.US, "%.6f", this).trimEnd('0').trimEnd('.')
}
