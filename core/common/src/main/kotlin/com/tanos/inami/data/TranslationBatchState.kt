package com.tanos.inami.data

sealed interface TranslationBatchState {
    data object Idle : TranslationBatchState
    data class Running(val completed: Int, val total: Int, val currentTitle: String) : TranslationBatchState
    data class Completed(val translated: Int, val skipped: Int, val failed: Int) : TranslationBatchState
    data class Failed(val message: String) : TranslationBatchState
    data object Cancelled : TranslationBatchState
}
