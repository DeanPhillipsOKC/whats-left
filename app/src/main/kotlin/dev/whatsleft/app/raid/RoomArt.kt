package dev.whatsleft.app.raid

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import dev.whatsleft.model.SearchState
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.random.Random

/** Everything in the building that stands still, in full light. The night goes over it. */
internal class RoomArt(private val scope: DrawScope, private val layout: PlanLayout) {
    private val dp = scope.density
    private val square = layout.square

    private var ruin = Ruin.of("")

    fun paint(plan: PlanView) = with(scope) {
        ruin = Ruin.of(plan.building)
        // Bare floor everywhere, which is all that light through a door shows of an unseen room.
        drawRect(UNSEEN_FLOOR, layout.whole.topLeft, layout.whole.size)
        drawRect(WALL, layout.whole.topLeft, layout.whole.size, style = Stroke(2 * dp))
        for (room in plan.rooms) {
            val area = layout.screen(room.area)
            // Seeded with the room, so it looks the same whenever it is painted.
            val hand = Random(room.area.hashCode())
            inside(area) {
                (floors[room.type.value] ?: WOODEN).let { floor(it, area, hand) }
                rug(room.type.value, area)
                wear(area, hand)
                grime(room, area)
                mess(room, area)
            }
            for ((index, thing) in furnish(room).withIndex()) {
                thing.shapes.forEach(::piece)
                worn(thing, Hand(room.area.hashCode() + index))
            }
            inside(area) { overhead(room, area) }
        }
        for (wall in walls(plan)) if (wall.isGlass) pane(wall) else wall(wall)
        for (way in plan.ways) if (way.hatch) hatch(way, plan.hasLoft) else way(way)
    }

    private fun Offset.place() = layout.corner + this * square

    private fun DrawScope.floor(floor: Floor, area: Rect, hand: Random) {
        drawRect(floor.one, area.topLeft, area.size)
        when (floor.kind) {
            Kind.TILE -> {
                val side = floor.side * square
                for (row in 0 until ceil(area.height / side - 0.01f).toInt()) for (column in 0 until ceil(area.width / side - 0.01f).toInt()) {
                    val at = area.topLeft + Offset(column * side, row * side)
                    if ((row + column) % 2 == 0) drawRect(floor.other, at, Size(side, side))
                    drawRect(DIRT, at, Size(side, side), alpha = hand.nextFloat() * 0.09f)
                }
            }
            Kind.BOARDS -> {
                val high = floor.side * square
                for (row in 0 until ceil(area.height / high).toInt()) {
                    val top = area.top + row * high
                    var left = area.left - hand.nextFloat() * square
                    while (left < area.right) {
                        val long = (1 + hand.nextFloat() * 1.4f) * square
                        drawRect(if (hand.nextBoolean()) SUN else BARK, Offset(left, top), Size(long, high), alpha = hand.nextFloat() * 0.16f)
                        drawLine(BARK, Offset(left + long, top), Offset(left + long, top + high), 1.1f * dp, alpha = 0.5f)
                        left += long
                    }
                    drawLine(BARK, Offset(area.left, top), Offset(area.right, top), 1f * dp, alpha = 0.45f)
                }
            }
            Kind.CONCRETE -> {
                repeat(16) {
                    pool(hand.pointIn(area), (0.3f + hand.nextFloat() * 1.1f) * square, floor.other, 0.5f)
                }
                repeat((area.width * area.height / square / square / 5).toInt() + 1) {
                    var at = hand.pointIn(area)
                    repeat(4) {
                        val next = at + Offset(hand.nextFloat() - 0.5f, hand.nextFloat() - 0.5f) * (0.8f * square)
                        drawLine(DIRT, at, next, 0.9f * dp, alpha = 0.45f)
                        at = next
                    }
                }
            }
            Kind.CARPET -> {
                val step = 0.14f * square
                for (row in 0..(area.height / step).toInt()) for (column in 0..(area.width / step).toInt()) {
                    if ((row + column) % 2 == 0) drawRect(floor.other, area.topLeft + Offset(column * step, row * step), Size(step * 0.45f, step * 0.45f), alpha = 0.5f)
                }
            }
        }
    }

