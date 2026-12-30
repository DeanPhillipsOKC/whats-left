package dev.whatsleft.app.people

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.roundToInt

/** Part of a drawing, to put behind or in front of other parts. */
internal typealias Part = Pen.() -> Unit

internal operator fun Part?.plus(other: Part): Part = { this@plus?.invoke(this); other() }

/** Draws shapes that are written down as in an SVG file: with a dark edge that is [line] wide, unless they say otherwise. */
internal class Pen(private val scope: DrawScope, private val line: Float) {
    /** The same, with edges of another width. */
    fun with(line: Float) = Pen(scope, line)

    fun shape(path: String, fill: Color, line: Float = this.line, alpha: Float = 1f, holes: Boolean = false, edge: Color = INK) = shape(pathOf(path, holes), fill, line, alpha, edge)

    fun shape(path: Path, fill: Color, line: Float = this.line, alpha: Float = 1f, edge: Color = INK) {
        scope.drawPath(path, fill, alpha)
        if (line > 0f) scope.drawPath(path, edge, alpha, round(line))
    }

    /** A color without an edge. */
    fun tint(path: String, color: Color, alpha: Float, holes: Boolean = false) = shape(path, color, line = 0f, alpha, holes)

    fun line(path: String, color: Color, width: Float, alpha: Float = 1f) = scope.drawPath(pathOf(path), color, alpha, round(width))

    /** An arm, or a leg: a thick line with an edge around it. */
    fun limb(path: String, color: Color, width: Float, edge: Float = 3.6f) {
        line(path, INK, width + edge)
        line(path, color, width)
    }

    fun oval(x: Float, y: Float, wide: Float, high: Float, fill: Color, line: Float = this.line, alpha: Float = 1f) {
        val (from, size) = Offset(x - wide, y - high) to Size(2 * wide, 2 * high)
        scope.drawOval(fill, from, size, alpha)
        if (line > 0f) scope.drawOval(INK, from, size, alpha, round(line))
    }

    /** Moved to the right and down, and as wide as it says. */
    fun moved(x: Float, y: Float = 0f, wide: Float = 1f, high: Float = 1f, draw: Part) = scope.withTransform({
        translate(x, y)
        scale(wide, high, Offset.Zero)
    }) { draw() }

    fun turned(degrees: Float, x: Float, y: Float, draw: Part) = scope.withTransform({ rotate(degrees, Offset(x, y)) }) { draw() }

    /** Only what is inside of it shows. */
    fun inside(path: Path, draw: Part) = scope.clipPath(path) { draw() }

    private fun round(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
}

internal val INK = rgb(0x17181D)

internal fun rgb(hex: Int) = Color(0xFF000000 or hex.toLong())

internal fun pathOf(path: String, holes: Boolean = false): Path =
    PathParser().parsePathString(path).toPath().apply { if (holes) fillType = PathFillType.EvenOdd }

internal fun ovalPath(x: Float, y: Float, wide: Float, high: Float) = Path().apply { addOval(Rect(x - wide, y - high, x + wide, y + high), Path.Direction.CounterClockwise) }

/** Both in one. They have to go around the same way, or there is a hole where they overlap. */
internal infix fun Path.and(other: Path) = Path().also {
    it.addPath(this)
    it.addPath(other)
}

/** Darker below 1, and lighter above it. */
internal fun Color.shaded(by: Float) = Color(
    (red * 255 * by).roundToInt().coerceIn(0, 255),
    (green * 255 * by).roundToInt().coerceIn(0, 255),
    (blue * 255 * by).roundToInt().coerceIn(0, 255),
)
