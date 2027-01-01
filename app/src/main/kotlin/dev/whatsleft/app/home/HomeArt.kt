package dev.whatsleft.app.home

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import dev.whatsleft.app.raid.DRY_LEAVES
import dev.whatsleft.app.raid.Hand
import dev.whatsleft.app.raid.MUD
import dev.whatsleft.app.raid.crack
import dev.whatsleft.app.raid.dirt
import dev.whatsleft.app.raid.edges
import dev.whatsleft.app.raid.ivy
import dev.whatsleft.app.raid.paper
import dev.whatsleft.app.raid.spill
import dev.whatsleft.app.raid.weed
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** How the picture lies on the screen: [corner] is the back left corner of the fence, and the yard is 8 by 9 of these [unit]s. */
internal class HomeFrame(size: Size, top: Float, bottom: Float, density: Float) {
    val unit = minOf((size.width - 48 * density) / WIDE, (size.height - top - bottom - 24 * density) / HIGH)
    val corner = Offset((size.width - WIDE * unit) / 2, top + (size.height - top - bottom - HIGH * unit) / 2)

    fun screen(at: Offset) = corner + at * unit

    companion object {
        const val WIDE = 8f
        const val HIGH = 9f
    }
}

/** What stands in the picture. Whatever is null is not there. */
data class HomeLook(
    /** How many boards of six each side of the fence has: back, right, front and left. */
    val fence: List<Int>,
    val fire: Fire,
    /** How far the garden is, from 0 to 1. */
    val garden: Float,
    val bench: Boolean,
) {
    enum class Fire { WOOD, GRILL, PLATE }
}

/** The house without its roof, and the yard around it, in full light. The evening goes over it. */
internal class HomeArt(private val scope: DrawScope, private val frame: HomeFrame) {
    private val dp = scope.density
    private val unit = frame.unit
    private val hand = Random(11)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    fun paint(look: HomeLook) {
        ground()
        garden(look.garden)
        stove(look.fire)
        tree(7.35f, 3.05f, 0.42f)
        tree(0.6f, 7.9f, 0.52f)
        tree(1.5f, 8.35f, 0.35f)
        overgrown()
        house()
        footworn()
        bedroom()
        kitchen()
        bench(look.bench)
        used()
        walls()
        fence(look.fence)
        weathered()
    }

    /** Apart from [hand], so that everything else stays where it was. */
    private val years = Hand(31)

    private fun area(x: Float, y: Float, wide: Float, high: Float) = Rect(at(x, y), at(x + wide, y + high))

    /** Outside of the fence nobody looks after anything. Inside, somebody does, so there is less of it. */
    private fun overgrown() = with(scope) {
        drawRect(rgb(0x3A3323), alpha = 0.16f)
        dirt(Rect(Offset.Zero, size), rgb(0x332A1B), 0.4f, 5 * unit)
        val road = area(-3f, 9.35f, 14f, 4f)
        dirt(road, MUD, 0.75f, 3 * unit)
        repeat(4) {
            val from = years.pointIn(area(-0.5f, 9.6f, 8f, 1.2f))
            crack(years, from, years.off(0.4f), 1.6f * unit, rgb(0x141312), 1.6f * dp)
            repeat(2) { weed(years, from + Offset(it * 0.4f, 0.03f) * unit, 0.24f * unit) }
        }
        repeat(6) { paper(years, years.pointIn(area(-0.3f, 9.5f, 8.6f, 1.4f)), 0.15f * unit) }
        for ((x, y) in listOf(-0.3f to 2f, -0.25f to 5.5f, 8.3f to 1.4f, 8.25f to 6.8f, 2f to -0.15f, 5.6f to -0.12f, 1f to 9.25f, 6.9f to 9.25f)) repeat(3) { weed(years, at(x + years.off(0.3f), y + years.off(0.25f)), (0.2f + years.share() * 0.15f) * unit) }
        for ((x, y) in listOf(0.5f to 6.4f, 7.3f to 5f, 5f to 8.3f)) repeat(5) { leaf(x + years.off(0.6f), y + years.off(0.5f)) }
    }

    private fun leaf(x: Float, y: Float) = scope.rotate(years.share() * 180, at(x, y)) { drawOval(DRY_LEAVES[(years.share() * 2.99f).toInt()], at(x, y), Size(0.12f, 0.06f) * unit) }

