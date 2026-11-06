package com.tanos.inami.remote.android

/**
 * The name other devices see for this phone until it is renamed: "Samsung S24+", not "Samsung SM-S926B".
 * Android has no public marketing-name API, so Samsung's model codes are mapped here; other makers already
 * report readable models ("Pixel 9 Pro") and are only prefixed with the maker.
 */
internal object FriendlyDeviceName {

    fun of(manufacturer: String, model: String): String {
        val maker = manufacturer.trim().lowercase().replaceFirstChar(Char::uppercaseChar)
        val cleanModel = model.trim()
        val readable = when {
            maker.equals("Samsung", ignoreCase = true) -> samsung(cleanModel) ?: cleanModel
            else -> cleanModel
        }
        val name = if (maker.isNotEmpty() && !readable.startsWith(maker, ignoreCase = true)) "$maker $readable" else readable
        return name.filterNot(Char::isISOControl).take(128).ifBlank { "Android" }
    }

    /** The old default, kept to recognise names that were never chosen by the user. */
    fun raw(manufacturer: String, model: String): String {
        val maker = manufacturer.trim()
        val cleanModel = model.trim()
        val name = if (maker.isNotEmpty() && !cleanModel.startsWith(maker, ignoreCase = true)) {
            "${maker.replaceFirstChar(Char::uppercaseChar)} $cleanModel"
        } else cleanModel
        return name.filterNot(Char::isISOControl).take(128).ifBlank { "Android" }
    }

    // SM-S926B, SM-S926U1, SM-S926N … all share the first four characters after "SM-".
    private fun samsung(model: String): String? {
        val code = model.uppercase().removePrefix("SAMSUNG").trim().removePrefix("SM-").take(4)
        return SAMSUNG[code]
    }

    private val SAMSUNG = mapOf(
        "S901" to "S22", "S906" to "S22+", "S908" to "S22 Ultra", "S711" to "S23 FE",
        "S911" to "S23", "S916" to "S23+", "S918" to "S23 Ultra", "S721" to "S24 FE",
        "S921" to "S24", "S926" to "S24+", "S928" to "S24 Ultra", "S731" to "S25 FE",
        "S931" to "S25", "S936" to "S25+", "S938" to "S25 Ultra", "S937" to "S25 Edge",
        "S941" to "S26", "S946" to "S26+", "S948" to "S26 Ultra",
        "F936" to "Z Fold4", "F946" to "Z Fold5", "F956" to "Z Fold6", "F966" to "Z Fold7",
        "F721" to "Z Flip4", "F731" to "Z Flip5", "F741" to "Z Flip6", "F761" to "Z Flip7", "F766" to "Z Flip7 FE",
        "A146" to "A14 5G", "A145" to "A14", "A155" to "A15", "A156" to "A15 5G", "A165" to "A16", "A166" to "A16 5G",
        "A245" to "A24", "A256" to "A25", "A266" to "A26", "A346" to "A34", "A356" to "A35", "A366" to "A36",
        "A546" to "A54", "A556" to "A55", "A566" to "A56",
        "M346" to "M34", "M356" to "M35", "M556" to "M55",
        "X710" to "Tab S9", "X716" to "Tab S9", "X810" to "Tab S9+", "X816" to "Tab S9+", "X910" to "Tab S9 Ultra",
        "X916" to "Tab S9 Ultra", "X820" to "Tab S10+", "X826" to "Tab S10+", "X920" to "Tab S10 Ultra", "X926" to "Tab S10 Ultra",
        "X510" to "Tab S9 FE", "X516" to "Tab S9 FE", "X610" to "Tab S9 FE+", "X616" to "Tab S9 FE+",
    )
}
