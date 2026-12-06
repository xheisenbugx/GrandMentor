package io.github.xheisenbugx.grandmentor.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The web design tokens (web/css/app.css `:root` and `[data-theme="light"]`, docs/STYLEGUIDE.md).
 * Names follow the CSS variables so a screen ports by swapping `var(--surface-2)` for
 * `gm.surface2`.
 */
@Immutable
data class GmColors(
    val isDark: Boolean,
    val bg: Color,
    val bgElev: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    val surfaceHover: Color,
    val surfaceSunken: Color,
    val overlay: Color,
    val border: Color,
    val borderStrong: Color,
    val divider: Color,
    val text: Color,
    val textMuted: Color,
    val textSubtle: Color,
    val textInverse: Color,
    val link: Color,
    val primary: Color,
    val primaryHover: Color,
    val primaryShadow: Color,
    val primarySoft: Color,
    val primaryFill: Color,
    val primaryFillEdge: Color,
    val primaryText: Color,
    val dangerFill: Color,
    val danger: Color,
    val dangerShadow: Color,
    val dangerSoft: Color,
    val dangerText: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentText: Color,
    val warning: Color,
    val warningSoft: Color,
    val warningText: Color,
    val gold: Color,
    val focus: Color,
    val cls: ClsColors,
)

/** Move-classification colours (review badges, eval graph dots, move list). */
@Immutable
data class ClsColors(
    val brilliant: Color,
    val great: Color,
    val best: Color,
    val excellent: Color,
    val good: Color,
    val book: Color,
    val inaccuracy: Color,
    val mistake: Color,
    val miss: Color,
    val blunder: Color,
    val forced: Color,
) {
    /** By the API's classification name (`"blunder"`, `"best"`, ...). */
    operator fun get(name: String): Color? = when (name) {
        "brilliant" -> brilliant
        "great" -> great
        "best" -> best
        "excellent" -> excellent
        "good" -> good
        "book" -> book
        "inaccuracy" -> inaccuracy
        "mistake" -> mistake
        "miss" -> miss
        "blunder" -> blunder
        "forced" -> forced
        else -> null
    }
}

/** Theme-independent board, eval-bar and arrow colours. */
object BoardColors {
    val lastMove = Color(0x6BFFFF33) // rgba(255,255,51,.42)
    val selected = Color(0x8CFFFF33) // .55
    val dot = Color(0x29000000) // rgba(0,0,0,.16)
    val hint = Color(0x8C5C8BB0)
    val good = Color(0x9981B64C)
    val bad = Color(0x8CFA412D)
    val check = Color(0xF2FF1E1E)
    val arrowGreen = Color(0xD915781B)
    val arrowRed = Color(0xD9CC2020)
    val arrowBlue = Color(0xD9005CB3)
    val arrowYellow = Color(0xE6E6AA00)
    val evalWhite = Color(0xFFF4F4F2)
    val evalBlack = Color(0xFF3A3936)
}

/** Board themes (web/js/settings.js BOARD_THEMES); coordinates use the opposite square colour. */
enum class BoardTheme(val key: String, val light: Color, val dark: Color, val coordLight: Color, val coordDark: Color) {
    Green("green", Color(0xFFEBECD0), Color(0xFF739552), Color(0xFF739552), Color(0xFFEBECD0)),
    Brown("brown", Color(0xFFF0D9B5), Color(0xFFB58863), Color(0xFFB58863), Color(0xFFF0D9B5)),
    Blue("blue", Color(0xFFDEE3E6), Color(0xFF8CA2AD), Color(0xFF8CA2AD), Color(0xFFDEE3E6)),
    Purple("purple", Color(0xFFEFEAF6), Color(0xFF8877B7), Color(0xFF8877B7), Color(0xFFEFEAF6)),
    Gray("gray", Color(0xFFE2E2E0), Color(0xFF9A9C9E), Color(0xFF8A8C8E), Color(0xFFF0F0EE)),
    // High contrast: near-white vs. a deep slate blue (4.6:1 between squares), bold coordinates.
    Contrast("contrast", Color(0xFFFFFFFF), Color(0xFF56708F), Color(0xFF1D2A3A), Color(0xFFFFFFFF)),
    ;