    /** The floor has been walked on for months, and swept. */
    private fun footworn() = with(scope) {
        val floor = area(1f, 2.9f, 6f, 4f)
        dirt(floor, rgb(0x3E2C1A), 0.38f, 3 * unit)
        edges(floor, MUD, 0.5f, 0.35f * unit)
        edges(area(4f, 2.9f, 3f, 4f), MUD, 0.3f, 0.25f * unit)
        for ((x, y) in listOf(3f to 6.3f, 5.2f to 6.5f, 5.6f to 4.8f)) spill(years, at(x, y), (0.15f + years.share() * 0.15f) * unit, rgb(0x3A2716), 0.3f)
    }

    private fun used() = with(scope) { dirt(area(1f, 2.9f, 6f, 4f), rgb(0x2E2418), 0.26f, 1.3f * unit) }

    /** Rain got into the boards of the fence and onto the walls. */
    private fun weathered() = with(scope) {
        for (side in listOf(area(-0.1f, -0.1f, 8.2f, 0.2f), area(-0.1f, 8.9f, 8.2f, 0.2f), area(-0.1f, 0f, 0.2f, 9f), area(7.9f, 0f, 0.2f, 9f))) dirt(side, rgb(0x2A2318), 0.3f, 1.1f * unit)
        for ((from, to) in WALLS) dirt(Rect(Offset(minOf(from.x, to.x) - WALL, minOf(from.y, to.y) - WALL).let(frame::screen), Offset(maxOf(from.x, to.x) + WALL, maxOf(from.y, to.y) + WALL).let(frame::screen)), rgb(0x6B5B42), 0.5f, 0.9f * unit)
        ivy(years, at(8f, 9f), at(8f, 7.4f), 0.13f * unit, 0.06f * unit, 40)
    }

    private fun at(x: Float, y: Float) = frame.screen(Offset(x, y))

    private fun box(x: Float, y: Float, wide: Float, high: Float, color: Int, corner: Float = 0.06f, flat: Boolean = false, big: Boolean = false) = with(scope) {
        val (from, to) = at(x, y) to at(x + wide, y + high)
        fill.color = rgb(color).toArgb()
        if (flat) fill.clearShadowLayer() else fill.setShadowLayer((if (big) 14 else 7) * dp, (if (big) 6 else 3) * dp, (if (big) 9 else 5) * dp, SHADOW)
        drawIntoCanvas { it.nativeCanvas.drawRoundRect(RectF(from.x, from.y, to.x, to.y), corner * unit, corner * unit, fill) }
        val size = Size(to.x - from.x, to.y - from.y)
        val round = CornerRadius(corner * unit)
        drawRoundRect(Brush.verticalGradient(SHEEN, from.y, to.y), from, size, round)
        drawRoundRect(EDGE, from, size, round, style = Stroke((if (flat) 1f else 1.5f) * dp))
    }

