package com.tanos.inami.feature.library.model

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data object Empty : UiState<Nothing>
    data class Content<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

fun <T> List<T>.toUiState(): UiState<List<T>> =
    if (isEmpty()) UiState.Empty else UiState.Content(this)

fun <T, R> UiState<T>.mapContent(transform: (T) -> R): UiState<R> = when (this) {
    UiState.Loading -> UiState.Loading
    UiState.Empty -> UiState.Empty
    is UiState.Content -> UiState.Content(transform(data))
    is UiState.Error -> this
}
