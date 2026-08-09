package com.tanos.inami.data.equalizer.io

import com.tanos.inami.data.EqualizerRepository
import com.tanos.inami.model.CanonicalEqualizerBundle
import com.tanos.inami.model.EqualizerAssignment
import com.tanos.inami.model.EqualizerExportDocument
import com.tanos.inami.model.EqualizerExportFormat
import com.tanos.inami.model.EqualizerFormatId
import com.tanos.inami.model.EqualizerImportFidelity
import com.tanos.inami.model.EqualizerImportPreview
import com.tanos.inami.model.EqualizerPreset
import com.tanos.inami.model.EqualizerPresetSource
import com.tanos.inami.model.EqualizerSourceMetadata
import com.tanos.inami.model.validated
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
class EqualizerImportExportManager @Inject internal constructor(
    private val repository: EqualizerRepository,
    private val registry: EqualizerFormatRegistry,
) {
    fun previewImport(fileName: String, bytes: ByteArray): EqualizerImportPreview {
        require(bytes.size <= MAX_TEXT_BYTES) { "Preset exceeds 4 MiB limit" }
        val decoded = decode(bytes)
        val input = EqualizerImportInput(
            fileName = fileName.take(240).ifBlank { "Imported preset" },
            text = decoded.text,
            encoding = decoded.encoding,
            sha256 = bytes.sha256(),
            importedAtEpochMs = System.currentTimeMillis(),
        )
        val (adapter, match) = registry.detect(input)
        val result = adapter.import(input)
        return EqualizerImportPreview(
            format = match.format,
            formatName = match.displayName,
            fidelity = result.fidelity,
            presets = result.bundle.presets.map { it.validated() },
            assignments = result.bundle.assignments,
            warnings = buildList {
                addAll(result.warnings)
                if (decoded.warning != null) add(decoded.warning)
                if (match.score < 75) add("Format confidence is ${match.score}%. Review before saving.")
            },
            unsupportedEffects = result.unsupportedEffects.ifEmpty { result.bundle.unsupportedEffects },
            source = result.bundle.source,
        )
    }

    suspend fun saveImport(preview: EqualizerImportPreview): List<String> {
        require(preview.fidelity !in setOf(EqualizerImportFidelity.DETECT_ONLY, EqualizerImportFidelity.UNSUPPORTED)) {
            "Detected-only formats cannot be saved"
        }
        val existingIds = repository.presets.first().mapTo(mutableSetOf(), EqualizerPreset::id)
        val remappedIds = mutableMapOf<String, String>()
        val savedIds = preview.presets.map { preset ->
            val newId = if (preset.id in existingIds || preset.id.startsWith("builtin:")) {
                "import:${UUID.randomUUID()}"
            } else {
                preset.id.take(100).ifBlank { "import:${UUID.randomUUID()}" }
            }
            existingIds += newId
            remappedIds[preset.id] = newId
            repository.savePreset(
                preset = preset.copy(id = newId, name = uniqueName(preset.name, repository.presets.first())),
                source = preview.format.presetSource(),
            )
            newId
        }
        preview.assignments.forEach { assignment ->
            val sourceId = remappedIds[assignment.sourcePresetId ?: assignment.presetId] ?: return@forEach
            val snapshot = assignment.configurationSnapshot
            if (snapshot == null) {
                repository.assignPreset(
                    assignment.targetType,
                    assignment.targetKey,
                    sourceId,
                    assignment.priority,
                    assignment.enabled,
                )
            } else {
                repository.assignConfiguration(
                    targetType = assignment.targetType,
                    targetKey = assignment.targetKey,
                    configuration = snapshot.copy(id = sourceId),
                    sourcePresetId = sourceId,
                    sourcePresetName = assignment.sourcePresetNameAtCopyTime,
                    priority = assignment.priority,
                    enabled = assignment.enabled,
                )
            }
        }
        return savedIds
    }

    suspend fun exportPreset(preset: EqualizerPreset, format: EqualizerExportFormat): EqualizerExportDocument {
        val safeName = sanitizeFileName(preset.name)
        return when (format) {
            EqualizerExportFormat.INAMI_JSON -> {
                val bundle = CanonicalEqualizerBundle(
                    source = EqualizerSourceMetadata(
                        adapterId = "inami-json",
                        sourceApp = "Inami",
                        importedAtEpochMs = System.currentTimeMillis(),
                    ),
                    presets = listOf(preset.validated()),
                    assignments = repository.assignments.first().filter { it.presetId == preset.id },
                )
                EqualizerExportDocument(
                    format = format,
                    displayName = "JSON",
                    fileName = "$safeName.inami-eq.json",
                    mimeType = "application/json",
                    content = InamiEqualizerAdapter.export(bundle),
                    fidelity = EqualizerImportFidelity.LOSSLESS,
                )
            }
            EqualizerExportFormat.EQUALIZER_APO -> EqualizerExportDocument(
                format = format,
                displayName = "Equalizer APO",
                fileName = "$safeName - Equalizer APO.txt",
                mimeType = "text/plain",
                content = EqualizerApoAdapter.exportApo(preset.validated()),
                fidelity = EqualizerImportFidelity.FUNCTIONALLY_EQUIVALENT,
                warnings = buildList {
                    if (preset.width.enabled) add("Stereo width is not represented in Equalizer APO output.")
                    if (preset.limiter.enabled) add("Limiter settings are not represented in Equalizer APO output.")
                    if (preset.bands.any { it.channelTarget.name in setOf("MID", "SIDE") }) {
                        add("Mid/side targets were exported as all channels.")
                    }
                },
            )
            EqualizerExportFormat.WAVELET -> EqualizerExportDocument(
                format = format,
                displayName = "Wavelet custom AutoEq",
                fileName = "$safeName - Wavelet.txt",
                mimeType = "text/plain",
                content = EqualizerApoAdapter.exportWavelet(preset.validated()),
                fidelity = EqualizerImportFidelity.APPROXIMATED,
                warnings = listOf(
                    "Wavelet export approximates the preset on its exact frequency grid.",
                    "Wavelet normalizes imported profiles; playback level may differ from Inami preamp.",
                ),
            )
            EqualizerExportFormat.GENERIC_CSV -> EqualizerExportDocument(
                format = format,
                displayName = "Generic parametric CSV",
                fileName = "$safeName.csv",
                mimeType = "text/csv",
                content = GenericTableAdapter.export(preset.validated()),
                fidelity = EqualizerImportFidelity.PARTIAL,
                warnings = listOf("Preset-level preamp, limiter, width and assignments are not represented in CSV."),
            )
        }
    }

    private fun uniqueName(requested: String, existing: List<EqualizerPreset>): String {
        val base = requested.take(100).ifBlank { "Imported preset" }
        val names = existing.mapTo(hashSetOf()) { it.name.lowercase(Locale.US) }
        if (base.lowercase(Locale.US) !in names) return base
        var suffix = 2
        while ("$base ($suffix)".lowercase(Locale.US) in names) suffix++
        return "$base ($suffix)".take(100)
    }

    private fun sanitizeFileName(name: String): String {
        val invalid = Regex("""[\\/:*?\"<>\u0000-\u001F|]""")
        val cleaned = name.replace(invalid, "_").trim().trimEnd('.', ' ').take(120)
        return cleaned.ifBlank { "Equalizer preset" }
    }

    private data class DecodedText(val text: String, val encoding: String, val warning: String? = null)

    private fun decode(bytes: ByteArray): DecodedText {
        if (bytes.startsWith(UTF8_BOM)) {
            return DecodedText(bytes.copyOfRange(3, bytes.size).toString(StandardCharsets.UTF_8), "UTF-8 BOM")
        }
        if (bytes.startsWith(UTF16_LE_BOM)) {
            return DecodedText(bytes.copyOfRange(2, bytes.size).toString(StandardCharsets.UTF_16LE), "UTF-16 LE")
        }
        if (bytes.startsWith(UTF16_BE_BOM)) {
            return DecodedText(bytes.copyOfRange(2, bytes.size).toString(StandardCharsets.UTF_16BE), "UTF-16 BE")
        }
        val utf8 = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return runCatching { DecodedText(utf8.decode(ByteBuffer.wrap(bytes)).toString(), "UTF-8") }
            .getOrElse {
                DecodedText(
                    text = bytes.toString(Charsets.ISO_8859_1),
                    encoding = "Windows-1252 compatible",
                    warning = "Source was not valid UTF-8; decoded with a single-byte fallback.",
                )
            }
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256")
        .digest(this)
        .joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xff) }

    private fun EqualizerFormatId.presetSource(): EqualizerPresetSource = when (this) {
        EqualizerFormatId.INAMI_JSON -> EqualizerPresetSource.IMPORTED_INAMI
        EqualizerFormatId.REW -> EqualizerPresetSource.IMPORTED_REW
        EqualizerFormatId.AUTO_EQ -> EqualizerPresetSource.IMPORTED_AUTOEQ
        EqualizerFormatId.WAVELET -> EqualizerPresetSource.IMPORTED_WAVELET
        EqualizerFormatId.EASY_EFFECTS -> EqualizerPresetSource.IMPORTED_EASY_EFFECTS
        EqualizerFormatId.GENERIC_TABLE -> EqualizerPresetSource.IMPORTED_GENERIC
        else -> EqualizerPresetSource.IMPORTED_APO
    }

    private companion object {
        const val MAX_TEXT_BYTES = 4 * 1024 * 1024
        val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val UTF16_LE_BOM = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val UTF16_BE_BOM = byteArrayOf(0xFE.toByte(), 0xFF.toByte())
    }
}
