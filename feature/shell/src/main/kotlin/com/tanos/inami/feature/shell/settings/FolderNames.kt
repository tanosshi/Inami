package com.tanos.inami.feature.shell.settings

import android.net.Uri

/** A picked folder's path the way a person would say it. */
internal fun readableTreeUri(uri: String): String {
    val documentId = Uri.decode(uri.substringAfter("/tree/", uri).substringBefore("/document/"))
    val volume = documentId.substringBefore(':', missingDelimiterValue = "")
    val path = documentId.substringAfter(':')
    return when {
        volume.isEmpty() -> documentId
        volume == "primary" -> path.ifEmpty { "Internal storage" }
        else -> "$volume/$path".trimEnd('/')
    }
}