    /** Lines of the court in a gym, a carpet where people sat down, and a runner between the pews. */
    private fun DrawScope.rug(type: String, area: Rect) {
        if (type == "room.gym") {
            val court = area.deflate(0.5f * square)
            drawRect(PALE, court.topLeft, court.size, alpha = 0.55f, style = Stroke(2 * dp))
            drawCircle(PALE, 0.75f * square, area.center, alpha = 0.55f, style = Stroke(2 * dp))
            drawLine(PALE, Offset(court.left, area.center.y), Offset(court.right, area.center.y), 2 * dp, alpha = 0.55f)
        }
        val color = rugs[type] ?: return
        if (minOf(area.width, area.height) < 2.9f * square) return
        val size = if (type == "room.nave") Size(0.34f * square, area.height) else Size(area.width * 0.52f, area.height * 0.46f)
        val rug = Rect(area.center - Offset(size.width, size.height) / 2f, size)
        for ((inset, light) in listOf(0f to 0f, 0.08f to 0.14f, 0.19f to 0f)) {
            val part = rug.deflate(minOf(inset * square, rug.width * inset))
            drawRect(color, part.topLeft, part.size)
            drawRect(Color.White, part.topLeft, part.size, alpha = light)
        }
    }

    private fun DrawScope.wear(area: Rect, hand: Random) = repeat(14) {
        val at = hand.pointIn(area)
        val size = Size((0.2f + hand.nextFloat() * 1.2f) * square, (0.12f + hand.nextFloat() * 0.6f) * square)
        val alpha = 0.04f + hand.nextFloat() * 0.07f
        val turned = hand.nextFloat() * 180
        withTransform({ rotate(turned, at) }) { drawOval(DIRT, at - Offset(size.width, size.height) / 2f, size, alpha) }
    }

    /** Everything that came over the floor since. It is duller than what a search leaves, so that nobody takes it for that. */
    private fun DrawScope.grime(room: PlanRoom, area: Rect) {
        val hand = Hand(room.area.hashCode() + 5)
        val squares = area.width * area.height / square / square
        fun some(share: Float) = (squares * share + hand.share()).toInt()
        fun size(least: Float, more: Float) = (least + hand.share() * more) * square
        // All of the colors are a little duller.
        drawRect(ruin.dirt, area.topLeft, area.size, alpha = 0.16f)
        // Where tiles or boards are gone, there is the ground under them.
        val floor = floors[room.type.value] ?: WOODEN
        repeat(some(ruin.broken)) {
            val side = floor.side * square
            val column = (hand.share() * (area.width / side)).toInt()
            val row = (hand.share() * (area.height / side)).toInt()
            val at = area.topLeft + Offset(column * side, row * side)
            when (floor.kind) {
                Kind.TILE -> {
                    drawRect(UNDER, at, Size(side, side))
                    dirt(Rect(at, Size(side, side)), MUD, 0.8f, square)
                    drawRect(MUD, at, Size(side, side), 0.6f, Stroke(1.2f * dp))
                    crack(hand, at + Offset(side, side * hand.share()), hand.off(0.8f), side * 1.2f, MUD, 1.1f * dp)
                }
                Kind.BOARDS -> {
                    // One board rotted through, with splinters at both ends and what carries it below.
                    val long = size(0.35f, 0.4f)
                    fun end(x: Float, out: Float) = listOf(0.06f to 0f, 0.3f to 0.1f, 0.42f to -0.03f, 0.66f to 0.09f, 0.94f to 0f).map { (y, by) -> at + Offset(x + by * out * square, y * side) }
                    val gap = end(0f, 0.5f) + end(long, -0.5f).asReversed()
                    shape(gap, HOLE, 0.9f)
                    drawLine(BARK, at + Offset(long * 0.6f, side * 0.06f), at + Offset(long * 0.6f, side * 0.94f), 0.07f * square)
                    drawLine(SUN, gap[4], gap[5], 1 * dp, alpha = 0.35f)
                }
                else -> crack(hand, hand.pointIn(area), hand.share() * 6.3f, size(0.8f, 1f), MUD, 1.3f * dp)
            }
        }
        dirt(area, ruin.dirt, ruin.thick, 5.5f * square)
        dirt(area, MUD, 0.34f, 1.7f * square)
        repeat(some(ruin.spilled)) { spill(hand, hand.pointIn(area), size(0.18f, 0.5f), ruin.spills, 0.42f) }
        if (ruin.burned) repeat(some(0.07f)) { pool(hand.pointIn(area), size(0.5f, 0.9f), Color.Black, 0.55f) }
        edges(area, MUD, 0.62f, 0.55f * square)
        repeat(some(ruin.grit)) {
            val at = hand.pointIn(area)
            val color = ruin.gritColors[(hand.share() * 0.999f * ruin.gritColors.size).toInt()]
            repeat(5) { drawCircle(color, (0.012f + hand.share() * 0.02f) * square, at + Offset(hand.off(0.22f), hand.off(0.22f)) * square, 0.8f) }
        }
        repeat(some(ruin.papers)) { paper(hand, hand.byTheWall(area), size(0.15f, 0.08f)) }
        repeat(some(ruin.leaves)) {
            val at = hand.byTheWall(area)
            repeat(4) {
                val leaf = at + Offset(hand.off(0.25f), hand.off(0.2f)) * square
                withTransform({ rotate(hand.share() * 180, leaf) }) { drawOval(DRY_LEAVES[(hand.share() * 2.99f).toInt()], leaf, Size(0.13f, 0.06f) * square) }
            }
        }
    }

