package com.tanos.inami.feature.shell.settings.songinfo

import com.tanos.inami.model.CustomProviderCategory
import kotlinx.serialization.Serializable

/** The pages behind the Song info settings. The names are part of saved navigation state. */
@Serializable
enum class SongInfoDestination(val kind: CustomProviderCategory? = null) {
    COVERS(CustomProviderCategory.COVERS),
    LYRICS(CustomProviderCategory.LYRICS),
    TAGS(CustomProviderCategory.TAGS),
    ARTIST_PHOTOS(CustomProviderCategory.ARTIST_COVERS),
    COMMENTS(CustomProviderCategory.COMMENTS),
    OWN_SOURCES,
    ADD_SOURCE,
    TEST_SOURCES,
    SCHEDULE,
    MISSES,
    FILES,
}
