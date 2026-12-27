package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dev.whatsleft.app.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** The Wash style: a wet brush and thinned ink. The look comes from docs/ink-study. */

private fun newsreader(file: Int, weight: Int, style: FontStyle) = Font(
    file,
    FontWeight(weight),
    style,
    // Drawn for small text, so its thin lines stay thick enough to read.
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", 12f)),
)

internal val Newsreader = FontFamily(
    newsreader(R.font.newsreader, 400, FontStyle.Normal),
    newsreader(R.font.newsreader, 700, FontStyle.Normal),
    newsreader(R.font.newsreader_italic, 500, FontStyle.Italic),
)

internal class Inks(
    val paper: Color,
    val ink: Color,
    val danger: Color,
    val tone: Color,
    val lamp: Color,
    val floor: Color,
    val sink: Color,
)

/** Light ink on the dark. */
internal val inks = Inks(
    paper = Look.night,
    ink = Color(0xFFD3D7DE),
    danger = Look.alarm,
    tone = Color(0xFF8B95A6),
    lamp = Color(0xFFC98F35),
    floor = Color(0xFF3A404B),
    sink = Color(0xFF0D0E12),
)

/**
 * A hand that is never quite steady. The same [seed] always shakes the same way, so whatever is drawn again
 * looks the same. Seed it with what is drawn, never with the turn.
 */
internal class Hand(seed: Int) {
    private val random = Random(seed)

    fun share() = random.nextFloat()

    /** Up to [most] to either side. */
    fun off(most: Float) = (random.nextFloat() - 0.5f) * 2 * most

    fun pointIn(area: Rect) = Offset(area.left + share() * area.width, area.top + share() * area.height)

    /** The same line drawn by this hand: points along it, each a little off. */
    fun shake(points: List<Offset>, most: Float, step: Float, closed: Boolean = false): List<Offset> {
        val all = if (closed) points + points.first() else points
        return buildList {
            for (index in 1..all.lastIndex) {
                val pieces = ((all[index] - all[index - 1]).getDistance() / step).roundToInt().coerceAtLeast(1)
                for (piece in (if (index == 1) 0 else 1)..pieces) {
                    add(between(all[index - 1], all[index], piece / pieces.toFloat()) + Offset(off(most), off(most)))
                }
            }
        }
    }
}

internal fun between(from: Offset, to: Offset, share: Float) = from + (to - from) * share

internal fun Offset.unit(): Offset = getDistance().let { if (it == 0f) this else this / it }

internal fun Offset.sideways() = Offset(-y, x)

internal fun Rect.corners() = listOf(topLeft, topRight, bottomRight, bottomLeft)

internal fun ring(center: Offset, radius: Float, points: Int = 16) = List(points) {
    val angle = 2 * PI * it / points
    center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * radius
}

private fun sharp(points: List<Offset>) = Path().apply {
    points.forEachIndexed { index, at -> if (index == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y) }
    close()
}

private fun smooth(points: List<Offset>, closed: Boolean) = Path().apply {
    moveTo(points.first().x, points.first().y)
    for (index in 1 until points.lastIndex) {
        val middle = between(points[index], points[index + 1], 0.5f)
        quadraticTo(points[index].x, points[index].y, middle.x, middle.y)
    }
    lineTo(points.last().x, points.last().y)
    if (closed) close()
}

internal fun DrawScope.shape(points: List<Offset>, color: Color, alpha: Float = 1f) = drawPath(sharp(points), color, alpha)

/** One brush stroke as a filled shape. [width] gives the full width at each point. */
internal fun DrawScope.stroke(points: List<Offset>, color: Color, alpha: Float = 1f, width: (Int) -> Pair<Float, Float>) {
    val left = mutableListOf<Offset>()
    val right = mutableListOf<Offset>()
    points.forEachIndexed { index, at ->
        val along = (points[minOf(index + 1, points.lastIndex)] - points[maxOf(index - 1, 0)]).unit().sideways()
        val (one, other) = width(index)
        left += at + along * (one / 2)
        right += at - along * (other / 2)
    }
    shape(left + right.asReversed(), color, alpha)
}

/** A stroke that swells and thins out. [ends] is how much of the width is left at both ends. */
internal fun DrawScope.brush(
    hand: Hand,
    points: List<Offset>,
    width: Float,
    color: Color,
    alpha: Float = 1f,
    rough: Float = 0.3f,
    ends: Float = 0.6f,
    step: Float = 7 * density,
) {
    val line = hand.shake(points, width * 0.1f, step)
    stroke(line, color, alpha) { index ->
        val along = index / line.lastIndex.coerceAtLeast(1).toFloat()
        val now = width * (ends + (1 - ends) * minOf(1f, minOf(along, 1 - along) * 6))
        now * (1 + hand.off(rough)) to now * (1 + hand.off(rough))
    }
}

/** Layers with loose edges, as ink that soaked in. */
internal fun DrawScope.blot(hand: Hand, area: List<Offset>, color: Color, alpha: Float, grow: Float = 0f) {
    val dp = density
    val center = area.reduce(Offset::plus) / area.size.toFloat()
    for (layer in 0..2) {
        val spread = area.map { it + (it - center).unit() * (grow * (layer - 1)) }
        drawPath(smooth(hand.shake(spread, (1.2f + layer * 0.8f) * dp, 11 * dp, closed = true), closed = true), color, alpha / 3)
    }
    drawPath(smooth(hand.shake(area, 1.2f * dp, 11 * dp, closed = true), closed = true), color, alpha * 0.8f, Stroke(dp))
}

/** Ink that ran together, dark in the middle. */
internal fun DrawScope.pool(center: Offset, radius: Float, color: Color, alpha: Float) =
    drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, radius), radius, center, alpha)

internal fun DrawScope.inside(area: Rect, draw: DrawScope.() -> Unit) =
    clipRect(area.left, area.top, area.right, area.bottom, block = draw)

internal fun DrawScope.dashes(from: Offset, to: Offset, width: Float, color: Color, on: Float, off: Float) {
    val whole = (to - from).getDistance()
    val along = (to - from).unit()
    var at = 0f
    while (at < whole) {
        drawLine(color, from + along * at, from + along * minOf(at + on, whole), width, StrokeCap.Butt)
        at += on + off
    }
}

internal val haloStroke: (Float) -> Stroke = { Stroke(it, join = StrokeJoin.Round) }
