package com.tanos.inami.data.equalizer.io

import com.tanos.inami.model.CanonicalEqualizerBundle
import com.tanos.inami.model.EqualizerFormatId
import com.tanos.inami.model.EqualizerFormatMatch
import com.tanos.inami.model.EqualizerImportFidelity
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerSourceMetadata
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object InamiEqualizerAdapter : EqualizerFormatAdapter {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    override val id = EqualizerFormatId.INAMI_JSON
    override val displayName = "Inami EQ JSON"

    override fun sniff(input: EqualizerImportInput): EqualizerFormatMatch {
        val text = input.text.trimStart()
        if (!text.startsWith("{")) return noMatch(id, displayName)
        val reasons = buildList {
            if (text.contains("\"schemaVersion\"")) add("schemaVersion")
            if (text.contains("\"presets\"")) add("presets array")
            if (text.contains("\"formatVersion\"")) add("Inami preset version")
            if (input.fileName.endsWith(".inami-eq.json", ignoreCase = true)) add("Inami extension")
        }
        val score = when {
            reasons.size >= 3 -> 100
            reasons.size == 2 -> 88
            reasons.isNotEmpty() -> 58
            else -> 0
        }
        return EqualizerFormatMatch(id, displayName, score, reasons)
    }

    override fun import(input: EqualizerImportInput): AdapterImportResult {
        val decoded = runCatching { json.decodeFromString<CanonicalEqualizerBundle>(input.text) }
            .recoverCatching {
                val preset = json.decodeFromString<EqualizerPreset>(input.text)
                CanonicalEqualizerBundle(
                    source = source(input),
                    presets = listOf(preset),
                )
            }
            .getOrElse { error("Invalid Inami equalizer JSON: ${it.message ?: "malformed document"}") }
        require(decoded.schemaVersion in 1..1) { "Unsupported Inami EQ schema ${decoded.schemaVersion}" }
        require(decoded.presets.isNotEmpty()) { "Inami EQ document contains no presets" }
        return AdapterImportResult(
            bundle = decoded.copy(source = source(input)),
            fidelity = EqualizerImportFidelity.LOSSLESS,
        )
    }

    fun export(bundle: CanonicalEqualizerBundle): ByteArray =
        json.encodeToString(bundle).encodeToByteArray()

    private fun source(input: EqualizerImportInput) = EqualizerSourceMetadata(
        adapterId = "inami-json",
        sourceApp = "Inami",
        sourceFileName = input.fileName,
        importedAtEpochMs = input.importedAtEpochMs,
        originalHashSha256 = input.sha256,
        originalEncoding = input.encoding,
    )
}
