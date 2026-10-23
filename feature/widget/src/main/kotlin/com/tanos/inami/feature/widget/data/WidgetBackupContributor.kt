package com.tanos.inami.feature.widget.data

import com.tanos.inami.data.BackupContributor
import com.tanos.inami.data.BackupSettingsGroup
import com.tanos.inami.feature.widget.model.WidgetStyle
import javax.inject.Inject
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Saved widget styles and Widget Studio options. Placed widgets are not carried: their ids belong to this launcher. */
class WidgetBackupContributor @Inject constructor(
    private val repository: WidgetStudioRepository,
) : BackupContributor {
    override val id: String = "widget_studio"
    override val group: BackupSettingsGroup = BackupSettingsGroup.WIDGETS

    override suspend fun export(): JsonElement {
        val state = repository.snapshot()
        return WidgetJson.encodeToJsonElement(WidgetBackup.serializer(), WidgetBackup(state.presets, state.settings))
    }

    override suspend fun restore(data: JsonElement) {
        val backup = WidgetJson.decodeFromJsonElement(WidgetBackup.serializer(), data)
        repository.restoreBackup(backup.presets, backup.settings)
    }
}

@Serializable
private data class WidgetBackup(
    val presets: List<WidgetStyle> = emptyList(),
    val settings: WidgetStudioSettings = WidgetStudioSettings(),
)
