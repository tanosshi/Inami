package com.tanos.inami.designsystem

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.tanos.inami.model.AppFont
import com.tanos.inami.model.CustomFont
import java.io.File

/** The user's imported or system font, read by [appFontFamily] for [AppFont.CUSTOM]. */
val LocalCustomFont = staticCompositionLocalOf<CustomFont?> { null }

private val googleSansFlexFamily = FontFamily(
    Font(R.font.google_sans_flex_regular, FontWeight.Normal),
    Font(R.font.google_sans_flex_medium, FontWeight.Medium),
    Font(R.font.google_sans_flex_semibold, FontWeight.SemiBold),
    Font(R.font.google_sans_flex_bold, FontWeight.Bold),
)

private val figtreeFamily = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
)

private val nunitoSansFamily = FontFamily(
    Font(R.font.nunito_sans_regular, FontWeight.Normal),
    Font(R.font.nunito_sans_medium, FontWeight.Medium),
    Font(R.font.nunito_sans_semibold, FontWeight.SemiBold),
    Font(R.font.nunito_sans_bold, FontWeight.Bold),
)

private val interFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private val robotoFamily = FontFamily(
    Font(R.font.roboto_regular, FontWeight.Normal),
    Font(R.font.roboto_medium, FontWeight.Medium),
    // No 600 face is bundled; without this SemiBold resolves to Bold and matches emphasized text.
    Font(R.font.roboto_medium, FontWeight.SemiBold),
    Font(R.font.roboto_bold, FontWeight.Bold),
)

private fun bundledFamily(font: AppFont): FontFamily = when (font) {
    AppFont.SYSTEM -> FontFamily.Default
    AppFont.DEFAULT_SANS -> FontFamily.SansSerif
    AppFont.GOOGLE_SANS_FLEX -> googleSansFlexFamily
    AppFont.FIGTREE -> figtreeFamily
    AppFont.NUNITO_SANS -> nunitoSansFamily
    AppFont.INTER -> interFamily
    AppFont.ROBOTO, AppFont.AUTO, AppFont.CUSTOM -> robotoFamily
}

@Composable
fun appFontFamily(font: AppFont): FontFamily {
    if (font != AppFont.CUSTOM) return bundledFamily(font)
    val custom = LocalCustomFont.current ?: return robotoFamily
    return remember(custom) { customFontFamily(custom) } ?: robotoFamily
}

private val variableWeights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)

/** Null when every file is gone, e.g. an OS update removed a system font. */
fun customFontFamily(font: CustomFont): FontFamily? {
    val fonts = font.faces.filter { File(it.path).exists() }.flatMap { face ->
        val file = File(face.path)
        val style = if (face.italic) FontStyle.Italic else FontStyle.Normal
        if (face.variable) {
            variableWeights.map { weight ->
                Font(file, weight, style, FontVariation.Settings(FontVariation.weight(weight.weight)))
            }
        } else {
            listOf(Font(file, FontWeight(face.weight.coerceIn(1, 1000)), style))
        }
    }
    return if (fonts.isEmpty()) null else FontFamily(fonts)
}

@Composable
fun inamiTypography(
    base: Typography,
    font: AppFont,
): Typography {
    val family = appFontFamily(font)
    return remember(base, family) { base.withFontFamily(family) }
}

private fun Typography.withFontFamily(family: FontFamily): Typography {
    fun TextStyle.withFamily() = copy(fontFamily = family)
    return copy(
        displayLarge = displayLarge.withFamily(),
        displayMedium = displayMedium.withFamily(),
        displaySmall = displaySmall.withFamily(),
        headlineLarge = headlineLarge.withFamily(),
        headlineMedium = headlineMedium.withFamily(),
        headlineSmall = headlineSmall.withFamily(),
        titleLarge = titleLarge.withFamily(),
        titleMedium = titleMedium.withFamily(),
        titleSmall = titleSmall.withFamily(),
        bodyLarge = bodyLarge.withFamily(),
        bodyMedium = bodyMedium.withFamily(),
        bodySmall = bodySmall.withFamily(),
        labelLarge = labelLarge.withFamily(),
        labelMedium = labelMedium.withFamily(),
        labelSmall = labelSmall.withFamily(),
        displayLargeEmphasized = displayLargeEmphasized.withFamily(),
        displayMediumEmphasized = displayMediumEmphasized.withFamily(),
        displaySmallEmphasized = displaySmallEmphasized.withFamily(),
        headlineLargeEmphasized = headlineLargeEmphasized.withFamily(),
        headlineMediumEmphasized = headlineMediumEmphasized.withFamily(),
        headlineSmallEmphasized = headlineSmallEmphasized.withFamily(),
        titleLargeEmphasized = titleLargeEmphasized.withFamily(),
        titleMediumEmphasized = titleMediumEmphasized.withFamily(),
        titleSmallEmphasized = titleSmallEmphasized.withFamily(),
        bodyLargeEmphasized = bodyLargeEmphasized.withFamily(),
        bodyMediumEmphasized = bodyMediumEmphasized.withFamily(),
        bodySmallEmphasized = bodySmallEmphasized.withFamily(),
        labelLargeEmphasized = labelLargeEmphasized.withFamily(),
        labelMediumEmphasized = labelMediumEmphasized.withFamily(),
        labelSmallEmphasized = labelSmallEmphasized.withFamily(),
    )
}
