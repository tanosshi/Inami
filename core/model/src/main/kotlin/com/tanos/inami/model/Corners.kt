package com.tanos.inami.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.math.roundToInt

/** The pages of the corner editor, each with a preview of its own. */
enum class CornerArea(val label: String) {
    COVERS("Covers"),
    BARS("Bars"),
    LISTS("Lists"),
    CONTROLS("Buttons"),
    WINDOWS("Pop-ups"),
}

/**
 * A part of the app whose corners can be set apart from the rest. [standard] is its radius in dp while nobody changed
 * anything and [largest] the one past which it stops changing. A [pill] closes to a half circle there.
 */
enum class CornerPart(val label: String, val area: CornerArea, val standard: Int, val largest: Int, val pill: Boolean = false) {
    LIST_COVER("Covers in lists", CornerArea.COVERS, standard = 20, largest = 28, pill = true),
    GRID_COVER("Covers in grids", CornerArea.COVERS, standard = 28, largest = 48),
    PAGE_COVER("Big covers on pages", CornerArea.COVERS, standard = 32, largest = 48),

    MINI_PLAYER("Mini player", CornerArea.BARS, standard = 16, largest = 40),
    MINI_PLAYER_COVER("Mini player cover", CornerArea.BARS, standard = 20, largest = 26, pill = true),
    MINI_PLAYER_BUTTON("Mini player button", CornerArea.BARS, standard = 24, largest = 24, pill = true),
    FLOATING_BAR("Floating tab bar", CornerArea.BARS, standard = 32, largest = 32, pill = true),

    GROUP("Groups of rows", CornerArea.LISTS, standard = 28, largest = 40),
    GROUP_INNER("Rows inside a group", CornerArea.LISTS, standard = 6, largest = 28),
    CARD("Cards", CornerArea.LISTS, standard = 28, largest = 48),

    BUTTON("Buttons and search bars", CornerArea.CONTROLS, standard = 24, largest = 24, pill = true),
    FLOATING_BUTTON("Floating buttons", CornerArea.CONTROLS, standard = 28, largest = 28, pill = true),
    CHIP("Chips", CornerArea.CONTROLS, standard = 12, largest = 16, pill = true),
    FIELD("Text fields", CornerArea.CONTROLS, standard = 8, largest = 28, pill = true),
    BADGE("Badges and icon circles", CornerArea.CONTROLS, standard = 24, largest = 24, pill = true),

    SHEET("Sheets from the bottom", CornerArea.WINDOWS, standard = 32, largest = 48),
    DIALOG("Dialogs", CornerArea.WINDOWS, standard = 32, largest = 48),
    MENU("Menus", CornerArea.WINDOWS, standard = 28, largest = 32),
    MESSAGE("Short messages", CornerArea.WINDOWS, standard = 8, largest = 24, pill = true),
    ;

    /** This part's radius when the whole app goes to [general], measured against [CornerSettings.STANDARD]. */
    fun scaledTo(general: Int): Int =
        (standard * general / CornerSettings.STANDARD.toFloat()).roundToInt().coerceIn(0, largest)

    companion object {
        fun of(area: CornerArea): List<CornerPart> = entries.filter { it.area == area }
    }
}

/** One look for every corner in the app. [general] null leaves them to the theme. */
enum class CornerStyle(val label: String, val general: Int?) {
    SHARP("Sharp", 0),
    SOFT("Soft", 10),
    STANDARD("Standard", null),
    ROUND("Round", 28),
    ROUNDEST("Roundest", 40),
}

/** [general] moves every part at once, [own] holds the parts that no longer follow it. */
data class CornerSettings(val general: Int? = null, val own: Map<CornerPart, Int> = emptyMap()) {
    val isStandard: Boolean get() = general == null && own.isEmpty()

    val style: CornerStyle? get() = CornerStyle.entries.firstOrNull { it.general == general }

    /** The radius of [part] in dp, null while the theme decides. */
    fun radius(part: CornerPart): Int? = own[part] ?: general?.let(part::scaledTo)

    /** Null puts [part] back among the ones that follow [general]. */
    fun with(part: CornerPart, radius: Int?): CornerSettings =
        copy(own = if (radius == null) own - part else own + (part to radius.coerceIn(0, part.largest)))

    companion object {
        const val STANDARD = 20
        const val LARGEST = 48

        /** Unknown parts and damaged entries are dropped, so a settings file of another version still loads. */
        fun decodeOwn(text: String?): Map<CornerPart, Int> = text.orEmpty().split(',').mapNotNull { entry ->
            val part = CornerPart.entries.firstOrNull { it.name == entry.substringBefore('=') } ?: return@mapNotNull null
            entry.substringAfter('=', "").toIntOrNull()?.let { part to it.coerceIn(0, part.largest) }
        }.toMap()

        fun encodeOwn(own: Map<CornerPart, Int>): String = own.entries.joinToString(",") { "${it.key.name}=${it.value}" }
    }
}

/** Written as text, so a backup from a version with other parts still opens. */
object CornerOverridesSerializer : KSerializer<Map<CornerPart, Int>> {
    override val descriptor = PrimitiveSerialDescriptor("com.tanos.inami.model.CornerOverrides", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Map<CornerPart, Int>) = encoder.encodeString(CornerSettings.encodeOwn(value))

    override fun deserialize(decoder: Decoder): Map<CornerPart, Int> = CornerSettings.decodeOwn(decoder.decodeString())
}
