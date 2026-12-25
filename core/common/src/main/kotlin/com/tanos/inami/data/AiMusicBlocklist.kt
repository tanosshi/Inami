package com.tanos.inami.data

import com.tanos.inami.common.UserFacingException
import com.tanos.inami.common.causeChain
import com.tanos.inami.model.AiMusicFilter
import com.tanos.inami.model.AiMusicList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

interface AiMusicBlocklist {
    /** What the chosen lists block right now; null only until the saved lists were read after the app started. */
    val filter: StateFlow<AiMusicFilter?>

    val lists: StateFlow<Map<AiMusicList, AiMusicListState>>

    suspend fun current(): AiMusicFilter = filter.value ?: filter.filterNotNull().first()

    /** Asks again for a list whose download failed. */
    fun retry(list: AiMusicList)
}

data class AiMusicListState(
    val phase: AiMusicListPhase = AiMusicListPhase.IDLE,
    /** Artists on the copy in use; null without one. */
    val artists: Int? = null,
    val updatedAtMs: Long? = null,
)

enum class AiMusicListPhase { IDLE, WAITING_FOR_CONNECTION, DOWNLOADING, FAILED }

class AiMusicBlockedException(title: String) : UserFacingException(
    if (title.isBlank()) "This song is by an artist on your AI music lists." else "“$title” is by an artist on your AI music lists.",
)

fun Throwable.isAiMusicBlock(): Boolean = causeChain().any { it is AiMusicBlockedException }

object NoAiMusicBlocklist : AiMusicBlocklist {
    override val filter: StateFlow<AiMusicFilter?> = MutableStateFlow(AiMusicFilter.Empty)
    override val lists: StateFlow<Map<AiMusicList, AiMusicListState>> = MutableStateFlow(emptyMap())
    override fun retry(list: AiMusicList) = Unit
}