    /** More of it lies along the walls, where nobody kicks it away. */
    private fun Hand.byTheWall(area: Rect): Offset {
        val at = pointIn(area)
        val near = share() * 0.35f * square
        return when ((share() * 5).toInt()) {
            0 -> Offset(area.left + near, at.y)
            1 -> Offset(area.right - near - 0.15f * square, at.y)
            2 -> Offset(at.x, area.top + near)
            3 -> Offset(at.x, area.bottom - near - 0.15f * square)
            else -> at
        }
    }

    /** What hangs or grows in the corners, over the furniture too. */
    private fun DrawScope.overhead(room: PlanRoom, area: Rect) {
        val hand = Hand(room.area.hashCode() + 9)
        val corners = listOf(Triple(area.topLeft, 1, 1), Triple(area.topRight, -1, 1), Triple(area.bottomLeft, 1, -1), Triple(area.bottomRight, -1, -1))
        for ((at, right, down) in corners) {
            if (ruin.webs && hand.share() > 0.45f) web(at, right, down, (0.4f + hand.share() * 0.3f) * square)
            if (ruin.green > 0 && hand.share() > 0.35f) {
                val long = (0.8f + hand.share() * 1.4f) * square * ruin.green
                ivy(hand, at, at + (if (hand.share() > 0.5f) Offset(right * long, down * 0.1f * square) else Offset(right * 0.1f * square, down * long)), 0.24f * square, 0.075f * square, 46)
            }
        }
    }

    /** Dust and stains on a thing, and scratches. Its edges stay, so it can still be told what it is. */
    private fun DrawScope.worn(thing: Furnished, hand: Hand) {
        val whole = Path().apply {
            for (shape in thing.shapes) when (shape) {
                is Shape.Block -> if (shape.raised) addRect(Rect(shape.area.topLeft.place(), shape.area.bottomRight.place()).deflate(1 * dp))
                is Shape.Round -> if (shape.raised) addOval(Rect(shape.center.place(), shape.radius * square - 1 * dp))
                is Shape.Line -> {}
            }
        }
        val area = Rect(thing.area.topLeft.place(), thing.area.bottomRight.place())
        dirt(whole, ruin.dirt, ruin.thick, 2.2f * square, area.center)
        clipPath(whole) {
            if (hand.share() < 0.6f) spill(hand, hand.pointIn(area), (0.1f + hand.share() * 0.16f) * square, ruin.spills, 0.45f)
            repeat(3) {
                val at = hand.pointIn(area)
                drawLine(MUD, at, at + Offset(hand.off(0.2f), hand.off(0.2f)) * square, 1 * dp, alpha = 0.55f)
            }
            edges(area, MUD, 0.4f, 0.12f * square)
        }
    }