    private fun disc(x: Float, y: Float, radius: Float, color: Int, flat: Boolean = false) = box(x - radius, y - radius, 2 * radius, 2 * radius, color, radius, flat)

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int = 0x25252A, wide: Float = 1.2f) =
        scope.drawLine(rgb(color), at(x1, y1), at(x2, y2), wide * dp, StrokeCap.Round)

    private fun plain(x: Float, y: Float, wide: Float, high: Float, color: Int, alpha: Float = 1f) =
        scope.drawRect(rgb(color), at(x, y), Size(wide * unit, high * unit), alpha)

    /** Patches of other colors, for grass and dirt. */
    private fun blots(x: Float, y: Float, wide: Float, high: Float, count: Int, colors: List<Int>, most: Float) = repeat(count) {
        val alpha = hand.nextFloat() * most
        val color = rgb(colors[hand.nextInt(colors.size)])
        val center = at(x + hand.nextFloat() * wide, y + hand.nextFloat() * high)
        val size = Size((0.16f + hand.nextFloat() * 1.2f) * unit, (0.1f + hand.nextFloat() * 0.6f) * unit)
        scope.rotate(hand.nextFloat() * 170, center) { drawOval(color, center - Offset(size.width, size.height) / 2f, size, alpha) }
    }

    /** The street in front, wild grass around the fence, a mown yard inside, and the path to the gate. */
    private fun ground() {
        scope.drawRect(rgb(0x5C634C))
        blots(-3f, -5f, 14f, 18f, 260, listOf(0x3F4A35, 0x7A7F5C, 0x4B553F), 0.4f)
        plain(-6f, 9.35f, 20f, 6f, 0x45464A)
        blots(-3f, 9.7f, 14f, 3f, 50, listOf(0x2B2D32, 0x6B6B68), 0.3f)
        plain(0f, 0f, 8f, 9f, 0x6F7A52)
        blots(0.3f, 0.3f, 7.4f, 8.4f, 170, listOf(0x8A9463, 0x5A6743, 0x9AA06F), 0.4f)
        plain(3.5f, 7.05f, 1f, 2f, 0xA59A80)
        blots(3.7f, 7.2f, 0.6f, 1.6f, 18, listOf(0x7F765F, 0xC4B99C), 0.4f)
    }

    /** Three rows in the back yard. The plants get bigger, and what is ready has fruit. */
    private fun garden(grown: Float) {
        for (row in 0..2) {
            box(0.55f, 0.55f + row * 0.62f, 2.3f, 0.46f, 0x5B4330, flat = true)
            for (plant in 0..6) {
                val (x, y) = 0.75f + plant * 0.31f to 0.78f + row * 0.62f
                val size = 0.05f + grown * 0.144f
                for (leaf in 0..2) {
                    val angle = leaf * 2.1f
                    val center = at(x + cos(angle) * size, y + sin(angle) * size)
                    val oval = Size(size * 2.2f, size * 1.2f) * unit
                    scope.rotate(angle * 57.3f, center) { drawOval(rgb(if (grown >= 1) 0x8FB04E else 0x6F9446), center - Offset(oval.width, oval.height) / 2f, oval) }
                }
                if (grown >= 1) disc(x + 0.03f, y, 0.055f, 0xC7452F, flat = true)
            }
        }
    }

    private fun tree(x: Float, y: Float, radius: Float) = with(scope) {
        val points = List(18) { index ->
            val angle = index / 18f * 6.283f
            val far = radius * (0.85f + hand.nextFloat() * 0.25f)
            at(x + cos(angle) * far, y + sin(angle) * far)
        }
        val shape = Path().apply { points.forEachIndexed { index, to -> if (index == 0) moveTo(to.x, to.y) else lineTo(to.x, to.y) }; close() }
        drawCircle(Brush.radialGradient(listOf(Color(0x990A0C08), Color.Transparent), at(x + 0.12f, y + 0.17f), radius * 1.35f * unit), radius * 1.35f * unit, at(x + 0.12f, y + 0.17f))
        drawPath(shape, rgb(0x4E6440))
        drawPath(shape, EDGE, style = Stroke(1.2f * dp))
        repeat(9) { drawCircle(rgb(LEAVES[it % 3]), radius * (0.15f + hand.nextFloat() * 0.2f) * unit, at(x + (hand.nextFloat() - 0.6f) * radius, y + (hand.nextFloat() - 0.6f) * radius), 0.8f) }
    }

    /** A ring of stones with wood in it, a propane grill, or a hot plate under a panel. */
    private fun stove(fire: HomeLook.Fire) = when (fire) {
        HomeLook.Fire.WOOD -> {
            for (index in 0..8) (index / 9f * 6.283f).let { disc(5.9f + cos(it) * 0.42f, 1.3f + sin(it) * 0.42f, 0.11f, 0x8D8B84, flat = true) }
            disc(5.9f, 1.3f, 0.3f, 0x2A2522, flat = true)
            line(5.72f, 1.15f, 6.08f, 1.45f, 0x6B4528, 5f)
            line(6.08f, 1.15f, 5.72f, 1.45f, 0x7F5533, 5f)
            for (index in 0..3) box(6.75f, 0.95f + index * 0.17f, 0.7f, 0.13f, 0x7F5B3C, 0.05f, flat = true)
        }
        HomeLook.Fire.GRILL -> {
            box(5.35f, 1f, 0.95f, 0.62f, 0x3B4147)
            for (index in 0..5) line(5.45f + index * 0.14f, 1.06f, 5.45f + index * 0.14f, 1.56f, 0x8A9299, 1.6f)
            disc(6.65f, 1.35f, 0.23f, 0xD9DDD9)
            disc(6.65f, 1.35f, 0.07f, 0x8A9299, flat = true)
            line(6.42f, 1.35f, 6.3f, 1.3f, wide = 2f)
        }
        HomeLook.Fire.PLATE -> {
            box(5.35f, 0.95f, 1.1f, 0.72f, 0x8A6A48)
            box(5.5f, 1.05f, 0.48f, 0.48f, 0xD8DADA, flat = true)
            disc(5.74f, 1.29f, 0.16f, 0xC0482E, flat = true)
            box(6.75f, 0.8f, 0.85f, 1.05f, 0x25344E, 0.03f)
            for (index in 1..2) {
                line(6.75f + index * 0.283f, 0.8f, 6.75f + index * 0.283f, 1.85f, 0x8FA3BE, 1f)
                line(6.75f, 0.8f + index * 0.35f, 7.6f, 0.8f + index * 0.35f, 0x8FA3BE, 1f)
            }
            line(5.98f, 1.29f, 6.75f, 1.35f, wide = 2f)
        }
    }

    private fun boards(x: Float, y: Float, wide: Float, high: Float, color: Int) {
        plain(x, y, wide, high, color)
        for (row in 0 until ceil(high / BOARD).toInt()) {
            val top = y + row * BOARD
            val deep = minOf(BOARD, y + high - top)
            var from = -hand.nextFloat()
            while (from < wide) {
                val to = from + 1 + hand.nextFloat() * 1.4f
                val (start, end) = from.coerceAtLeast(0f) to to.coerceAtMost(wide)
                plain(x + start, top, end - start, deep, if (hand.nextBoolean()) 0xFFE6BE else 0x321C0A, hand.nextFloat() * 0.16f)
                if (to < wide) line(x + to, top, x + to, top + deep, 0x4A3320, 1f)
                from = to
            }
            line(x, top, x + wide, top, 0x4F3824, 1f)
        }
    }

    private fun house() {
        box(1f, 2.9f, 6f, 4f, 0x1B1C21, 0f, big = true)
        boards(1f, 2.9f, 3f, 4f, 0xA9825A)
        boards(4f, 2.9f, 3f, 4f, 0x94795A)
    }

    private fun bedroom() {
        box(2.25f, 5f, 1.3f, 1.1f, 0x7E4B3F, 0.02f, flat = true)
        box(2.35f, 5.1f, 1.1f, 0.9f, 0x94604F, 0.02f, flat = true)
        box(1.2f, 3.15f, 1.4f, 1.75f, 0x6F4F35)
        box(1.28f, 3.23f, 1.24f, 0.42f, 0xEDE6D6, flat = true)
        box(1.28f, 3.6f, 1.24f, 1.23f, 0x4A6480, flat = true)
        line(1.28f, 3.95f, 2.52f, 3.95f, 0x7D96AE, 2f)
        box(1.15f, 5.5f, 0.42f, 1.25f, 0x75593B)
        for (index in 0..7) box(1.2f, 5.55f + index * 0.145f, 0.32f, 0.12f, BOOKS[index % 4], 0.02f, flat = true)
        box(1.9f, 6.3f, 0.7f, 0.42f, 0x8A6240)
        box(2.05f, 6.36f, 0.32f, 0.26f, 0xF0EBDD, 0.02f, flat = true)
        line(2.21f, 6.36f, 2.21f, 6.62f)
    }

    private fun kitchen() {
        box(6.35f, 5.3f, 0.48f, 1.4f, 0x75593B)
        for (index in 0..4) box(6.42f, 5.38f + index * 0.255f, 0.34f, 0.19f, GOODS[index], 0.03f, flat = true)
        box(4.75f, 5.35f, 0.9f, 0.9f, 0xC9A878)
        disc(4.58f, 5.7f, 0.17f, 0x6B5140)
        disc(5.82f, 5.9f, 0.17f, 0x6B5140)
        disc(5.1f, 5.7f, 0.12f, 0xF0EBDD, flat = true)
    }

    /** Where nothing was built yet, chalk on the floor shows what could be. */
    private fun bench(built: Boolean) = with(scope) {
        if (!built) {
            val dashes = PathEffect.dashPathEffect(floatArrayOf(7 * dp, 6 * dp))
            drawRoundRect(Color(0xCCF0EBDD), at(4.95f, 3.68f), Size(1.75f * unit, 0.8f * unit), CornerRadius(0.06f * unit), Stroke(2 * dp, pathEffect = dashes))
            return@with
        }
        box(4.95f, 3.68f, 1.75f, 0.8f, 0x9B7047, big = true)
        for (row in 1..2) line(4.98f, 3.68f + row * 0.265f, 6.67f, 3.68f + row * 0.265f, 0x5F4229, 1f)
        box(5.02f, 3.76f, 0.3f, 0.4f, 0x59636B, 0.03f)
        line(5.17f, 3.7f, 5.17f, 4.26f, 0xB9C0C2, 2.4f)
        line(6.24f, 3.84f, 6.56f, 4.28f, 0x7F5533, 3.4f)
        box(6.13f, 3.74f, 0.28f, 0.13f, 0x8A9299, 0.03f, flat = true)
        box(6.02f, 4.3f, 0.3f, 0.08f, 0xC9CDCB, 0.02f, flat = true)
    }

    private fun walls() {
        for ((from, to) in WALLS) {
            val (x, y) = minOf(from.x, to.x) - WALL to minOf(from.y, to.y) - WALL
            box(x, y, abs(to.x - from.x) + 2 * WALL, abs(to.y - from.y) + 2 * WALL, 0x1B1C21, 0.03f)
            scope.drawRoundRect(rgb(0x5B5548), at(x, y), Size((abs(to.x - from.x) + 2 * WALL) * unit, (abs(to.y - from.y) + 2 * WALL) * unit), CornerRadius(0.03f * unit), style = Stroke(1.2f * dp))
        }
    }

    /** Boards go missing as a side gets weaker. The gate is in the middle of the front. */
    private fun fence(sides: List<Int>) {
        fun side(number: Int, count: Int, draw: (Int, Boolean) -> Unit) = repeat(count) { draw(it, it * 5 % count < count * sides[number] / 6f) }
        fun post(x: Float, y: Float) = disc(x, y, 0.075f, 0x5C4430, flat = true)
        fun level(number: Int, y: Float) = side(number, 20) { index, stands ->
            val gate = number == 2 && index in 9..10
            if (stands || gate && sides[2] > 0) box(index * 0.4f + 0.03f, y - 0.09f, 0.35f, if (gate) 0.11f else 0.15f, if (gate) 0xC39A64 else 0x9C7A52, 0.02f)
            if (index % 4 == 0) post(index * 0.4f, y)
        }

        fun upright(number: Int, x: Float) = side(number, 22) { index, stands ->
            if (stands) box(x - 0.075f, index * 0.409f + 0.03f, 0.15f, 0.35f, 0x9C7A52, 0.02f)
            if (index % 4 == 0) post(x, index * 0.409f)
        }
        level(0, 0f)
        level(2, 9f)
        upright(1, 8f)
        upright(3, 0f)
        for (x in listOf(0f, 8f)) for (y in listOf(0f, 9f)) post(x, y)
    }

    private companion object {
        const val BOARD = 0.3f
        const val WALL = 0.09f
        const val SHADOW = 0x8C0F0C0A.toInt()
        val SHEEN = listOf(Color(0x38FFFAEB), Color(0x33140E0A))
        val EDGE = Color(0xFF25252A)
        val LEAVES = listOf(0x647C50, 0x5A7147, 0x7A8F5C)
        val BOOKS = listOf(0x8D3F2D, 0x3E5F6B, 0xC9A24B, 0x5E7A56)
        val GOODS = listOf(0xC9B38A, 0x7E9A94, 0xB78A58, 0xD9D2BF, 0x8D7F9A)
        val WALLS = listOf(
            Offset(1f, 2.9f) to Offset(2.8f, 2.9f), Offset(3.6f, 2.9f) to Offset(4.5f, 2.9f), Offset(5.3f, 2.9f) to Offset(7f, 2.9f),
            Offset(1f, 2.9f) to Offset(1f, 6.9f), Offset(7f, 2.9f) to Offset(7f, 6.9f),
            Offset(1f, 6.9f) to Offset(3.55f, 6.9f), Offset(4.45f, 6.9f) to Offset(7f, 6.9f),
            Offset(4f, 2.9f) to Offset(4f, 4.3f), Offset(4f, 5.2f) to Offset(4f, 6.9f),
        )
    }
}

private fun rgb(color: Int) = Color(0xFF000000 or color.toLong())
