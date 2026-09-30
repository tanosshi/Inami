package com.tanos.inami.model

import kotlinx.serialization.Serializable

@Serializable
data class SoulseekSearchItem(
    val username: String,
    val fileName: String,
    val sizeBytes: Long,
    val bitrateKbps: Int? = null,
    val durationSeconds: Int? = null,
    val freeUploadSlot: Boolean = false,
)

@Serializable
data class SoulseekLoginResult(
    val username: String,
    val serverMessage: String = "",
)

@Serializable
data class SoulseekSearchResult(
    val items: List<SoulseekSearchItem>,
    val userCount: Int = 0,
)

@Serializable
data class SoulseekDownloadResult(
    val ok: Boolean,
    val localFile: String? = null,
    val receivedBytes: Long = 0,
    val message: String? = null,
)

data class SoulseekRanked(
    val query: String,
    val items: List<SoulseekSearchItem>,
    val best: SoulseekSearchItem?,
)

@Serializable
data class SoulseekConnectionState(
    val username: String? = null,
    val connecting: Boolean = false,
    val status: String? = null,
)
