package com.tanos.inami.data.equalizer.io

import com.tanos.inami.model.CanonicalEqualizerBundle
import com.tanos.inami.model.EqualizerFormatId
import com.tanos.inami.model.EqualizerFormatMatch
import com.tanos.inami.model.EqualizerImportFidelity
import com.tanos.inami.model.EqualizerSourceMetadata
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class EqualizerFormatRegistry @Inject constructor() {
    private val adapters: List<EqualizerFormatAdapter> = listOf(
        InamiEqualizerAdapter,
        EqualizerApoAdapter,
        EasyEffectsAdapter,
        GenericTableAdapter,
        DetectOnlyEqualizerAdapter,
    )

    fun detect(input: EqualizerImportInput): Pair<EqualizerFormatAdapter, EqualizerFormatMatch> {
        val ranked = adapters
            .map { adapter -> adapter to adapter.sniff(input) }
            .sortedByDescending { it.second.score }
        val best = ranked.first()
        require(best.second.score >= 55) { "Unsupported or unrecognized equalizer preset" }
        return best
    }
}

internal object DetectOnlyEqualizerAdapter : EqualizerFormatAdapter {
    override val id = EqualizerFormatId.UNKNOWN
    override val displayName = "Unsupported preset"

    override fun sniff(input: EqualizerImportInput): EqualizerFormatMatch {
        val lowerName = input.fileName.lowercase()
        val text = input.text.trimStart()
        val detected = when {
            lowerName.endsWith(".peace") -> EqualizerFormatId.PEACE to "Peace"
            lowerName.endsWith(".vdc") || text.startsWith("SR_44100:") -> EqualizerFormatId.VIPER to "ViPER DDC"
            lowerName.endsWith(".irs") -> EqualizerFormatId.VIPER to "Impulse response"
            lowerName.endsWith(".tar") -> EqualizerFormatId.JAMES_DSP to "JamesDSP archive"
            text.startsWith("<map") && text.contains("viper", ignoreCase = true) -> EqualizerFormatId.VIPER to "ViPER preset"
            text.startsWith("[") && text.contains("\"parametric\"") && text.contains("\"bands\"") ->
                EqualizerFormatId.POWERAMP to "Poweramp Equalizer"
            text.contains("FilterCurve:") || (text.startsWith("<") && text.contains("<curve")) ->
                EqualizerFormatId.AUDACITY to "Audacity curve"
            text.contains("eq enabled:", ignoreCase = true) && text.contains("eq band", ignoreCase = true) ->
                EqualizerFormatId.ROCKBOX to "Rockbox EQ"
            else -> return noMatch(id, displayName)
        }
        return EqualizerFormatMatch(detected.first, detected.second, 70, listOf("Known signature; no verified schema adapter"))
    }

    override fun import(input: EqualizerImportInput): AdapterImportResult {
        val match = sniff(input)
        return AdapterImportResult(
            bundle = CanonicalEqualizerBundle(
                source = EqualizerSourceMetadata(
                    adapterId = match.format.name.lowercase(),
                    sourceApp = match.displayName,
                    sourceFileName = input.fileName,
                    importedAtEpochMs = input.importedAtEpochMs,
                    originalHashSha256 = input.sha256,
                    originalEncoding = input.encoding,
                ),
                presets = emptyList(),
            ),
            fidelity = EqualizerImportFidelity.DETECT_ONLY,
            warnings = listOf("Format detected, but this schema is not fixture-validated. No settings were guessed."),
        )
    }
}