    /** What a search leaves on the floor. The more careful it was, the more was pulled out. */
    private fun DrawScope.mess(room: PlanRoom, area: Rect) {
        val count = when (room.search) {
            SearchState.UNTOUCHED -> return
            SearchState.SEARCHED_CAREFULLY -> 3f
            else -> 1.3f
        }
        val hand = Random(room.area.hashCode() + 2)
        repeat((count * area.width * area.height / square / square / 2).toInt().coerceIn(4, 26)) {
            val at = hand.pointIn(area)
            val size = Size((0.1f + hand.nextFloat() * 0.13f) * square, (0.08f + hand.nextFloat() * 0.1f) * square)
            withTransform({ rotate(hand.nextFloat() * 180, at) }) {
                drawRect(DIRT, at + Offset(1f, 1.5f) * dp, size, alpha = 0.35f)
                drawRect(scraps[hand.nextInt(scraps.size)], at, size)
            }
        }
    }

    private fun Random.pointIn(area: Rect) = Offset(area.left + nextFloat() * area.width, area.top + nextFloat() * area.height)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The light always falls from the upper left, whichever way a thing is turned. */
    private fun box(area: Rect, color: Color, corner: Float, raised: Boolean) = with(scope) {
        fill.color = color.toArgb()
        if (raised) fill.setShadowLayer(6 * dp, 3 * dp, 5 * dp, SHADOW) else fill.clearShadowLayer()
        drawIntoCanvas { it.nativeCanvas.drawRoundRect(RectF(area.left, area.top, area.right, area.bottom), corner, corner, fill) }
        val round = CornerRadius(corner)
        drawRoundRect(Brush.verticalGradient(SHEEN, area.top, area.bottom), area.topLeft, area.size, round)
        drawRoundRect(OUTLINE, area.topLeft, area.size, round, style = Stroke((if (raised) 1.5f else 1f) * dp))
    }

    private fun piece(shape: Shape) = with(scope) {
        when (shape) {
            is Shape.Block -> box(Rect(shape.area.topLeft.place(), shape.area.bottomRight.place()), rgb(shape.fill), shape.corner * square, shape.raised)
            is Shape.Round -> box(Rect(shape.center.place(), shape.radius * square), rgb(shape.fill), shape.radius * square, shape.raised)
            is Shape.Line -> drawLine(rgb(shape.color), shape.from.place(), shape.to.place(), shape.width * dp, StrokeCap.Round)
        }
    }

    /** Dark on top, with an edge that catches the light. */
    private fun wall(wall: Wall) = with(scope) {
        val thick = THICK * square
        // An opening cuts the wall off square, and a corner is filled.
        val area = Rect(wall.from.place(), wall.to.place()).let { if (wall.level) Rect(it.left - end(wall.from.x), it.top - thick, it.right + end(wall.to.x), it.bottom + thick) else Rect(it.left - thick, it.top - end(wall.from.y), it.right + thick, it.bottom + end(wall.to.y)) }
        fill.color = WALL.toArgb()
        fill.setShadowLayer(8 * dp, 0f, 4 * dp, SHADOW)
        drawIntoCanvas { it.nativeCanvas.drawRect(area.left, area.top, area.right, area.bottom, fill) }
        drawRect(LIT_EDGE, area.topLeft, area.size, style = Stroke(1.2f * dp))
        val hand = Hand(wall.from.hashCode() * 31 + wall.to.hashCode())
        dirt(area.deflate(1 * dp), ruin.dirt, 0.8f, 1.5f * square)
        // Plaster came off here and there, and what it was on shows.
        val long = maxOf(area.width, area.height)
        repeat((long / square * 0.35f + hand.share()).toInt()) {
            val at = (0.1f + hand.share() * 0.7f) * long
            val piece = (0.16f + hand.share() * 0.3f) * square
            val part = if (wall.level) Rect(area.left + at, area.top, area.left + at + piece, area.bottom) else Rect(area.left, area.top + at, area.right, area.top + at + piece)
            inside(part.intersect(area).deflate(1 * dp)) {
                drawRect(BRICK, part.topLeft, part.size)
                for (row in 0..3) {
                    val y = part.top + row * 0.075f * square
                    drawLine(MUD, Offset(part.left, y), Offset(part.right, y), 1 * dp)
                    for (column in 0..3) (part.left + (column + row % 2 * 0.5f) * 0.14f * square).let { x -> drawLine(MUD, Offset(x, y), Offset(x, y + 0.075f * square), 1 * dp) }
                }
                dirt(part, MUD, 0.7f, square)
            }
        }
    }

