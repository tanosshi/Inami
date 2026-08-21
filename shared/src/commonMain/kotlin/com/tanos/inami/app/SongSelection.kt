package com.tanos.inami.app

import com.tanos.inami.model.Song

internal fun selectionRangeIds(areaSongs: List<Song>, anchorId: Long?, targetId: Long): Set<Long> {
    val targetIndex = areaSongs.indexOfFirst { it.id == targetId }
    val anchorIndex = areaSongs.indexOfFirst { it.id == anchorId }
    if (targetIndex < 0 || anchorIndex < 0) return setOf(targetId)
    val range = if (anchorIndex <= targetIndex) anchorIndex..targetIndex else targetIndex..anchorIndex
    return range.mapTo(linkedSetOf()) { areaSongs[it].id }
}
