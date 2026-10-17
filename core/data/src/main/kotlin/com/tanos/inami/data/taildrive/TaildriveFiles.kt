package com.tanos.inami.data.taildrive

internal object TaildriveFiles {
    // Formats Media3 plays without extra decoders, plus the DSD files Inami's own extractor handles.
    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "flac", "m4a", "aac", "ogg", "oga", "opus", "wav", "aif", "aiff", "mka", "dsf", "dff",
    )
    private val COVER_NAMES = listOf("cover", "folder", "front", "album", "albumart")
    private val COVER_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    private val INVALID_NAME_CHARS = Regex("""[\u0000-\u001f"*/:<>?\\|]""")

    fun extensionOf(name: String): String = name.substringAfterLast('.', missingDelimiterValue = "").lowercase()

    fun baseNameOf(name: String): String = name.substringBeforeLast('.', missingDelimiterValue = name)

    fun isHidden(name: String): Boolean = name.startsWith('.')

    fun isAudio(name: String, mimeType: String?): Boolean {
        val extension = extensionOf(name)
        if (extension == "m3u" || extension == "m3u8") return false
        return extension in AUDIO_EXTENSIONS ||
            (extension.isEmpty() && mimeType?.startsWith("audio/", ignoreCase = true) == true)
    }

    fun pickCover(names: Collection<String>): String? {
        val images = names.filter { extensionOf(it) in COVER_EXTENSIONS }
        if (images.isEmpty()) return null
        return COVER_NAMES.firstNotNullOfOrNull { wanted ->
            images.firstOrNull { baseNameOf(it).equals(wanted, ignoreCase = true) }
        } ?: images.singleOrNull()
    }

    fun isLyricsSidecar(name: String, songBaseNames: Set<String>): Boolean = when (extensionOf(name)) {
        "lrc" -> true
        "txt" -> baseNameOf(name).lowercase() in songBaseNames
        else -> false
    }

    fun safeName(name: String): String = name.replace(INVALID_NAME_CHARS, "_").trim().ifEmpty { "_" }


    val naturalOrder: Comparator<String> = Comparator { left, right -> compareNatural(left, right) }

    private fun compareNatural(left: String, right: String): Int {
        var i = 0
        var j = 0
        while (i < left.length && j < right.length) {
            val a = left[i]
            val b = right[j]
            if (a.isDigit() && b.isDigit()) {
                val startA = i
                val startB = j
                while (i < left.length && left[i].isDigit()) i++
                while (j < right.length && right[j].isDigit()) j++
                val numberA = left.substring(startA, i).trimStart('0')
                val numberB = right.substring(startB, j).trimStart('0')
                if (numberA.length != numberB.length) return numberA.length - numberB.length
                val byDigits = numberA.compareTo(numberB)
                if (byDigits != 0) return byDigits
            } else {
                val byChar = a.lowercaseChar().compareTo(b.lowercaseChar())
                if (byChar != 0) return byChar
                i++
                j++
            }
        }
        return (left.length - i) - (right.length - j)
    }
}
