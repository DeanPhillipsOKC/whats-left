package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** What years without anybody do to a place. The look comes from docs/grime. All of it is painted once, into pictures that are kept. */

private const val GRAIN = 256

/** Soft noise, as much of it at the left edge as at the right, so that it can be laid side by side. Made once. */
private val noise: ImageBitmap by lazy {
    val random = Random(7)
    val sum = FloatArray(GRAIN * GRAIN)
    var weight = 1f
    for (cells in listOf(4, 8, 16, 32, 64)) {
        val grid = FloatArray(cells * cells) { random.nextFloat() }
        val step = GRAIN / cells.toFloat()
        for (y in 0 until GRAIN) for (x in 0 until GRAIN) {
            val (column, row) = (x / step).toInt() to (y / step).toInt()
            fun soft(share: Float) = share * share * (3 - 2 * share)
            val (right, down) = soft(x / step - column) to soft(y / step - row)
            fun at(dx: Int, dy: Int) = grid[(row + dy) % cells * cells + (column + dx) % cells]
            val top = at(0, 0) + (at(1, 0) - at(0, 0)) * right
            val bottom = at(0, 1) + (at(1, 1) - at(0, 1)) * right
            sum[y * GRAIN + x] += (top + (bottom - top) * down) * weight
        }
        weight *= 0.6f
    }
    val (least, most) = sum.min() to sum.max()
    val pixels = IntArray(sum.size) { index ->
        // Clean in some places and thick in others, and never the same all over.
        val share = (((sum[index] - least) / (most - least) - 0.28f) / 0.5f).coerceIn(0f, 1f)
        (share * 255).toInt() shl 24 or 0xFFFFFF
    }
    android.graphics.Bitmap.createBitmap(pixels, GRAIN, GRAIN, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** [side] is how long one piece of it is. */
private fun noiseBrush(side: Float, at: Offset) = ShaderBrush(
    ImageShader(noise, TileMode.Repeated, TileMode.Repeated).apply {
        setLocalMatrix(android.graphics.Matrix().apply { setScale(side / GRAIN, side / GRAIN); postTranslate(at.x, at.y) })
    },
)

/** A layer of dirt. [side] is how large its patches are, and [alpha] how thick it is where there is most. */
internal fun DrawScope.dirt(area: Rect, color: Color, alpha: Float, side: Float, blend: BlendMode = BlendMode.SrcOver) =
    drawRect(noiseBrush(side, area.topLeft + Offset(area.width, area.height) * 0.37f), area.topLeft, area.size, alpha, colorFilter = ColorFilter.tint(color), blendMode = blend)

internal fun DrawScope.dirt(path: Path, color: Color, alpha: Float, side: Float, at: Offset = Offset.Zero) =
    drawPath(path, noiseBrush(side, at), alpha, colorFilter = ColorFilter.tint(color))

/** What gathers along the four sides of something. */
internal fun DrawScope.edges(area: Rect, color: Color, alpha: Float, deep: Float) {
    val none = color.copy(alpha = 0f)
    val full = color.copy(alpha = alpha)
    drawRect(Brush.verticalGradient(listOf(full, none), area.top, area.top + deep), area.topLeft, Size(area.width, minOf(deep, area.height)))
    drawRect(Brush.verticalGradient(listOf(none, full), area.bottom - deep, area.bottom), Offset(area.left, maxOf(area.top, area.bottom - deep)), Size(area.width, minOf(deep, area.height)))
    drawRect(Brush.horizontalGradient(listOf(full, none), area.left, area.left + deep), area.topLeft, Size(minOf(deep, area.width), area.height))
    drawRect(Brush.horizontalGradient(listOf(none, full), area.right - deep, area.right), Offset(maxOf(area.left, area.right - deep), area.top), Size(minOf(deep, area.width), area.height))
}

/** Something that was spilled and dried, darker around its edge. */
internal fun DrawScope.spill(hand: Hand, at: Offset, radius: Float, color: Color, alpha: Float) {
    val (long, turned) = 0.55f + hand.share() * 0.45f to hand.share() * 180
    withTransform({ rotate(turned, at); scale(1f, long, at) }) {
        val around = ring(at, radius, 14).map { at + (it - at) * (0.72f + hand.share() * 0.4f) }
        blot(hand, around, color, alpha)
    }
}

/** A thin line that wanders from [from] toward [angle], with a branch. */
internal fun DrawScope.crack(hand: Hand, from: Offset, angle: Float, long: Float, color: Color, width: Float, alpha: Float = 0.8f, blend: BlendMode = BlendMode.SrcOver) {
    var at = from
    var now = angle
    repeat(6) { piece ->
        now += hand.off(0.7f)
        val next = at + Offset(cos(now), sin(now)) * (long / 6)
        drawLine(color, at, next, width * (1 - piece * 0.11f), StrokeCap.Round, alpha = alpha, blendMode = blend)
        if (piece == 2 && long > 12 * density) {
            val side = now + if (hand.share() > 0.5f) 0.9f else -0.9f
            drawLine(color, next, next + Offset(cos(side), sin(side)) * (long * 0.2f), width * 0.6f, StrokeCap.Round, alpha = alpha, blendMode = blend)
        }
        at = next
    }
}

/** Paper, dull from the dirt on it. */
internal fun DrawScope.paper(hand: Hand, at: Offset, side: Float, color: Color = SHEET) = withTransform({ rotate(hand.share() * 180, at) }) {
    val size = Size(side, side * (0.6f + hand.share() * 0.3f))
    drawRect(Color.Black, at + Offset(side, side) * 0.08f, size, 0.3f)
    drawRect(color.shade(0.72f + hand.share() * 0.28f), at, size)
    for (line in 1..2) drawLine(MUD, at + Offset(side * 0.15f, size.height * line / 3), at + Offset(side * (0.5f + hand.share() * 0.35f), size.height * line / 3), side * 0.05f, alpha = 0.5f)
}

/** Blades of grass that came through, growing up from [at]. */
internal fun DrawScope.weed(hand: Hand, at: Offset, high: Float) = repeat(5) { blade ->
    val lean = (blade - 2) * 0.22f + hand.off(0.12f)
    val tip = at + Offset(lean * high, -high * (0.6f + hand.share() * 0.4f))
    drawLine(if (blade % 2 == 0) WEED else MOSS, at + Offset((blade - 2) * high * 0.07f, 0f), tip, high * 0.11f, StrokeCap.Round)
}

/** Leaves over and next to each other, in [count] places between [from] and [to], up to [wide] to the sides. */
internal fun DrawScope.ivy(hand: Hand, from: Offset, to: Offset, wide: Float, leaf: Float, count: Int, blend: BlendMode = BlendMode.SrcOver) {
    repeat(count) { index ->
        val share = index / count.toFloat()
        val at = between(from, to, share) + Offset(hand.off(wide), hand.off(wide)) * (1 - share * 0.55f)
        val size = leaf * (0.6f + hand.share() * 0.6f)
        withTransform({ rotate(hand.share() * 180, at) }) {
            drawOval(Color.Black, at - Offset(size, size * 0.5f) + Offset(0.15f, 0.25f) * size, Size(size * 2, size * 1.2f), 0.3f, blendMode = blend)
            drawOval(LEAVES[(hand.share() * LEAVES.size).toInt().coerceAtMost(LEAVES.lastIndex)], at - Offset(size, size * 0.6f), Size(size * 2, size * 1.2f), blendMode = blend)
        }
    }
}

/** A cobweb in a corner. [right] and [down] say where the room is from there. */
internal fun DrawScope.web(at: Offset, right: Int, down: Int, size: Float) {
    fun point(angle: Float, far: Float) = at + Offset(cos(angle) * right, sin(angle) * down) * (size * far)
    val threads = List(4) { it * PI.toFloat() / 6 }
    for (angle in threads) drawLine(WEB, at, point(angle, 1f), 0.8f * density, alpha = 0.5f)
    for (far in listOf(0.35f, 0.62f, 0.88f)) for ((one, other) in threads.zipWithNext()) drawLine(WEB, point(one, far), point(other, far * 0.96f), 0.7f * density, alpha = 0.4f)
}

/** How one kind of building went to ruin. */
internal class Ruin(
    val dirt: Color,
    /** How thick it lies. */
    val thick: Float,
    val spills: Color,
    /** How many things lie around in so many squares. */
    val spilled: Float = 0f, val papers: Float = 0f, val leaves: Float = 0f, val grit: Float = 0f, val broken: Float = 0f,
    val gritColors: List<Color> = listOf(SHEET),
    /** It grows in from the walls. */
    val green: Float = 0f,
    val webs: Boolean = false,
    /** Smoke on the walls and the floor. */
    val burned: Boolean = false,
) {
    companion object {
        private val house = Ruin(rgb(0x4A3824), 0.55f, rgb(0x3E2A18), spilled = 0.1f, papers = 0.05f, leaves = 0.25f, broken = 0.1f, webs = true)
        private val all = mapOf(
            "house" to house,
            // Notebooks, and the dust of chalk and plaster.
            "school" to Ruin(rgb(0x4C4636), 0.5f, rgb(0x3A3325), spilled = 0.05f, papers = 0.3f, grit = 0.5f, gritColors = listOf(rgb(0xB9B5A6), rgb(0x8E8A7C)), broken = 0.16f),
            // Nobody cleaned up what the last days left there.
            "clinic" to Ruin(rgb(0x47482F), 0.5f, rgb(0x56391F), spilled = 0.3f, papers = 0.13f, broken = 0.16f),
            "pharmacy" to Ruin(rgb(0x3D4636), 0.5f, rgb(0x465038), spilled = 0.14f, papers = 0.05f, grit = 0.9f, gritColors = listOf(rgb(0xC9C4B2), rgb(0xA0705E), rgb(0x86979B)), broken = 0.1f),
            "hardware_store" to Ruin(rgb(0x3F3020), 0.6f, rgb(0x17140F), spilled = 0.22f, grit = 0.8f, gritColors = listOf(rgb(0x9A7C4C), rgb(0x6E5433), rgb(0x7B3F1F)), broken = 0.1f),
            "diner" to Ruin(rgb(0x46331A), 0.6f, rgb(0x33220F), spilled = 0.32f, papers = 0.03f, grit = 0.35f, gritColors = listOf(rgb(0xBDB8A8), rgb(0x8B8778)), broken = 0.12f),
            "church" to Ruin(rgb(0x3F4029), 0.5f, rgb(0x33321F), spilled = 0.05f, leaves = 0.3f, broken = 0.14f, green = 1f, webs = true),
            "police_station" to Ruin(rgb(0x2E2C2A), 0.55f, rgb(0x1E1C1B), spilled = 0.1f, papers = 0.12f, grit = 0.3f, gritColors = listOf(rgb(0x8F7434), rgb(0x55524C)), broken = 0.12f, burned = true),
            // Plaster came down between the desks, with all that paper.
            "offices" to Ruin(rgb(0x3E4140), 0.45f, rgb(0x2E2F2C), spilled = 0.06f, papers = 0.4f, grit = 0.3f, gritColors = listOf(rgb(0xB9B5A6), rgb(0x9FB4BC)), broken = 0.2f),
            // Money that nobody wanted.
            "bank" to Ruin(rgb(0x3B3A30), 0.4f, rgb(0x2D2A20), spilled = 0.04f, papers = 0.2f, grit = 0.5f, gritColors = listOf(rgb(0x8C9A6E), rgb(0xB8893A)), broken = 0.08f),
            "hotel" to Ruin(rgb(0x4A3430), 0.5f, rgb(0x3A201A), spilled = 0.16f, papers = 0.08f, broken = 0.1f, webs = true),
            "department_store" to Ruin(rgb(0x403A44), 0.45f, rgb(0x2C2630), spilled = 0.05f, papers = 0.1f, grit = 0.7f, gritColors = listOf(rgb(0xB0563E), rgb(0x6F93A8), rgb(0xC9B38A)), broken = 0.18f),
            "freight_hall" to Ruin(rgb(0x33302A), 0.65f, rgb(0x14120E), spilled = 0.3f, grit = 0.5f, gritColors = listOf(rgb(0x7B3F1F), rgb(0x6E5433)), broken = 0.08f),
            "barn" to Ruin(rgb(0x4A3A1C), 0.5f, rgb(0x33260F), spilled = 0.05f, leaves = 0.1f, grit = 1f, gritColors = listOf(rgb(0xC9A94E), rgb(0xA88736), rgb(0xE0C878)), webs = true),
        )

        fun of(building: String) = all[building.removePrefix("building.")] ?: house
    }
}

internal fun Color.shade(by: Float) = Color(red * by, green * by, blue * by, alpha)

internal val MUD = rgb(0x2A2015)
internal val RUST = rgb(0x7A3D1B)
internal val SHEET = rgb(0xB9AF94)
internal val WEED = rgb(0x5D6B34)
internal val MOSS = rgb(0x3E4A26)
private val WEB = rgb(0xD5D2C6)
internal val LEAVES = listOf(0x46552A, 0x38461F, 0x556433, 0x2F3B1D).map(::rgb)
internal val DRY_LEAVES = listOf(0x6B4A24, 0x7E5A2C, 0x54391C).map(::rgb)
