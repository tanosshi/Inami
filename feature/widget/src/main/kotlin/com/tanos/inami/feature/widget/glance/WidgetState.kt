package com.tanos.inami.feature.widget.glance

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tanos.inami.feature.widget.data.WidgetJson
import com.tanos.inami.feature.widget.model.NowPlayingSnapshot
import com.tanos.inami.feature.widget.model.WidgetStyle

enum class WidgetPanel { NONE, HISTORY, UP_NEXT }

internal object WidgetStateKeys {
    val Snapshot = stringPreferencesKey("snapshot")
    val Style = stringPreferencesKey("style")
    val Panel = intPreferencesKey("panel")
}

internal fun MutablePreferences.writeRender(snapshotJson: String, styleJson: String) {
    this[WidgetStateKeys.Snapshot] = snapshotJson
    this[WidgetStateKeys.Style] = styleJson
}

internal fun Preferences.panel(): WidgetPanel =
    WidgetPanel.entries.getOrElse(this[WidgetStateKeys.Panel] ?: 0) { WidgetPanel.NONE }

internal fun encodeSnapshot(snapshot: NowPlayingSnapshot): String =
    WidgetJson.encodeToString(NowPlayingSnapshot.serializer(), snapshot)

internal fun encodeStyle(style: WidgetStyle): String = WidgetJson.encodeToString(WidgetStyle.serializer(), style)

internal fun decodeSnapshot(json: String?): NowPlayingSnapshot? = json?.let {
    runCatching { WidgetJson.decodeFromString(NowPlayingSnapshot.serializer(), it) }.getOrNull()
}

internal fun decodeStyle(json: String?): WidgetStyle? = json?.let {
    runCatching { WidgetJson.decodeFromString(WidgetStyle.serializer(), it) }.getOrNull()
}