    /** A wall of glass in a thin frame, with a post at every square. */
    private fun pane(wall: Wall) = with(scope) {
        val (from, to) = wall.from.place() to wall.to.place()
        val half = (if (wall.level) Offset(0f, 0.055f) else Offset(0.055f, 0f)) * square
        val area = Rect(from - half, to + half)
        drawRect(Color.Black, area.topLeft + Offset(2 * dp, 3 * dp), area.size, 0.25f)
        drawRect(PANE, area.topLeft, area.size, 0.85f)
        drawRect(OUTLINE, area.topLeft, area.size, style = Stroke(1.2f * dp))
        drawLine(Color.White, from, to, 1.4f * dp, alpha = 0.75f)
        val long = (wall.to - wall.from).getDistance()
        for (post in 0..long.toInt()) {
            val at = between(from, to, (post / long).coerceAtMost(1f))
            drawRect(OUTLINE, at - Offset(0.07f, 0.07f) * square, Size(0.14f, 0.14f) * square)
        }
        dirt(area, MUD, 0.45f, square)
    }

    private fun end(at: Float) = if (at == at.toInt().toFloat()) THICK * square else 0f

    private fun way(way: PlanWay) {
        opening(way)
        if (way.look == WayLook.OPEN_DOOR || way.look == WayLook.BROKEN_DOOR) return
        // Fingers and boots. A window still shines, and a lock too.
        val (from, to) = way.spot.opening().let { it.from.place() to it.to.place() }
        val glass = way.look == WayLook.WINDOW || way.look == WayLook.BROKEN_WINDOW
        val area = Rect(minOf(from.x, to.x), minOf(from.y, to.y), maxOf(from.x, to.x), maxOf(from.y, to.y)).inflate((if (glass) 0.07f else 0.06f) * square)
        scope.dirt(area, MUD, if (glass) 0.4f else 0.55f, square)
    }

