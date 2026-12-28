package xyz.prognoslabs.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * Price chart for the market detail screen. Real points only, with the
 * dashed grey win line when the window has started. Never a made-up
 * shape. Height 150dp.
 *
 * v1.1.78: x follows point time, not point order, so a live tick a
 * few seconds after the last minute point sits near the right edge
 * where it happened. One point draws one dot, never a blank chart.
 * The price line and dot are green at or above the win line and red
 * below it. The win line is dashed grey, so the two lines can never
 * be confused.
 */

/**
 * Only the chart points a chart can safely draw: each point is a
 * [time, price] pair with finite values. One malformed point from the
 * server used to crash the whole market detail screen, because the
 * chart read point[1] with no check. Points that fail the check are
 * dropped, never drawn, never crashed on.
 */
fun validChartPoints(points: List<List<Double>>): List<List<Double>> =
    points.filter { it.size >= 2 && it[0].isFinite() && it[1].isFinite() }

/**
 * Where a point sits across the chart, 0 at the first point time
 * and 1 at the last. One point, or points at one time, sit in the
 * middle. Pure, so the time rule is unit tested.
 */
fun chartXFraction(time: Double, firstTime: Double, lastTime: Double): Float {
    if (!time.isFinite() || !firstTime.isFinite() || !lastTime.isFinite()) return 0.5f
    if (lastTime <= firstTime) return 0.5f
    return ((time - firstTime) / (lastTime - firstTime)).toFloat().coerceIn(0f, 1f)
}

/** True when the last price is at or above the win line. Null
 *  when there is no line or no price, so no colour is guessed. */
fun priceAboveWinLine(lastPrice: Double?, line: Double?): Boolean? {
    if (lastPrice == null || line == null) return null
    if (!lastPrice.isFinite() || !line.isFinite()) return null
    return lastPrice >= line
}

@Composable
fun PriceChart(
    points: List<List<Double>>,
    line: Double?,
    modifier: Modifier = Modifier
) {
    val valid = validChartPoints(points).sortedBy { it[0] }
    val ink = appColors().ink
    val grey = appColors().grey
    val greyFill = appColors().grey2
    val green = LiveGreen
    val red = Color(0xFFC62828)
    Canvas(modifier = modifier.fillMaxWidth().height(150.dp)) {
        if (valid.isEmpty()) return@Canvas
        val values = valid.map { it[1] }
        var minV = values.minOrNull() ?: return@Canvas
        var maxV = values.maxOrNull() ?: return@Canvas
        if (line != null && line.isFinite()) {
            minV = minOf(minV, line)
            maxV = maxOf(maxV, line)
        }
        if (maxV - minV < 0.0001) {
            maxV = minV + 1.0
        }
        val pad = (maxV - minV) * 0.08
        minV -= pad
        maxV += pad
        val w = size.width
        val h = size.height
        val firstTime = valid.first()[0]
        val lastTime = valid.last()[0]
        fun x(i: Int): Float = w * chartXFraction(valid[i][0], firstTime, lastTime)
        fun y(v: Double): Float = (h - ((v - minV) / (maxV - minV) * h).toFloat())

        val above = priceAboveWinLine(values.lastOrNull(), line)
        val priceColor = when (above) {
            true -> green
            false -> red
            null -> ink
        }

        // Soft fill under the price line, in the price colour.
        if (valid.size >= 2) {
            val fillPath = Path().apply {
                moveTo(x(0), y(values[0]))
                for (i in values.indices) lineTo(x(i), y(values[i]))
                lineTo(x(values.size - 1), h)
                lineTo(x(0), h)
                close()
            }
            val fillColor = when (above) {
                true -> green.copy(alpha = 0.12f)
                false -> red.copy(alpha = 0.12f)
                null -> greyFill.copy(alpha = 0.12f)
            }
            drawPath(fillPath, fillColor)
        }

        // Dashed grey win line.
        if (line != null && line.isFinite()) {
            val ly = y(line)
            var dx = 0f
            while (dx < w) {
                drawLine(
                    color = grey,
                    start = Offset(dx, ly),
                    end = Offset(minOf(dx + 10f, w), ly),
                    strokeWidth = 2f
                )
                dx += 18f
            }
        }

        // Price line, then the last point as a dot. One point
        // draws the dot alone, so the first minute is not blank.
        if (valid.size >= 2) {
            val path = Path().apply {
                moveTo(x(0), y(values[0]))
                for (i in values.indices) lineTo(x(i), y(values[i]))
            }
            drawPath(path, priceColor, style = Stroke(width = 3f))
        }
        val dotCenter = Offset(x(values.size - 1), y(values.last()))
        drawCircle(priceColor, radius = 8f, center = dotCenter)
        drawCircle(Color.White, radius = 3.5f, center = dotCenter)
    }
}
