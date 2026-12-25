package com.tanos.inami.feature.shell.settings.data

import com.tanos.inami.model.NetworkingSettings
import com.tanos.inami.model.SaverTopic
import com.tanos.inami.network.http.NetworkKind
import com.tanos.inami.network.http.NetworkState

/** What this build and the installed sources can do online; a choice about anything else is left out. */
internal data class DataOptions(
    val streams: Boolean,
    val youTube: Boolean,
    val soulseek: Boolean,
    val comments: Boolean,
    val updates: Boolean,
) {
    val topics: List<SaverTopic> = SaverTopic.entries.filter {
        when (it) {
            SaverTopic.STREAMS, SaverTopic.PRELOADING -> streams
            SaverTopic.COMMENTS -> comments
            SaverTopic.UPDATES -> updates
            SaverTopic.COVERS, SaverTopic.LOOKUPS, SaverTopic.SYNC -> true
        }
    }
}

internal enum class DataMood { LOADS, SAVES, NO_CONNECTION, OFFLINE_MODE }

/** The one thing the top of the page says: which network this is and what Inami does on it right now. */
internal data class DataStatus(
    val mood: DataMood,
    val kind: NetworkKind,
    val metered: Boolean,
    /** What waits right now, in the order of the switches further down. */
    val held: List<SaverTopic>,
)

internal fun dataStatus(settings: NetworkingSettings, network: NetworkState, options: DataOptions): DataStatus {
    val now = settings.copy(connected = network.connected, metered = network.metered)
    val held = if (now.isOffline) emptyList() else options.topics.filter(now::holdsBack)
    return DataStatus(
        mood = when {
            now.offlineMode -> DataMood.OFFLINE_MODE
            !now.connected -> DataMood.NO_CONNECTION
            held.isNotEmpty() -> DataMood.SAVES
            else -> DataMood.LOADS
        },
        kind = network.kind,
        metered = network.metered,
        held = held,
    )
}
