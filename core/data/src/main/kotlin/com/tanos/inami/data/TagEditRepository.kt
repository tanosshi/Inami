package com.tanos.inami.data

interface TagEditRepository {
    suspend fun write(request: TagEditRequest): TagWriteResult

    /** Finishes files that were cut off because the app was ended while writing them. Returns how many still wait. */
    suspend fun finishInterrupted(): Int

    /** Unfinished files the user knows about aren't counted again. */
    suspend fun stopMentioningUnfinished()
}


/** Outcome of a tag write-back; [NeedsSafGrant] tells the UI to re-request a writable SAF tree. */
sealed interface TagWriteResult {
    data object Success : TagWriteResult
    data class NeedsSafGrant(val suggestedTreeHint: String?) : TagWriteResult
    data class Failed(val reason: String) : TagWriteResult
}
