package io.github.xheisenbugx.grandmentor.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.R

/** Inter (variable, latin + latin-ext subset); one file, each weight is a variation instance. */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val Inter = FontFamily(
    listOf(400, 500, 600, 700, 800).map { w ->
        Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

/** The web type scale: 12 / 13 / 15 (base) / 17 / 20 / 26 / 34 / 44. */
object FontSize {
    val xs = 12.sp
    val sm = 13.sp
    val md = 15.sp
    val lg = 17.sp
    val xl = 20.sp
    val x2l = 26.sp
    val x3l = 34.sp
    val x4l = 44.sp
}

private fun style(size: Int, weight: Int, lineHeight: Double, tracking: Double = 0.0) = TextStyle(
    fontFamily = Inter,
    fontSize = size.sp,
    fontWeight = FontWeight(weight),
    // Relative, so a Text that only changes fontSize keeps the same proportions.
    lineHeight = lineHeight.em,
    letterSpacing = tracking.em,
)

/** Material roles mapped onto the web scale (h1 34/700, h2 26, h3 20, h4 17, body 15/1.5). */
val GmTypography = Typography(
    displayLarge = style(44, 800, 1.2, -0.02),
    displayMedium = style(34, 700, 1.2, -0.02),
    displaySmall = style(26, 700, 1.2, -0.01),
    headlineLarge = style(34, 700, 1.2, -0.02),
    headlineMedium = style(26, 700, 1.2, -0.01),
    headlineSmall = style(20, 700, 1.2, -0.01),
    titleLarge = style(20, 700, 1.2, -0.01),
    titleMedium = style(17, 600, 1.3, -0.01),
    titleSmall = style(15, 600, 1.4),
    bodyLarge = style(17, 400, 1.5),
    bodyMedium = style(15, 400, 1.5),
    bodySmall = style(13, 400, 1.5),
    labelLarge = style(15, 600, 1.2),
    labelMedium = style(13, 600, 1.2),
    labelSmall = style(12, 500, 1.2),
)
