package com.tanos.inami.common

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

sealed interface InamiResult<out T> {
    data object Loading : InamiResult<Nothing>
    data class Success<T>(val data: T) : InamiResult<T>
    data class Error(val throwable: Throwable) : InamiResult<Nothing>
}

fun <T> Flow<T>.asResult(): Flow<InamiResult<T>> =
    map<T, InamiResult<T>> { InamiResult.Success(it) }
        .onStart { emit(InamiResult.Loading) }
        .catch { emit(InamiResult.Error(it)) }
