package com.tanos.inami.provider.soulseek.data

import kotlinx.coroutines.flow.StateFlow
import java.io.File

enum class SoulseekStreamStatus {
    DOWNLOADING,
    COMPLETED,
    FAILED,
}

data class SoulseekStreamCompletion(
    val status: SoulseekStreamStatus,
    val libraryUri: String?,
    val message: String?,
)

interface SoulseekStreamHandle {
    val id: String

    val cacheFile: File

    val total: Long

    val watermark: StateFlow<Long>

    val completion: StateFlow<SoulseekStreamCompletion?>

    fun cancel()
}
