package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
enum class EqualizerFormatId {
    INAMI_JSON,
    EQUALIZER_APO,
    REW,
    AUTO_EQ,
    WAVELET,
    GENERIC_TABLE,
    EASY_EFFECTS,
    POWERAMP,
    PEACE,
    AUDACITY,
    ROCKBOX,
    VIPER,
    JAMES_DSP,
    UNKNOWN,
}

@Serializable
enum class EqualizerImportFidelity {
    LOSSLESS,
    FUNCTIONALLY_EQUIVALENT,
    APPROXIMATED,
    PARTIAL,
    DETECT_ONLY,
    UNSUPPORTED,
}

@Serializable
data class EqualizerSourceMetadata(
    val adapterId: String,
    val sourceApp: String? = null,
    val sourceVersion: String? = null,
    val sourceFileName: String? = null,
    val importedAtEpochMs: Long = 0L,
    val originalHashSha256: String = "",
    val originalEncoding: String? = null,
)

@Serializable
data class UnsupportedEqualizerEffect(
    val name: String,
    val detail: String? = null,
)

@Serializable
data class CanonicalEqualizerBundle(
    val schemaVersion: Int = 1,
    val source: EqualizerSourceMetadata,
    val presets: List<EqualizerPreset>,
    val assignments: List<EqualizerAssignment> = emptyList(),
    val unsupportedEffects: List<UnsupportedEqualizerEffect> = emptyList(),
)

data class EqualizerFormatMatch(
    val format: EqualizerFormatId,
    val displayName: String,
    val score: Int,
    val reasons: List<String>,
)

data class EqualizerImportPreview(
    val format: EqualizerFormatId,
    val formatName: String,
    val fidelity: EqualizerImportFidelity,
    val presets: List<EqualizerPreset>,
    val assignments: List<EqualizerAssignment> = emptyList(),
    val warnings: List<String> = emptyList(),
    val unsupportedEffects: List<UnsupportedEqualizerEffect> = emptyList(),
    val source: EqualizerSourceMetadata,
)

@Serializable
enum class EqualizerExportFormat {
    INAMI_JSON,
    EQUALIZER_APO,
    WAVELET,
    GENERIC_CSV,
}

data class EqualizerExportDocument(
    val format: EqualizerExportFormat,
    val displayName: String,
    val fileName: String,
    val mimeType: String,
    val content: ByteArray,
    val fidelity: EqualizerImportFidelity,
    val warnings: List<String> = emptyList(),
)
