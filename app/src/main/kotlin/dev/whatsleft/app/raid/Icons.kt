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
import dev.whatsleft.model.ItemTypeId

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

internal object Icons {
    val heart = Icon("M12 21C2 13 3 4 8 4c3 0 4 3 4 3s1-3 4-3c5 0 6 9-4 17z", filled = true)
    val bolt = Icon("M14 2L4 14h7l-2 8 11-13h-7z", filled = true)
    val sound = Icon("M3 9v6h4l5 4V5L7 9zM16 9c1.5 2 1.5 4 0 6M19 6c3 4 3 8 0 12", width = 2f)

    private const val CAN = "M6 6v12c1 2 11 2 12 0V6M6 6a6 2.2 0 1 0 12 0a6 2.2 0 1 0-12 0"
    private val key = Icon(circle(7f, 7f, 4.5f) + "M10 10l10 10M16 16l3-2M13.5 13.5l2.5-2")

    private val items = mapOf(
        "canned_beans" to Icon(CAN + "M6 10c2 2 10 2 12 0M6 15c2 2 10 2 12 0"),
        "canned_peaches" to Icon(CAN + circle(12f, 14f, 3f) + "M12 11c0-1 1-2 2-2"),
        "crackers" to Icon("M5 5h14v14H5zM9 9h.01M15 9h.01M9 15h.01M15 15h.01M12 12h.01", width = 2f),
        "jerky" to Icon("M5 19c-2-3 2-4 3-7s1-6 5-8 7 1 5 4-4 3-5 6-2 8-8 5zM9 15l3-3M12 9l3-2"),
        "water_bottle" to Icon("M10 2h4v4l2 3v12c-2 1-6 1-8 0V9l2-3zM8 13c3-1 5 1 8 0"),
        "water_jug" to Icon("M5 9c0-2 2-3 4-3V3h4v3c2 0 4 1 4 3v11c-2 1.5-10 1.5-12 0zM17 10c4 0 4 6 0 6M5 14c4-1.5 8 1.5 12 0"),
        "sports_drink" to Icon("M10 2h4v3h-4zM9 5h6l1 4v11c-2 1.5-6 1.5-8 0V9zM8 12h8M8 16h8"),
        "antibiotics" to Icon("M5 14l9-9a3.5 3.5 0 0 1 5 5l-9 9a3.5 3.5 0 0 1-5-5zM9.5 9.5l5 5"),
        "antiseptic" to Icon("M9 2h6v4H9zM7 8c0-1 1-2 2-2h6c1 0 2 1 2 2v13H7zM12 10.5c2.500 3.5 2.500 6 0 6s-2.500-2.500 0-6z"),
        "bandage" to Icon(circle(11f, 12f, 7.5f) + circle(11f, 12f, 2.5f) + "M18 14l4 6h-9"),
        "painkillers" to Icon("M7 8h10v13H7zM8 3h8v5H8zM12 12v5M9.5 14.5h5"),
        "first_aid_kit" to Icon("M3 8h18v12H3zM9 8V5h6v3M12 11v6M9 14h6"),
        "kitchen_knife" to Icon("M3 21l5-5M7 14l3 3M8 14L19 2c2 5-1 10-8 14z"),
        "baseball_bat" to Icon("M4 21l5-6L18 3c2-1 4 1 3 3L10 16l-5 6z"),
        "hammer" to Icon("M4 21l9-10M12 4l8 8-2.5 2.5-8-8zM12 4c-2-1-4 0-5 2"),
        "crowbar" to Icon("M6 20L16 7c1.5-2.5-1-5-3.5-3M6 20l-3-.5M6 20l-.5 2.500", width = 2.2f),
        "fire_axe" to Icon("M5 21L15 8M12 5c3-3 8-2 9 4l-5 2.500-4-3.500z"),
        "pistol" to Icon("M3 6h18v4.5h-9l-1 3.500H8.500L7 20H3l1.500-9.500H3z"),
        "shotgun" to Icon("M2 13L22 6M7 14l15-5M2 13v5l5-1.500 3-3.500"),
        "pistol_rounds" to Icon("M5 20v-9c0-4 3.500-4 3.500 0v9zM10.300 20v-9c0-4 3.500-4 3.500 0v9zM15.600 20v-9c0-4 3.500-4 3.500 0v9zM5 17h3.500M10.300 17h3.500M15.600 17h3.500"),
        "shotgun_shells" to Icon("M6 4h4.500v16H6zM13.500 4H18v16h-4.500zM6 15h4.500M13.500 15H18"),
        "flashlight" to Icon("M3 10h10l4-3h4v10h-4l-4-3H3zM7 10v4"),
        "screwdriver" to Icon("M3 21l8-8M9.500 11.500l3 3 7.500-7c2-2.500-1-5.500-3.500-3.500z"),
        "rope" to Icon(circle(11f, 11f, 8f) + circle(11f, 11f, 4.5f) + "M17 16.500c1 2.500 3 2 4 5"),
        "boards" to Icon("M3 5h18v5H3zM3 14h18v5H3zM6 7.500h.01M18 7.500h.01M6 16.500h.01M18 16.500h.01"),
        "nails" to Icon("M4 4h6M7 4v16M13 7h6M16 7v14", width = 2f),
        "duct_tape" to Icon(circle(11f, 11f, 8.5f) + circle(11f, 11f, 3.5f) + "M19.500 12v8H12"),
        "office_key" to key,
        "storeroom_key" to key,
        "stairwell_key" to key,
        "evidence_key" to key,
        "work_gloves" to Icon("M7 21v-8L4 10c-1.500-2 .5-3.500 2-2l2 2V5c0-2 2.500-2 2.500 0v4-5.500c0-2 2.500-2 2.500 0V9 5c0-2 2.500-2 2.500 0v5-3c0-2 2.500-2 2.500 0v7c0 3-1.500 4-1.500 7zM7 18h9.500"),
        "headlamp" to Icon("M3 13c0-9 18-9 18 0" + circle(12f, 13f, 4.5f) + "M12 19v3M7 18l-2 3M17 18l2 3"),
        "leather_jacket" to Icon("M8 3l4 4 4-4 5 4-1.500 8-2.500-1v7H7v-7l-2.500 1L3 7zM12 7v14"),
        "board_armor" to Icon("M5 5h4v15H5zM10 5h4v15h-4zM15 5h4v15h-4zM2 9.500h20M2 15.500h20"),
        "police_vest" to Icon("M7 3v4c0 2 10 2 10 0V3l3 1v17H4V4zM8 13h8v4H8z"),
        "running_shoes" to Icon("M3 7c2 2 4 2 6-1l4 4c3 2.500 8 1.500 8 6v2H3zM3 15h18M11 9.500L9.500 11M13.200 11.300L11.700 12.800"),
    )

    /** Null when nobody has drawn it yet. */
    fun of(item: ItemTypeId): Icon? = items[item.value.removePrefix("item.")]

    private fun circle(x: Float, y: Float, radius: Float) =
        "M${x - radius} ${y}a$radius $radius 0 1 0 ${2 * radius} 0a$radius $radius 0 1 0-${2 * radius} 0z"
}