    companion object {
        fun of(key: String?): BoardTheme = entries.firstOrNull { it.key == key } ?: Green
    }
}

val DarkColors = GmColors(
    isDark = true,
    bg = Color(0xFF141618),
    bgElev = Color(0xFF1B1E21),
    surface = Color(0xFF212529),
    surface2 = Color(0xFF292E33),
    surface3 = Color(0xFF323840),
    surfaceHover = Color(0xFF2B3036),
    surfaceSunken = Color(0xFF181B1E),
    overlay = Color(0xA806080A),
    border = Color(0xFF30363D),
    borderStrong = Color(0xFF434A53),
    divider = Color(0x0FFFFFFF),
    text = Color(0xFFECEEF1),
    textMuted = Color(0xFFA7AEB8),
    textSubtle = Color(0xFF9AA1AB),
    textInverse = Color(0xFF101214),
    link = Color(0xFF9FD16A),
    primary = Color(0xFF81B64C),
    primaryHover = Color(0xFF93C75D),
    primaryShadow = Color(0xFF537A32),
    primarySoft = Color(0x2681B64C),
    primaryFill = Color(0xFF4E8124),
    primaryFillEdge = Color(0xFF33571A),
    primaryText = Color(0xFF9FD16A),
    dangerFill = Color(0xFFD0361F),
    danger = Color(0xFFFA412D),
    dangerShadow = Color(0xFFA8261A),
    dangerSoft = Color(0x24FA412D),
    dangerText = Color(0xFFFF6A58),
    accent = Color(0xFF5C8BB0),
    accentSoft = Color(0x295C8BB0),
    accentText = Color(0xFF8FB8D8),
    warning = Color(0xFFF7C631),
    warningSoft = Color(0x26F7C631),
    warningText = Color(0xFFF7C631),
    gold = Color(0xFFE8B530),
    focus = Color(0xFF9FD16A),
    cls = ClsColors(
        brilliant = Color(0xFF26C2A3),
        great = Color(0xFF6F9FC4),
        best = Color(0xFF81B64C),
        excellent = Color(0xFF96BC4B),
        good = Color(0xFF96AF8B),
        book = Color(0xFFA88865),
        inaccuracy = Color(0xFFF7C631),
        mistake = Color(0xFFFFA459),
        miss = Color(0xFFFF7769),
        blunder = Color(0xFFFF6A58),
        forced = Color(0xFF96AF8B),
    ),
)

val LightColors = DarkColors.copy(
    isDark = false,
    bg = Color(0xFFF3F2EF),
    bgElev = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF4F4F2),
    surface3 = Color(0xFFE9E8E4),
    surfaceHover = Color(0xFFF0EFEB),
    surfaceSunken = Color(0xFFEBEAE6),
    overlay = Color(0x73141618),
    border = Color(0xFFE0DED9),
    borderStrong = Color(0xFFCBC8C1),
    divider = Color(0x0F000000),
    text = Color(0xFF1D2023),
    textMuted = Color(0xFF5B626B),
    textSubtle = Color(0xFF5D636C),
    textInverse = Color(0xFFFFFFFF),
    link = Color(0xFF457A1A),
    primarySoft = Color(0x2E81B64C),
    primaryText = Color(0xFF2F6F12),
    dangerText = Color(0xFFC42B1C),
    accentSoft = Color(0x245C8BB0),
    accentText = Color(0xFF3A6F9A),
    warningText = Color(0xFF7F5A00),
    focus = Color(0xFF2F6F12),
    cls = ClsColors(
        brilliant = Color(0xFF0C7462),
        great = Color(0xFF2F6A9A),
        best = Color(0xFF3F7A1F),
        excellent = Color(0xFF4A7518),
        good = Color(0xFF55705A),
        book = Color(0xFF7A5A3A),
        inaccuracy = Color(0xFF7F6200),
        mistake = Color(0xFFA34F00),
        miss = Color(0xFFB3362B),
        blunder = Color(0xFFC42B1C),
        forced = Color(0xFF55705A),
    ),
)

val LocalGmColors = staticCompositionLocalOf { DarkColors }
