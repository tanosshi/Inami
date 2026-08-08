package com.tanos.inami.data.equalizer.io

import com.tanos.inami.model.CanonicalEqualizerBundle
import com.tanos.inami.model.EqualizerFormatId
import com.tanos.inami.model.EqualizerFormatMatch
import com.tanos.inami.model.EqualizerImportFidelity
import com.tanos.inami.model.UnsupportedEqualizerEffect

internal data class EqualizerImportInput(
    val fileName: String,
    val text: String,
    val encoding: String,
    val sha256: String,
    val importedAtEpochMs: Long,
)

internal data class AdapterImportResult(
    val bundle: CanonicalEqualizerBundle,
    val fidelity: EqualizerImportFidelity,
    val warnings: List<String> = emptyList(),
    val unsupportedEffects: List<UnsupportedEqualizerEffect> = emptyList(),
)

internal interface EqualizerFormatAdapter {
    val id: EqualizerFormatId
    val displayName: String

    fun sniff(input: EqualizerImportInput): EqualizerFormatMatch

    fun import(input: EqualizerImportInput): AdapterImportResult
}

internal fun noMatch(format: EqualizerFormatId, displayName: String) =
    EqualizerFormatMatch(format, displayName, 0, emptyList())
