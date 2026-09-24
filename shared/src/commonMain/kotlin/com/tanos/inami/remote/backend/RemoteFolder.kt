package com.tanos.inami.remote.backend

/** Display data only: no provider URI or host path. IDs belong to this device's cache. */
data class RemoteFolder(
    val id: Long,
    val name: String?,
    val parentId: Long?,
    val songCount: Int,
    val childCount: Int,
)