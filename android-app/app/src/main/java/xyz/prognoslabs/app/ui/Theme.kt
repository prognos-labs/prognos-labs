package xyz.prognoslabs.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import xyz.prognoslabs.app.R

val Lime = Color(0xFFC8F542)
val BidGreen = Color(0xFF111111) // D3: Up is neutral ink, never green
val AskRed = Color(0xFFD92D20)
/** v1.1.74: Live is green, never the red ask colour. */
val LiveGreen = Color(0xFF067647)
val StarGold = Color(0xFF6B6B6B)

/**
 * The app's own typefaces, bundled in res/font (Archivo + IBM Plex Mono,
 * OFL licensed, static instances per weight). v6 did not bundle a font,
 * so the app inherited whatever font the phone had set: on the test device
 * that was a handwriting font, and the whole app rendered in it. Every
 * text element in the app uses one of these two families, so the app
 * looks identical on any phone. Nothing here falls back to the system
 * font: do not use the platform default or monospace families anywhere
 * in shipped code; use PrognosFontFamily / PrognosMonoFamily.
 */
val PrognosFontFamily = FontFamily(
    Font(R.font.archivo_regular, FontWeight.Normal),
    Font(R.font.archivo_medium, FontWeight.Medium),
    Font(R.font.archivo_semibold, FontWeight.SemiBold),
    Font(R.font.archivo_bold, FontWeight.Bold),
    Font(R.font.archivo_extrabold, FontWeight.ExtraBold)
)

/** Mono family for prices, labels and countdowns. Mono digits are equal
 *  width, so a changing price never shifts the layout. */
val PrognosMonoFamily = FontFamily(
    Font(R.font.plexmono_regular, FontWeight.Normal),
    Font(R.font.plexmono_medium, FontWeight.Medium),
    Font(R.font.plexmono_semibold, FontWeight.SemiBold),
    Font(R.font.plexmono_bold, FontWeight.Bold)
)

/** One type scale, all in the bundled Archivo family. MaterialTheme's
 *  default font family is set here, so any Text that does not name a
 *  family still renders in Archivo. Internal so the unit tests can
 *  assert the theme really uses the bundled family. */
internal val PrognosTypography = Typography(
    displayLarge = TextStyle(fontFamily = PrognosFontFamily),
    displayMedium = TextStyle(fontFamily = PrognosFontFamily),
    displaySmall = TextStyle(fontFamily = PrognosFontFamily),
    headlineLarge = TextStyle(fontFamily = PrognosFontFamily),
    headlineMedium = TextStyle(fontFamily = PrognosFontFamily),
    headlineSmall = TextStyle(fontFamily = PrognosFontFamily),
    titleLarge = TextStyle(fontFamily = PrognosFontFamily),
    titleMedium = TextStyle(fontFamily = PrognosFontFamily),
    titleSmall = TextStyle(fontFamily = PrognosFontFamily),
    bodyLarge = TextStyle(fontFamily = PrognosFontFamily),
    bodyMedium = TextStyle(fontFamily = PrognosFontFamily),
    bodySmall = TextStyle(fontFamily = PrognosFontFamily),
    labelLarge = TextStyle(fontFamily = PrognosFontFamily),
    labelMedium = TextStyle(fontFamily = PrognosFontFamily),
    labelSmall = TextStyle(fontFamily = PrognosFontFamily)
)

data class AppColors(
    val background: Color,
    val surface: Color,
    val surface2: Color,
    val ink: Color,
    val grey: Color,
    val grey2: Color,
    val border: Color,
    val primary: Color,
    val onPrimary: Color,
    /** Up/gain text colour, readable on this theme's surfaces. */
    val bid: Color,
    /** Down/loss and error text colour, readable on this theme's surfaces. */
    val ask: Color,
    /** Change-pill background for gains. */
    val bidTint: Color,
    /** Change-pill background for losses. */
    val askTint: Color,
    /** Auth field placeholder colour. */
    val placeholder: Color,
    /** D3 selected state: charcoal. Lime is Place, Buy Up and tiny dots only. */
    val accent: Color = Color(0xFF111111),
    val onAccent: Color = Color(0xFFFFFFFF),
    val accentText: Color = Color(0xFF111111),
    /** D3 Dark Header Pro black top section, same in both themes. */
    val headerBg: Color = Color(0xFF101010),
    val onHeader: Color = Color(0xFFFFFFFF),
    val headerGrey: Color = Color(0xFFAAAAAA),
    /** Live label colour: readable green on light, lime on dark. */
    val live: Color = LiveGreen,
    val isDark: Boolean = false
)

