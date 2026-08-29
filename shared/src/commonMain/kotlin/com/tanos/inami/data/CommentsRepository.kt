package com.tanos.inami.data

import com.tanos.inami.model.AppSettings
import com.tanos.inami.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
data class SongComments(
    val comments: List<EnrichedComment> = emptyList(),
    val translatedComments: List<EnrichedComment> = emptyList(),
    val translatedLanguage: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

fun EnrichedComment.cleanForDisplay(): EnrichedComment = copy(
    user = user.cleanCommentMarkup(),
    text = text.cleanCommentMarkup(),
)

private fun String.cleanCommentMarkup(): String = replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
    .replace(Regex("<[^>]+>"), " ")
    .replace("&quot;", "\"")
    .replace("&#34;", "\"")
    .replace("&#39;", "'")
    .replace("&apos;", "'")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace(Regex("[\\t ]+"), " ")
    .replace(Regex(" *\\n *"), "\n")
    .trim()

interface PlayerCommentsRepository {
    fun observe(songId: Long): Flow<SongComments>
    fun refresh(song: Song, settings: AppSettings, force: Boolean = false)
}
