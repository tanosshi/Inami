package com.tanos.inami.model

/**
 * One folder in the library's folder browser, for any backend. Display data only: [id] belongs to the
 * backend that listed it and never exposes a path.
 */
data class LibraryFolder(
    val id: Long,
    val name: String?,
    val parentId: Long?,
    val songCount: Int,
    val childCount: Int,
)
