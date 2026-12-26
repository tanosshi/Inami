package com.tanos.inami.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** A setting behind a slider: [value] follows the finger at once, [save] runs when the finger rests. */
class DraftedSetting<T : Any>(
    private val scope: CoroutineScope,
    saved: Flow<T>,
    private val saveDelayMs: Long = 120L,
    private val save: suspend (T) -> Unit,
) {
    private data class Draft<T>(val value: T, val written: Boolean = false)

    private val draft = MutableStateFlow<Draft<T>?>(null)
    private var saving: Job? = null

    // The draft goes only once this very flow has seen it saved. Dropped from anywhere else, the old value shows for a moment.
    val value: Flow<T> = combine(saved, draft) { saved, draft ->
        if (draft != null && draft.written && draft.value == saved) this.draft.compareAndSet(draft, null)
        draft?.value ?: saved
    }.distinctUntilChanged()

    fun set(value: T) {
        draft.value = Draft(value)
        saving?.cancel()
        saving = scope.launch {
            delay(saveDelayMs)
            save(value)
            draft.compareAndSet(Draft(value), Draft(value, written = true))
        }
    }
}
