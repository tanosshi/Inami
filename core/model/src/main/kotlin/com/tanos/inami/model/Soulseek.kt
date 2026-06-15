package com.tanos.inami.model

data class SoulseekLoginResult(
    val username: String,
    val serverMessage: String,
)

data class SoulseekSearchItem(
    val username: String,
    val fileName: String,
    val sizeBytes: Long,
    val bitrateKbps: Int? = null,
    val durationSeconds: Int? = null,
    val freeUploadSlot: Boolean = false,
)

data class SoulseekSearchResult(
    val items: List<SoulseekSearchItem>,
    val respondingUsers: Int,
)

data class SoulseekDownloadResult(
    val ok: Boolean,
    val filePath: String?,
    val bytes: Long,
    val message: String?,
)

data class SoulseekRanked(
    val query: String,
    val items: List<SoulseekSearchItem>,
    val best: SoulseekSearchItem?,
)