    private fun opening(way: PlanWay) = with(scope) {
        val opening = way.spot.opening()
        val (from, to) = opening.from.place() to opening.to.place()
        val along = (to - from).unit()
        val across = way.spot.inward()
        /** Runs along the opening from one share of it to another, [deep] squares to each side of the wall. */
        fun slab(start: Float, end: Float, deep: Float, color: Color, shift: Float = 0f) {
            val side = across * (shift * square)
            val one = between(from, to, start) + side
            val other = between(from, to, end) + side
            val half = Offset(abs(across.x), abs(across.y)) * (deep * square)
            box(Rect(one - half, other + half), color, 0.02f * square, raised = true)
        }

        fun plank(one: Offset, other: Offset, wide: Float, color: Color) {
            drawLine(OUTLINE, one, other, (wide * square) + 2.4f * dp)
            drawLine(color, one, other, wide * square)
        }
        val post = Offset(abs(along.x), abs(along.y)) * (0.05f * square) + Offset(abs(across.x), abs(across.y)) * (0.135f * square)
        fun posts() = listOf(from, to).forEach { box(Rect(it - post, it + post), FRAME, 0.01f * square, raised = false) }
        val out = across * (0.17f * square)
        when (way.look) {
            WayLook.OPEN_DOOR -> posts()
            WayLook.LOCKED_DOOR -> {
                slab(0f, 1f, 0.07f, DOOR)
                posts()
                drawCircle(OUTLINE, 0.075f * square, between(from, to, 0.8f))
                drawCircle(Look.lamp, 0.055f * square, between(from, to, 0.8f))
            }
            // Shut and nothing more, so it has no lock on it.
            WayLook.SHUT_DOOR -> {
                slab(0f, 1f, 0.07f, DOOR)
                posts()
            }
            WayLook.BRACED_DOOR -> {
                slab(0f, 1f, 0.07f, DOOR)
                posts()
                plank(from - out, to + out, 0.09f, rgb(0x8A9296))
                plank(from + out, to - out, 0.09f, rgb(0x8A9296))
            }
            // The planks can be taken down again, so they look like loose wood.
            WayLook.BOARDED_DOOR -> {
                posts()
                plank(from - out * 0.9f, to + out * 0.7f, 0.12f, PLANK)
                plank(from + out * 0.9f, to - out * 0.7f, 0.12f, PLANK)
                for (nail in listOf(from - out * 0.7f, to + out * 0.5f, from + out * 0.7f, to - out * 0.5f)) drawCircle(OUTLINE, 1.3f * dp, between(nail, between(from, to, 0.5f), 0.12f))
            }
            WayLook.BROKEN_DOOR -> {
                plank(from, between(from, to, 0.28f) + out * 1.6f, 0.1f, DOOR)
                plank(to, between(to, from, 0.2f) + out * 1.9f, 0.1f, DOOR)
                plank(between(from, to, 0.5f) + out * 2.1f, between(from, to, 0.72f) + out * 2.6f, 0.08f, DOOR)
                posts()
            }
            WayLook.WINDOW -> {
                slab(0f, 1f, 0.08f, GLASS)
                drawLine(Color.White, between(from, to, 0.1f), between(from, to, 0.9f), 1.4f * dp, alpha = 0.6f)
            }
            WayLook.BROKEN_WINDOW -> {
                slab(0f, 0.14f, 0.08f, GLASS)
                slab(0.86f, 1f, 0.08f, GLASS)
                for ((start, end, side) in SHARDS) shape(
                    listOf(between(from, to, start) + out * side, between(from, to, end) + out * (side + 0.5f), between(from, to, (start + end) / 2) + out * (side + 1f)), GLASS,
                )
            }
        }
    }

    /** Planks with a dark gap around them, and a ring to lift them by. Where it leads [up], a ladder stands there instead. */
    private fun hatch(way: PlanWay, up: Boolean) = with(scope) {
        if (up) return ladder(way)
        val middle = Offset(way.spot.x + 0.5f, way.spot.y + 0.5f) + way.spot.inward() * 0.05f
        val half = Offset(0.36f, 0.36f)
        val area = Rect((middle - half).place(), (middle + half).place())
        box(area, rgb(0x17140F), 0.03f * square, raised = false)
        val lid = area.deflate(0.05f * square)
        val wide = lid.width / 4
        repeat(4) { index -> box(Rect(Offset(lid.left + index * wide, lid.top), Size(wide - 1.2f * dp, lid.height)), if (index % 2 == 0) DOOR else FRAME, 0.01f * square, raised = false) }
        for (y in listOf(0.2f, 0.8f)) drawLine(OUTLINE, Offset(lid.left, lid.top + lid.height * y), Offset(lid.right, lid.top + lid.height * y), 2.2f * dp)
        drawCircle(LIT_EDGE, 0.08f * square, area.center, style = Stroke(2.2f * dp))
        if (way.look == WayLook.BOARDED_DOOR) {
            for ((one, other) in listOf(area.topLeft to area.bottomRight, area.bottomLeft to area.topRight)) {
                drawLine(OUTLINE, one, other, 0.14f * square + 2.4f * dp)
                drawLine(PLANK, one, other, 0.14f * square)
            }
        }
    }

