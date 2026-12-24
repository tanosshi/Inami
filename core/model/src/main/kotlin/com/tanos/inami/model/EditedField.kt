package com.tanos.inami.model

/** A field a person typed themselves; looking up song info never replaces it. */
enum class EditedField {
    TITLE,
    ARTIST,
    ALBUM,
    GENRES,
    YEAR,
    ;

    companion object {
        fun decode(value: String): Set<EditedField> {
            if (value.isEmpty()) return emptySet()
            val names = value.split(',')
            return entries.filterTo(LinkedHashSet()) { it.name in names }
        }

        fun encode(fields: Set<EditedField>): String = fields.sorted().joinToString(",") { it.name }
    }
}