// v1.1.49: grey and grey2 retuned to pass WCAG AA on light surfaces
// (grey 5.98:1 on white, grey2 4.83:1). The old grey2 (#9CA3AF,
// 2.54:1) made inactive tabs and field hints unreadable.
// v1.1.71 D3 Dark Header Pro (Daniel pick 2026-12-27): black top
// section with balance and money actions in white on home and
// wallet, black title band on detail and slip, warm grey body,
// white cards, radius 12, 52dp rows. No green interior. Lime only
// on Place, Buy Up, mic ring, status dot, active nav dot and the
// 3dp selected bar.
private val LightAppColors = AppColors(
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF2F2F2),
    ink = Color(0xFF111111),
    grey = Color(0xFF555555),
    grey2 = Color(0xFF6B6B6B),
    border = Color(0xFFD6D6D6),
    primary = Color(0xFF111111),
    onPrimary = Color(0xFFFFFFFF),
    bid = Color(0xFF111111),
    ask = Color(0xFFD92D20),
    bidTint = Color(0xFFF2F2F2),
    askTint = Color(0xFFFDECEA),
    placeholder = Color(0xFF6B6B6B)
)

// v1.1.49: dark grey2 lifted to 5.90:1 on surface, and bid/ask get
// dark variants (9.10:1 and 7.50:1) so order-book prices and error
// text stay readable on near-black. Pill tints go dark with them.
// v1.1.68 (Daniel 2026-12-24): dark was the worst. Olive ground
// dropped for neutral charcoal, lime only for action and active.
private val DarkAppColors = AppColors(
    background = Color(0xFF000000),
    surface = Color(0xFF111111),
    surface2 = Color(0xFF1A1A1A),
    ink = Color(0xFFFFFFFF),
    grey = Color(0xFFBBBBBB),
    grey2 = Color(0xFFAAAAAA),
    border = Color(0xFF2A2A2A),
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    bid = Color(0xFFFFFFFF),
    ask = Color(0xFFF08A8A),
    bidTint = Color(0xFF1A1A1A),
    askTint = Color(0xFF2A1414),
    placeholder = Color(0xFFAAAAAA),
    live = Lime,
    accent = Color(0xFFFFFFFF),
    onAccent = Color(0xFF000000),
    accentText = Color(0xFFFFFFFF),
    isDark = true
)

val LocalAppColors = compositionLocalOf { LightAppColors }

@Composable
fun appColors(): AppColors = LocalAppColors.current

private val LightScheme = lightColorScheme(
    primary = Color(0xFF111111),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF111111),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF111111),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFF555555),
    error = AskRed
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    secondary = Color(0xFFFFFFFF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF111111),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFFBBBBBB),
    error = Color(0xFFF08A8A)
)

@Composable
fun PrognosTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkAppColors else LightAppColors
    CompositionLocalProvider(LocalAppColors provides colors) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = PrognosTypography,
            content = content
        )
    }
}

fun sectorColor(code: String?): Color {
    return when (code) {
        "BTC" -> Color(0xFFB08A00)
        "ETH" -> Color(0xFF5E548E)
        "XRP" -> Color(0xFF2F6690)
        "SOL" -> Color(0xFF555555)
        "DOGE" -> Color(0xFFA9713F)
        "BNB" -> Color(0xFF6B6B6B)
        "HYPE" -> Color(0xFF9C5B7A)
        "ZEC" -> Color(0xFF5F7A8A)
        else -> Color(0xFF6B7280)
    }
}
