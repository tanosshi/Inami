package com.tanos.inami.ambience

import android.content.Context
import com.tanos.inami.model.AmbienceSound
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

internal data class AmbienceClip(
    val assetPath: String,
    val recording: String,
    val startSec: Double,
    val durationMs: Long? = null,
) {
    val uri: String get() = "asset:///$assetPath"
}

@Singleton
internal class AmbienceCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cache = ConcurrentHashMap<AmbienceSound, List<AmbienceClip>>()

    fun clips(sound: AmbienceSound): List<AmbienceClip> = cache.getOrPut(sound) { load(sound) }

    private fun load(sound: AmbienceSound): List<AmbienceClip> {
        val folder = "$ROOT/${sound.assetFolder}"
        sound.noiseFile?.let { return listOf(AmbienceClip("$folder/$it", recording = it, startSec = 0.0, NOISE_DURATION_MS)) }
        val manifest = context.assets.open("$folder/manifest.json").bufferedReader().use { it.readText() }
        val entries = JSONArray(manifest)
        return List(entries.length()) { index ->
            val entry = entries.getJSONObject(index)
            AmbienceClip(
                assetPath = "$folder/${entry.getString("file")}",
                recording = entry.getString("source"),
                startSec = entry.getDouble("start"),
                durationMs = (entry.optDouble("duration", Double.NaN) * 1_000).takeIf { !it.isNaN() }?.toLong(),
            )
        }.sortedWith(compareBy({ it.recording }, { it.startSec }))
    }

    private companion object {
        const val ROOT = "ambience"
        const val NOISE_DURATION_MS = 60_000L
    }
}
