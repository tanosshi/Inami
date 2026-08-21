package com.tanos.inami.data

import com.tanos.inami.model.YouTubeMusicLibrary

sealed interface YouTubeMusicConnection {
    data object Disconnected : YouTubeMusicConnection
    data object Loading : YouTubeMusicConnection

    data class Connected(
        val library: YouTubeMusicLibrary,
        val isRefreshing: Boolean = false,
        val refreshError: String? = null,
        val lastSuccessfulUpdateMillis: Long = 0L,
    ) : YouTubeMusicConnection

    data class Error(val message: String) : YouTubeMusicConnection
}
