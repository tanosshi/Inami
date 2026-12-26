package com.tanos.inami.feature.widget.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class WidgetStyle(
    val id: String = newStyleId(),
    val name: String = "",
    val layout: WidgetLayout = WidgetLayout.PIXEL,
    val colors: WidgetColorConfig = WidgetColorConfig(),
    val background: WidgetBackground = WidgetBackground.SOLID,
    val backgroundOpacity: Int = 100,
    val artworkDim: Int = 35,
    val cornerRadiusDp: Int = 28,
    val paddingDp: Int = 16,
    val artShape: ArtShape = ArtShape.ROUNDED,
    val artCornerDp: Int = 16,
    val buttonShape: ButtonShape = ButtonShape.SQUIRCLE,
    val buttonEmphasis: ButtonEmphasis = ButtonEmphasis.FILLED,
    val font: WidgetFont = WidgetFont.GOOGLE_SANS_FLEX,
    val titleSizeSp: Int = 18,
    val bodySizeSp: Int = 14,
    val titleMaxLines: Int = 2,
    val boldTitle: Boolean = true,
    val centerText: Boolean = false,
    val label: String = "Now playing",
    val hidden: Set<WidgetElement> = emptySet(),
    val progressStyle: ProgressStyle = ProgressStyle.ROUNDED,
    val spin: Boolean = false,
    val spinSpeed: SpinSpeed = SpinSpeed.NORMAL,
    val tapAction: TapAction = TapAction.OPEN_PLAYER,
    val artTapAction: TapAction = TapAction.OPEN_PLAYER,
    val quickToggles: Boolean = true,
    val controlsPosition: ControlsPosition? = null,
    val controlsAlignment: ControlsAlignment? = null,
    val artSide: ArtSide? = null,
    val updatedAt: Long = 0L,
) {
    fun shows(element: WidgetElement): Boolean = element in layout.elements && element !in hidden

    fun controls(): ControlsPosition = controlsPosition?.takeIf { it in layout.controlPositions } ?: layout.defaultControls

    fun alignment(): ControlsAlignment = controlsAlignment ?: layout.defaultAlignment

    fun art(): ArtSide = artSide?.takeIf { layout.flipsArt } ?: layout.defaultArtSide

    fun displayName(): String = name.ifBlank { layout.title }
}

@Serializable
data class WidgetColorConfig(
    val source: ColorSource = ColorSource.SYSTEM,
    val seed: Long = DEFAULT_SEED,
    val palette: PaletteMode = PaletteMode.TONAL_SPOT,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val container: ContainerTone = ContainerTone.TONAL,
    val backgroundOverride: Long? = null,
    val textOverride: Long? = null,
    val accentOverride: Long? = null,
    val buttonOverride: Long? = null,
) {
    companion object {
        const val DEFAULT_SEED: Long = 0xFF6750A4
    }
}

@Serializable
enum class ColorSource(val label: String, val description: String) {
    SYSTEM("Material You", "Follows your wallpaper colors"),
    ARTWORK("Album art", "Recolors with every song"),
    CUSTOM("Custom", "A color you pick"),
    MONOCHROME("Mono", "Greys only"),
}

@Serializable
enum class PaletteMode(val label: String) {
    TONAL_SPOT("Tonal"),
    VIBRANT("Vibrant"),
    EXPRESSIVE("Expressive"),
    FIDELITY("Fidelity"),
    CONTENT("Content"),
    RAINBOW("Rainbow"),
    FRUIT_SALAD("Fruit salad"),
    NEUTRAL("Neutral"),
}

@Serializable
enum class ThemeChoice(val label: String) {
    SYSTEM("Auto"),
    LIGHT("Light"),
    DARK("Dark"),
}

@Serializable
enum class ContainerTone(val label: String) {
    SURFACE("Surface"),
    TONAL("Tonal"),
    PRIMARY("Primary"),
    TERTIARY("Tertiary"),
    VIVID("Vivid"),
    INVERSE("Inverse"),
}

@Serializable
enum class WidgetBackground(val label: String) {
    SOLID("Solid"),
    ARTWORK_BLUR("Blurred art"),
    ARTWORK("Album art"),
    TINTED_ARTWORK("Tinted art"),
    GRADIENT("Gradient"),
    TRANSPARENT("None"),
}

