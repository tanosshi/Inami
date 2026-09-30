package com.tanos.inami.data

import kotlinx.coroutines.flow.StateFlow

sealed interface TranslationBatchState {
    data object Idle : TranslationBatchState
    data class Running(val completed: Int, val total: Int, val currentTitle: String) : TranslationBatchState
    data class Completed(val translated: Int, val skipped: Int, val failed: Int) : TranslationBatchState
    data class Failed(val message: String) : TranslationBatchState
    data object Cancelled : TranslationBatchState
}

interface TranslationBatchService : AutoCloseable {
    val state: StateFlow<TranslationBatchState>
    fun start()
    fun cancel()
    fun retry()
}
