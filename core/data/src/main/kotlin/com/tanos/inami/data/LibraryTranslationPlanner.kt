package com.tanos.inami.data

import android.content.Context
import com.tanos.inami.common.deviceLanguageCode
import com.tanos.inami.data.internal.resolveTargetLanguage
import com.tanos.inami.database.MetadataCacheDao
import com.tanos.inami.database.TranslationCandidateRow
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Songs whose lyrics still need a translation, and the data that takes. */
data class LibraryTranslationPlan(val songs: Int, val bytes: Long)

class LibraryTranslationPlanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val dao: MetadataCacheDao,
) {
    suspend fun plan(): LibraryTranslationPlan {
        val target = resolveTargetLanguage(
            settings.observeSettings().first().translationTargetLanguage,
            deviceLanguageCode(context),
        )
        return pendingTranslationCandidates(dao.songsNeedingTranslation(), target).toPlan()
    }
}

/** The lyrics go out once and come back in both languages. */
internal fun List<TranslationCandidateRow>.toPlan() =
    LibraryTranslationPlan(songs = size, bytes = sumOf { it.lyricsBytes } * TRIPS_PER_LYRIC)

private const val TRIPS_PER_LYRIC = 3
