package dev.whatsleft.app.raid

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.Dp

/** The side of the square that every icon is drawn in. */
private const val BOX = 24f

/** A small drawing in ink, as lines of SVG. [filled] ones are a blot, and the rest are drawn with a pen. */
internal class Icon(private val lines: String, private val filled: Boolean = false, private val width: Float = 1.7f) {
    fun path(): Path = addPathNodes(lines).toPath()

    fun DrawScope.draw(path: Path, color: Color) = scale(size.minDimension / BOX, Offset.Zero) {
        drawPath(path, color, style = if (filled) Fill else Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Says nothing to a screen reader, so there are always words next to it or on what holds it. */
@Composable
internal fun Picture(icon: Icon, size: Dp, color: Color, modifier: Modifier = Modifier) {
    Spacer(
        modifier.size(size).drawWithCache {
            val path = icon.path()
            onDrawBehind { with(icon) { draw(path, color) } }
        },
    )
}

/** Small signs beside a number. Everything larger is painted, see [Art]. */
internal object Icons {
    val heart = Icon("M12 21C2 13 3 4 8 4c3 0 4 3 4 3s1-3 4-3c5 0 6 9-4 17z", filled = true)
    val bolt = Icon("M14 2L4 14h7l-2 8 11-13h-7z", filled = true)
    val sound = Icon("M3 9v6h4l5 4V5L7 9zM16 9c1.5 2 1.5 4 0 6M19 6c3 4 3 8 0 12", width = 2f)
    val hush = Icon("M4 9v6h4l5 4V5L8 9zM17 10l4 4M21 10l-4 4", width = 2f)
    val sun = Icon("M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8M12 2v2M12 20v2M2 12h2M20 12h2M5 5l1.5 1.5M17.5 17.5 19 19M19 5l-1.5 1.5M6.5 17.5 5 19", width = 2f)
    val bed = Icon("M3 18V7M3 14h18v4M21 14v-2a3 3 0 0 0-3-3h-7v5M8.5 11.5a1.5 1.5 0 1 0-3 0 1.5 1.5 0 0 0 3 0")
    val book = Icon("M5 5a2 2 0 0 1 2-2h12v18H7a2 2 0 0 1-2-2zM5 18a2 2 0 0 1 2-2h12M9 7h6")
    val fire = Icon("M12 21a6 6 0 0 0 6-6c0-4-4-6-4-11-4 2-4 5-4 7-1-1-1.5-2-1.5-3C6.5 10 6 12.5 6 15a6 6 0 0 0 6 6z")
    val mallet = Icon("M4 20 13 11M9 6l5-3 6 6-3 3-2-2-2 1-3-3z")
    val plant = Icon("M12 21v-9M12 12c0-4-3-6-7-6 0 4 3 6 7 6zM12 15c0-3 2-5 7-5 0 4-3 5-7 5M7 21h10")
    val scrap = Icon("M4 8l8-4 8 4v8l-8 4-8-4zM4 8l8 4 8-4M12 12v8", width = 2f)
    val fence = Icon("M4 21V7l2.5-3L9 7v14zM15 21V7l2.5-3L20 7v14zM9 10h6M9 16h6")
    val out = Icon("M13 4h6v16h-6M4 12h11M11 8l4 4-4 4")
    /** All of it, and only the middle. */
    val far = Icon("M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5", width = 2f)
    val close = Icon("M6 6l12 12M18 6L6 18", width = 2.4f)
    val before = Icon("M15 5l-7 7 7 7", width = 2.6f)
    val after = Icon("M9 5l7 7-7 7", width = 2.6f)
    val near = Icon("M9 4v5H4M20 9h-5V4M15 20v-5h5M4 15h5v5", width = 2f)
}