@Serializable
enum class ArtShape(val label: String) {
    SQUARE("Square"),
    ROUNDED("Rounded"),
    CIRCLE("Circle"),
    PILL("Pill"),
    COOKIE_4("Cookie 4"),
    COOKIE_6("Cookie 6"),
    COOKIE_7("Cookie 7"),
    COOKIE_9("Cookie 9"),
    COOKIE_12("Cookie 12"),
    FLOWER("Flower"),
    CLOVER_4("Clover"),
    CLOVER_8("Clover 8"),
    SUNNY("Sunny"),
    VERY_SUNNY("Very sunny"),
    SOFT_BURST("Soft burst"),
    BURST("Burst"),
    SOFT_BOOM("Soft boom"),
    PUFFY("Puffy"),
    PUFFY_DIAMOND("Puffy diamond"),
    GHOSTISH("Ghost"),
    ARCH("Arch"),
    FAN("Fan"),
    GEM("Gem"),
    PENTAGON("Pentagon"),
    DIAMOND("Diamond"),
    SLANTED("Slanted"),
    OVAL("Oval"),
    BUN("Bun"),
    HEART("Heart"),
    PIXEL_CIRCLE("Pixel"),
    ;

    val isPolygon: Boolean get() = ordinal > PILL.ordinal
}

@Serializable
enum class ButtonShape(val label: String) {
    CIRCLE("Circle"),
    SQUIRCLE("Squircle"),
    ROUNDED("Rounded"),
    SQUARE("Square"),
    COOKIE_6("Cookie"),
    COOKIE_9("Scallop"),
    SUNNY("Sunny"),
    FLOWER("Flower"),
    CLOVER_4("Clover"),
    PUFFY("Puffy"),
    GEM("Gem"),
    ;

    val isPolygon: Boolean get() = ordinal > SQUARE.ordinal
}

@Serializable
enum class ButtonEmphasis(val label: String) {
    FILLED("Filled"),
    TONAL("Tonal"),
    SOFT("Soft"),
    PLAIN("Icon only"),
}

@Serializable
enum class WidgetFont(val label: String, val bundled: Boolean) {
    SYSTEM("Device", false),
    SANS("Sans serif", false),
    SERIF("Serif", false),
    MONO("Monospace", false),
    CONDENSED("Condensed", false),
    @SerialName("GOOGLE_SANS") GOOGLE_SANS_FLEX("Google Sans Flex", true),
    @SerialName("CIRCULAR") FIGTREE("Figtree", true),
    @SerialName("AVENIR") NUNITO_SANS("Nunito Sans", true),
    @SerialName("ONE_UI") INTER("Inter", true),
}

@Serializable
enum class ProgressStyle(val label: String) {
    ROUNDED("Rounded"),
    WAVY("Wavy"),
    THIN("Thin"),
    THICK("Thick"),
}

@Serializable
enum class SpinSpeed(val label: String, val periodMs: Int) {
    SLOW("Slow", 16_000),
    NORMAL("Normal", 8_000),
    FAST("Fast", 4_000),
    TURBO("Turbo", 1_500),
}

@Serializable
enum class ControlsPosition(val label: String) {
    BESIDE("Beside"),
    BOTTOM("Below"),
    TOP("Above"),
}

@Serializable
enum class ControlsAlignment(val label: String) {
    START("Start"),
    CENTER("Center"),
    END("End"),
    SPREAD("Spread"),
}

@Serializable
enum class ArtSide(val label: String) {
    START("Start"),
    END("End"),
}

@Serializable
enum class TapAction(val label: String) {
    OPEN_PLAYER("Open player"),
    OPEN_APP("Open Inami"),
    TOGGLE_PLAYBACK("Play / pause"),
    NEXT("Next song"),
    NOTHING("Nothing"),
}

@Serializable
enum class WidgetElement(val label: String) {
    ARTWORK("Album art"),
    ARTIST("Artist"),
    ALBUM("Album"),
    APP_BADGE("App badge"),
    OUTPUT("Output device"),
    LABEL("Label"),
    PROGRESS("Progress"),
    TIMES("Times"),
    PREVIOUS("Previous"),
    NEXT("Next"),
    SHUFFLE("Shuffle"),
    REPEAT("Repeat"),
    HISTORY("History"),
    LIKE("Like"),
}

fun newStyleId(): String = UUID.randomUUID().toString()
