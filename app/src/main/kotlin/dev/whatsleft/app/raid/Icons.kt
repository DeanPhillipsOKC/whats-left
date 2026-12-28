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
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.graphics.vector.addPathNodes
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
    /** A strike that can't miss. */
    val target = Icon("M12 4a8 8 0 1 0 0.01 0zM12 9a3 3 0 1 0 0.01 0zM12 1v5M12 18v5M1 12h5M18 12h5", width = 2f)
}
