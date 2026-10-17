package com.tanos.inami.feature.widget.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetStyle
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream

@Serializable
data class WidgetStudioState(
    val instances: Map<Int, WidgetStyle> = emptyMap(),
    val presets: List<WidgetStyle> = emptyList(),
    val trash: List<TrashedStyle> = emptyList(),
    val settings: WidgetStudioSettings = WidgetStudioSettings(),
    val lastSnapshot: NowPlayingSnapshot? = null,
    val previewsVersion: Int = 0,
)

@Serializable
data class TrashedStyle(
    val style: WidgetStyle,
    val deletedAt: Long,
    val fromWidget: Boolean,
)

@Serializable
data class WidgetStudioSettings(
    val progressRefreshSec: Int = DEFAULT_PROGRESS_REFRESH_SEC,
    val livePreview: Boolean = true,
) {
    companion object {
        const val DEFAULT_PROGRESS_REFRESH_SEC = 5
        val PROGRESS_REFRESH_OPTIONS = listOf(0, 2, 5, 10, 30)
    }
}

internal val WidgetJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
}

internal object WidgetStudioStateSerializer : Serializer<WidgetStudioState> {
    override val defaultValue: WidgetStudioState = WidgetStudioState()

    override suspend fun readFrom(input: InputStream): WidgetStudioState = try {
        WidgetJson.decodeFromString(WidgetStudioState.serializer(), input.readBytes().decodeToString())
    } catch (error: SerializationException) {
        throw CorruptionException("Widget studio state is unreadable", error)
    } catch (error: IllegalArgumentException) {
        throw CorruptionException("Widget studio state is unreadable", error)
    }

    override suspend fun writeTo(t: WidgetStudioState, output: OutputStream) {
        output.write(WidgetJson.encodeToString(WidgetStudioState.serializer(), t).encodeToByteArray())
    }
}
