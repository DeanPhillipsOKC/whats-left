package dev.whatsleft.app.people

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil

/** One drawing, without the empty edges. [corner] is where it goes in the whole of it. */
internal class Print(val picture: ImageBitmap, val corner: Offset)

/** Somebody's pictures. Each is drawn once, when it is first needed, and kept. When there are too many, the one that nobody asked for the longest goes. */
internal class Gallery {
    private data class Key(val figure: Figure, val stance: Stance, val high: Int)

    private val kept = object : LinkedHashMap<Key, Print>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Key, Print>) = size > MOST
    }

    val size: Int get() = kept.size

    /** [high] is how many pixels somebody is from head to foot. */
    fun picture(figure: Figure, stance: Stance, high: Int): Print = kept.getOrPut(Key(figure, stance, high)) {
        val unit = high / TALL
        val picture = ImageBitmap(ceil(WIDE * unit).toInt(), ceil(HIGH * unit).toInt())
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture), Size(picture.width.toFloat(), picture.height.toFloat())) {
            withTransform({
                scale(unit, unit, Offset.Zero)
                translate(LEFT, ABOVE)
            }) { Body(Pen(this, 2f), figure, stance).draw() }
        }
        picture.trimmed()
    }

    /** Most of it is empty, and drawing nothing takes just as long as drawing something. */
    private fun ImageBitmap.trimmed(): Print {
        val pixels = IntArray(width * height).also { asAndroidBitmap().getPixels(it, 0, width, 0, 0, width, height) }
        val rows = (0 until height).filter { y -> (0 until width).any { x -> pixels[y * width + x] != 0 } }
        val columns = (0 until width).filter { x -> rows.any { y -> pixels[y * width + x] != 0 } }
        val (left, top) = columns.first() to rows.first()
        val cut = Bitmap.createBitmap(asAndroidBitmap(), left, top, columns.last() - left + 1, rows.last() - top + 1)
        return Print(cut.asImageBitmap(), Offset(left.toFloat(), top.toFloat()))
    }

    companion object {
        /** From head to foot in the drawing, and the room around it for what somebody holds. */
        const val TALL = 142f
        const val LEFT = 25f
        const val ABOVE = 22f
        const val WIDE = 150f
        const val HIGH = 172f
        const val MOST = 160
    }
}

/**
 * Somebody who stands at [feet], [high] pixels tall, and looks toward [angle]. [lies] goes from 0 to 1 while they fall over. Whoever [lies] is
 * on their back, with the feet where they stood.
 */
internal fun DrawScope.person(gallery: Gallery, figure: Figure, feet: Offset, high: Float, angle: Float, step: Int = 0, busy: Boolean = false, lies: Float = 0f, alpha: Float = 1f, low: Float = 0f) {
    if (alpha <= 0f) return
    val (facing, left) = if (lies > 0f) Facing.TOWARD to false else facing(angle)
    val print = gallery.picture(figure, Stance(facing, step, busy), ceil(high).toInt())
    val unit = high / Gallery.TALL
    // The shadow falls the same way whichever way they face.
    drawOval(Color(0xFF08080C), feet + Offset(-0.22f, -0.12f) * high, Size(0.5f, 0.2f) * high, alpha = 0.42f * alpha * (1 - lies))
    withTransform({
        translate(feet.x, feet.y)
        if (lies > 0f) {
            // Flat on the floor, and in the middle of where they stood.
            translate(-figure.falls * high * 0.36f * lies, high * 0.1f * lies)
            rotate(figure.falls * 83f * lies, Offset.Zero)
        }
        // Down on their heels.
        if (low > 0f) scale(1f + 0.08f * low, 1f - 0.3f * low, Offset.Zero)
        if (left) scale(-1f, 1f, Offset.Zero)
        translate(print.corner.x - (50 + Gallery.LEFT) * unit, print.corner.y - (Gallery.TALL + Gallery.ABOVE) * unit)
    }) { drawImage(print.picture, dstOffset = IntOffset.Zero, dstSize = IntSize(print.picture.width, print.picture.height), alpha = alpha, filterQuality = if (lies > 0f) FilterQuality.Medium else FilterQuality.Low) }
}

