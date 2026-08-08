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
import com.tanos.inami.model.PreampConfig
import com.tanos.inami.model.UnsupportedEqualizerEffect
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

internal object EasyEffectsAdapter : EqualizerFormatAdapter {
    private val json = Json { ignoreUnknownKeys = true }

    override val id = EqualizerFormatId.EASY_EFFECTS
    override val displayName = "EasyEffects"

    override fun sniff(input: EqualizerImportInput): EqualizerFormatMatch {
        val text = input.text
        if (!text.trimStart().startsWith("{")) return noMatch(id, displayName)
        val reasons = buildList {
            if (text.contains("\"plugins_order\"")) add("plugins_order")
            if (Regex("""\"equalizer(?:#\d+)?\"""").containsMatchIn(text)) add("equalizer plugin")
            if (text.contains("\"left\"") && text.contains("\"right\"")) add("split channels")
            if (text.contains("\"band0\"")) add("band objects")
        }
        val score = reasons.size * 24
        return EqualizerFormatMatch(id, displayName, score.coerceAtMost(96), reasons)
    }

    override fun import(input: EqualizerImportInput): AdapterImportResult {
        val root = runCatching { json.parseToJsonElement(input.text) as JsonObject }
            .getOrElse { error("Invalid EasyEffects JSON") }
        val plugins = mutableListOf<JsonObject>()
        collectEqualizers(root, plugins)
        require(plugins.isNotEmpty()) { "No EasyEffects equalizer plugin found" }
        val warnings = linkedSetOf<String>()
        val unsupported = root["plugins_order"]?.let { order ->
            Regex("""[A-Za-z][A-Za-z0-9_-]*(?:#\d+)?""").findAll(order.toString())
                .map { it.value }
                .filterNot { it.startsWith("equalizer") }
                .distinct()
                .map { UnsupportedEqualizerEffect(it, "Plugin settings were not imported") }
                .toList()
        }.orEmpty()
        val bands = mutableListOf<EqualizerBand>()
        var preamp = 0.0
        plugins.forEach { plugin ->
            preamp += plugin.number("input-gain") + plugin.number("output-gain")
            listOf("left" to EqualizerChannelTarget.LEFT, "right" to EqualizerChannelTarget.RIGHT).forEach { (key, target) ->
                val side = plugin[key] as? JsonObject ?: return@forEach
                side.entries.sortedBy { it.key }.filter { it.key.startsWith("band") }.forEach { (_, value) ->
                    val band = value as? JsonObject ?: return@forEach
                    if (band.boolean("mute")) return@forEach
                    bands += EqualizerBand(
                        id = "easyeffects:${UUID.randomUUID()}",
                        type = parseType(band.string("type"), warnings),
                        frequencyHz = band.number("frequency", 1_000.0),
                        gainDb = band.number("gain"),
                        q = band.number("q", 1.0).coerceAtLeast(0.01),
                        channelTarget = target,
                    )
                }
            }
        }
        require(bands.isNotEmpty()) { "EasyEffects preset contains no supported EQ bands" }
        if (plugins.size > 1) warnings += "Combined ${plugins.size} linear equalizer plugins in plugin order."
        if (preamp != 0.0) warnings += "Input and output gain stages were collapsed into one preamp."
        if (bands.size > 64) warnings += "Only the first 64 filters were imported."
        val preset = EqualizerPreset(
            id = "import:${UUID.randomUUID()}",
            name = input.fileName.substringBeforeLast('.').ifBlank { "EasyEffects preset" },
            description = "Imported from EasyEffects",
            preamp = PreampConfig(userPreampDb = preamp, autoHeadroomEnabled = false),
            bands = bands.take(64),
        )
        return AdapterImportResult(
            bundle = CanonicalEqualizerBundle(
                source = EqualizerSourceMetadata(
                    adapterId = "easy-effects",
                    sourceApp = "EasyEffects",
                    sourceFileName = input.fileName,
                    importedAtEpochMs = input.importedAtEpochMs,
                    originalHashSha256 = input.sha256,
                    originalEncoding = input.encoding,
                ),
                presets = listOf(preset),
                unsupportedEffects = unsupported,
            ),
            fidelity = if (unsupported.isEmpty()) EqualizerImportFidelity.FUNCTIONALLY_EQUIVALENT else EqualizerImportFidelity.PARTIAL,
            warnings = warnings.toList(),
            unsupportedEffects = unsupported,
        )
    }

    private fun collectEqualizers(element: JsonElement, output: MutableList<JsonObject>) {
        if (element !is JsonObject) return
        element.forEach { (key, value) ->
            if ((key == "equalizer" || key.startsWith("equalizer#")) && value is JsonObject) output += value
            if (value is JsonObject) collectEqualizers(value, output)
        }
    }

    private fun JsonObject.number(key: String, default: Double = 0.0): Double =
        get(key)?.jsonPrimitive?.doubleOrNull?.takeIf(Double::isFinite) ?: default

    private fun JsonObject.string(key: String): String = get(key)?.jsonPrimitive?.content.orEmpty()

    private fun JsonObject.boolean(key: String): Boolean = string(key).equals("true", ignoreCase = true)

    private fun parseType(value: String, warnings: MutableSet<String>): EqualizerFilterType = when (value.lowercase()) {
        "bell", "peak", "peaking" -> EqualizerFilterType.PEAK
        "low-shelf", "lowshelf" -> EqualizerFilterType.LOW_SHELF
        "high-shelf", "highshelf" -> EqualizerFilterType.HIGH_SHELF
        "low-pass", "lowpass" -> EqualizerFilterType.LOW_PASS
        "high-pass", "highpass" -> EqualizerFilterType.HIGH_PASS
        "notch" -> EqualizerFilterType.NOTCH
        "band-pass", "bandpass" -> EqualizerFilterType.BAND_PASS_SKIRT
        "all-pass", "allpass" -> EqualizerFilterType.ALL_PASS
        else -> {
            warnings += "Unknown EasyEffects filter '$value' was imported as peak."
            EqualizerFilterType.PEAK
        }
    }
}
