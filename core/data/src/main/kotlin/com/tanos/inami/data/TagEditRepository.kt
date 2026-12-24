package com.tanos.inami.data

interface TagEditRepository {
    suspend fun write(request: TagEditRequest): TagWriteResult

    /** Finishes files that were cut off because the app was ended while writing them. */
    suspend fun finishInterrupted()
}


/** Outcome of a tag write-back; [NeedsSafGrant] tells the UI to re-request a writable SAF tree. */
sealed interface TagWriteResult {
    data object Success : TagWriteResult
    data class NeedsSafGrant(val suggestedTreeHint: String?) : TagWriteResult
    data class Failed(val reason: String) : TagWriteResult
}
