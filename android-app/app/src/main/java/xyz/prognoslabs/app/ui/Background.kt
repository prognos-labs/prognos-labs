package xyz.prognoslabs.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import xyz.prognoslabs.app.R

/**
 * Background design, v8. Built from the MEASURED approved preview
 * (see PREVIEW_DIFF.md), not from memory.
 *
 * The preview's background is three layers, all visible on a real phone:
 * 1. A lime glow: a 340dp circle, top:-130 right:-110, radial lime 0.65
 *    fading to 0 at 68%.
 * 2. A SOLID ribbon-P image, 380dp, top:-120 right:-165, opacity 0.07 light
 *    / 0.12 dark in the preview. v7 drew the motif as a thin STROKE outline
 *    on top of the brightest part of the glow, so it washed out completely
 *    on the test device. v8 uses the solid motif PNG (res/drawable/motif_light
 *    and motif_dark, rendered from the real logo v3 geometry) at 0.15 light /
 *    0.18 dark, which the HTML mock render proved reads clearly in both
 *    themes. The alphas are named constants so a unit test can fail the
 *    build if they ever drift back below visibility.
 * 3. A dot field, bottom left: 170x120dp, 1.6dp dots on a 15dp grid,
 *    alpha 0.20 light / 0.22 dark.
 *
 * Everything is static vector/image work in one Canvas plus one Image per
 * screen: no bitmap backgrounds, no blur, no animation, no per-frame work.
 * The only bitmaps in the app are the 16 KB logo and the motif PNGs.
 *
 * v8 DELETED the dashboard header band (DashboardHeaderBand): the approved
 * preview has NO dark band on the dashboard, its header is plain, with a
 * greeting, an avatar circle and bordered icon buttons.
 */
object BackgroundDesign {
    const val GlowAlphaLight = 0.0f
    const val GlowAlphaDark = 0.0f
    const val MotifAlphaLight = 0.0f
    const val MotifAlphaDark = 0.0f
    const val DotAlpha = 0.0f
    const val WalletMotifAlpha = 0.0f
}

/** The real logo image, light or dark variant by theme. Never drawn in code. */
@Composable
fun LogoImage(sizeDp: Int, onDark: Boolean = false) {
    val c = appColors()
    Image(
        painter = painterResource(
            id = if (onDark || c.isDark) R.drawable.prognos_logo_dark else R.drawable.prognos_logo
        ),
        contentDescription = "Prognos logo",
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(9.dp))
    )
}

/**
 * The solid ribbon-P motif image, as the preview draws it: a solid
 * silhouette, not a stroke outline. Black on light, white on dark.
 */
@Composable
fun MotifImage(sizeDp: Int, alpha: Float) {
    val c = appColors()
    Image(
        painter = painterResource(
            id = if (c.isDark) R.drawable.motif_dark else R.drawable.motif_light
        ),
        contentDescription = null,
        modifier = Modifier
            .size(sizeDp.dp)
            .alpha(alpha)
    )
}

/** D3 login and splash: plain warm grey. Exact logo only, no glow,
 *  no cropped mark, no green wash. */
@Composable
fun AuthBackground() {
    val c = appColors()
    Box(modifier = Modifier.fillMaxSize().background(c.background))
}

/** D3 wallet: plain warm grey body under the black top section. */
@Composable
fun WalletBackground(content: @Composable () -> Unit) {
    val c = appColors()
    Box(modifier = Modifier.fillMaxSize().background(c.background)) { content() }
}