    private fun ladder(way: PlanWay) = with(scope) {
        val middle = Offset(way.spot.x + 0.5f, way.spot.y + 0.5f) + way.spot.inward() * 0.05f
        val (left, right) = middle.x - 0.24f to middle.x + 0.24f
        val (top, bottom) = middle.y - 0.4f to middle.y + 0.4f
        pool(middle.place(), 0.5f * square, Color.Black, 0.4f)
        for (x in listOf(left, right)) for ((color, wide) in listOf(OUTLINE to 0.13f, FRAME to 0.08f)) drawLine(color, Offset(x, top).place(), Offset(x, bottom).place(), wide * square)
        for (step in 0..4) for ((color, wide) in listOf(OUTLINE to 0.11f, PLANK to 0.06f)) (top + 0.08f + step * 0.16f).let { y -> drawLine(color, Offset(left, y).place(), Offset(right, y).place(), wide * square) }
        if (way.look == WayLook.BOARDED_DOOR) for ((one, other) in listOf(Offset(left, top) to Offset(right, bottom), Offset(left, bottom) to Offset(right, top))) {
            drawLine(OUTLINE, one.place(), other.place(), 0.14f * square + 2.4f * dp)
            drawLine(PLANK, one.place(), other.place(), 0.14f * square)
        }
    }

    private enum class Kind { TILE, BOARDS, CONCRETE, CARPET }

    private class Floor(val kind: Kind, one: Int, other: Int, val side: Float = 0.5f) {
        val one = rgb(one)
        val other = rgb(other)
    }

    companion object {
        /** Half of a wall, in squares. */
        const val THICK = 0.11f

        private val WALL = rgb(0x1B1C21)
        private val LIT_EDGE = rgb(0x5B5548)
        private val OUTLINE = rgb(0x25252A)
        private val UNSEEN_FLOOR = rgb(0x75726A)
        private val DIRT = rgb(0x32261A)
        private val BARK = rgb(0x28180C)
        private val SUN = rgb(0xFFE6BE)
        private val PALE = rgb(0xF0EBDD)
        private val FRAME = rgb(0xC39A64)
        private val DOOR = rgb(0x7A5636)
        private val PLANK = rgb(0xB99A6B)
        private val GLASS = rgb(0x9FB4BC)
        private val PANE = rgb(0xA9C8D2)
        private const val SHADOW = 0x8C0F0C0A.toInt()
        private val SHEEN = listOf(Color(0x38FFFAEB), Color(0x33140E0A))

        /** Along the window from and to, and how far each piece of glass lies in the room. */
        private val SHARDS = listOf(Triple(0.16f, 0.32f, 0.9f), Triple(0.4f, 0.5f, 1.7f), Triple(0.62f, 0.8f, 1.1f), Triple(0.3f, 0.38f, 2.4f))
        private val UNDER = rgb(0x5A5142)
        private val HOLE = rgb(0x17110B)
        private val BRICK = rgb(0x6E3A28)
        private val scraps = listOf(0xF0EBDD, 0xD8CFBB, 0xB99A6B, 0x7E9A94, 0xC9B38A).map(::rgb)

        private val WOODEN = Floor(Kind.BOARDS, 0xA9825A, 0, 0.3f)
        private val CONCRETE = Floor(Kind.CONCRETE, 0x9A978E, 0x7C7A73)
        private val WHITE_TILE = Floor(Kind.TILE, 0xDAD7CC, 0xC6C6BE, 0.4f)
        private val floors = mapOf(
            "room.entry_hall" to Floor(Kind.TILE, 0xCDB899, 0xB59C7A, 0.4f),
            "room.kitchen" to WHITE_TILE,
            "room.bathroom" to Floor(Kind.TILE, 0xC9D6D6, 0xA9BFC0, 0.33f),
            "room.break_room" to Floor(Kind.TILE, 0xD8CDB4, 0xB9BFB4),
            "room.storeroom" to Floor(Kind.BOARDS, 0x9C8460, 0, 0.3f),
            "room.stairwell" to CONCRETE,
            "room.cellar" to Floor(Kind.CONCRETE, 0x7E7364, 0x665C4E),
            "room.shop_floor" to Floor(Kind.TILE, 0xD9D2BF, 0xC4BFAE, 0.6f),
            "room.pharmacy_counter" to Floor(Kind.TILE, 0xD3DCD6, 0xB4C6BE),
            "room.workshop" to CONCRETE,
            "room.dining_room" to Floor(Kind.TILE, 0xA9B4A6, 0xE6DBC2),
            "room.waiting_room" to Floor(Kind.CARPET, 0x6F8088, 0x596971),
            "room.hallway" to Floor(Kind.TILE, 0xCBC6B6, 0xA9A79C),
            "room.exam_room" to Floor(Kind.TILE, 0xD6DEDA, 0xBCCBC6, 0.4f),
            "room.ward" to Floor(Kind.TILE, 0xCAD5CF, 0xB3C2BB),
            "room.classroom" to Floor(Kind.TILE, 0xD8C9A6, 0xC4B48F),
            "room.gym" to Floor(Kind.BOARDS, 0xC79A60, 0, 0.22f),
            "room.front_desk" to Floor(Kind.TILE, 0xBFC3C4, 0x9FA6AA, 0.6f),
            "room.squad_room" to Floor(Kind.CARPET, 0x5F6E7C, 0x4D5A67),
            "room.cells" to CONCRETE,
            "room.evidence_room" to Floor(Kind.CONCRETE, 0x8D9090, 0x6F7474),
            "room.nave" to Floor(Kind.TILE, 0xB9AD98, 0xA3967F, 0.7f),
            "room.lobby" to Floor(Kind.TILE, 0xC8BCA6, 0x8E7F6C, 0.7f),
            "room.open_office" to Floor(Kind.CARPET, 0x7A8288, 0x666E75),
            "room.meeting_room" to Floor(Kind.CARPET, 0x6C7A74, 0x5A6862),
            "room.banking_hall" to Floor(Kind.TILE, 0xD6CFC0, 0x9AA39C, 0.8f),
            "room.vault" to Floor(Kind.CONCRETE, 0x83888B, 0x666C70),
            "room.guard_room" to Floor(Kind.TILE, 0xB4B7B4, 0x9A9E9C),
            "room.corridor" to Floor(Kind.CARPET, 0x7C4038, 0xA8875A),
            "room.guest_room" to Floor(Kind.CARPET, 0x8A7A66, 0x766753),
            "room.linen_room" to WHITE_TILE,
            "room.sales_floor" to Floor(Kind.TILE, 0xDDD3C4, 0xCBBFAE, 0.8f),
            "room.fitting_rooms" to Floor(Kind.CARPET, 0x8C7486, 0x786173),
            "room.loading_bay" to Floor(Kind.CONCRETE, 0x8E8A80, 0x6C685F),
            "room.freight_floor" to Floor(Kind.CONCRETE, 0x858178, 0x605C54),
            "room.barn_floor" to Floor(Kind.BOARDS, 0x9A7748, 0, 0.4f),
            "room.stalls" to Floor(Kind.CONCRETE, 0x9C8452, 0x7E683C),
            "room.tack_room" to WOODEN,
            "room.hayloft" to Floor(Kind.BOARDS, 0xB8954E, 0, 0.35f),
        )
        private val rugs = mapOf(
            "room.living_room" to rgb(0x7D6A56), "room.bedroom" to rgb(0x6A7A70), "room.office" to rgb(0x5F6E7C), "room.nave" to rgb(0x5E4A66), "room.vestry" to rgb(0x5E4A66), "room.guest_room" to rgb(0x5E4A4A), "room.lobby" to rgb(0x7C4038),
        )
    }
}

internal fun rgb(color: Int) = Color(0xFF000000.toInt() or color)
