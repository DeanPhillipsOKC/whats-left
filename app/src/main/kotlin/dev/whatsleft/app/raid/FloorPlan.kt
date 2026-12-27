package dev.whatsleft.app.raid

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import dev.whatsleft.model.Area
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot
import kotlin.random.Random

/** The building from above, in the Wash style. */
@Composable
fun FloorPlan(plan: PlanView, modifier: Modifier = Modifier) {
    // Enough for every name in every size the layout tries, so a tap measures almost nothing.
    val text = rememberTextMeasurer(cacheSize = 128)
    val inks = inks()
    val here = plan.rooms.first { it.here }.name
    val furniture = remember(plan.rooms.map { it.area to it.type }, plan.ways.map { it.spot }) {
        plan.rooms.associate { it.area to furnish(it, plan.ways.map(PlanWay::spot)) }
    }
    // On a layer of its own, so that nothing else on the screen makes it draw again.
    Canvas(modifier.graphicsLayer().semantics { contentDescription = "Floor plan. You are in the $here." }) {
        val measure = Measure { name, size, bold -> text.measure(name, nameStyle(size, bold)).size.let { Size(it.width.toFloat(), it.height.toFloat()) } }
        PlanPen(this, text, PlanLayout(plan, size, density, measure), inks).draw(plan, furniture)
    }
}

private fun nameStyle(size: Int, bold: Boolean) = TextStyle(
    fontSize = size.sp,
    lineHeight = size.sp,
    fontFamily = Newsreader,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
    fontStyle = if (bold) FontStyle.Normal else FontStyle.Italic,
    textAlign = TextAlign.Center,
)

private class PlanPen(
    private val scope: DrawScope,
    private val text: TextMeasurer,
    private val layout: PlanLayout,
    private val inks: Inks,
) {
    private val dp = scope.density

    fun draw(plan: PlanView, furniture: Map<Area, List<Shape>>) {
        unseen(Area(0, 0, plan.width, plan.height))
        for (room in plan.rooms) {
            floor(room)
            furniture[room.area]?.let { furniture(room, it) }
        }
        walls(plan)
        plan.ways.forEach(::way)
        layout.names.forEach(::pointer)
        layout.dead.forEach(::heading)
        for (letter in layout.letters) {
            scope.shape(ring(letter.at, layout.letterRadius), inks.ink)
            letter(letter.label, letter.at, inks.paper)
        }
        layout.dead.forEach(::dead)
        survivor()
        layout.names.forEach(::name)
    }

    /** The whole building can be seen from the street, but not what is in it. */
    private fun unseen(building: Area) = with(scope) {
        val hand = Hand(building.hashCode())
        val area = layout.screen(building)
        blot(hand, area.corners(), inks.sink, 0.34f, 3 * dp)
        inside(area) { repeat(12) { pool(hand.pointIn(area), (15 + hand.share() * 35) * dp, inks.sink, 0.35f) } }
        brush(hand, area.corners() + area.topLeft, 1.2f * dp, inks.tone, 0.6f, ends = 1f)
    }

    private fun floor(room: PlanRoom) = with(scope) {
        val hand = Hand(room.area.hashCode())
        val area = layout.screen(room.area)
        drawRect(inks.floor, area.topLeft, area.size)
        inside(area) {
            if (room.search != SearchState.UNTOUCHED) {
                val careful = room.search == SearchState.SEARCHED_CAREFULLY
                blot(hand, area.corners(), inks.sink, if (careful) 0.44f else 0.2f)
                repeat(5) { pool(hand.pointIn(area), (14 + hand.share() * 22) * dp, inks.sink, if (careful) 0.3f else 0.16f) }
            }
            // The lamp shines on top of the gray, so the room you are in always stands out.
            if (room.here) pool(area.center, maxOf(area.width, area.height) * 0.8f, inks.lamp, 0.95f)
        }
    }

    private fun furniture(room: PlanRoom, shapes: List<Shape>) = with(scope) {
        val hand = Hand(room.area.hashCode() + 1)
        fun Offset.place() = layout.corner + this * layout.square
        for (shape in shapes) {
            when (shape) {
                is Shape.Block -> {
                    val area = Rect(shape.area.topLeft.place(), shape.area.bottomRight.place())
                    shape(hand.shake(area.corners(), 0.5f * dp, 9 * dp, closed = true), inks.tone, 0.5f)
                    brush(hand, listOf(area.topRight, area.bottomRight, area.bottomLeft), 1.3f * dp, inks.ink, 0.65f)
                }
                is Shape.Round -> {
                    val edge = ring(shape.center.place(), shape.radius * layout.square, 12)
                    shape(edge, inks.tone, 0.5f)
                    brush(hand, edge.take(8), 1.2f * dp, inks.ink, 0.65f, ends = 0.3f)
                }
                is Shape.Line -> brush(hand, listOf(shape.from.place(), shape.to.place()), 1.2f * dp, inks.ink, 0.6f)
            }
        }
    }

    /**
     * Every edge of a seen room once, broken where a way is. The brush swells by place along the wall and not in the
     * order of drawing, so a wall that gets longer when a room is found keeps the shape it had.
     */
    private fun walls(plan: PlanView) {
        val edges = mutableMapOf<WallLine, MutableSet<Int>>()
        for (room in plan.rooms.map { it.area }) {
            for (x in room.x until room.x + room.width) {
                for (y in listOf(room.y, room.y + room.height)) edges.getOrPut(WallLine(true, y)) { sortedSetOf() } += x
            }
            for (y in room.y until room.y + room.height) {
                for (x in listOf(room.x, room.x + room.width)) edges.getOrPut(WallLine(false, x)) { sortedSetOf() } += y
            }
        }
        val gaps = plan.ways.map { it.spot.edge() }.toSet()
        for ((line, squares) in edges) {
            var from: Int? = null
            for (square in squares) {
                from = from ?: (square * PARTS)
                if (line to square in gaps) {
                    wall(line, from, square * PARTS + GAP_START)
                    from = square * PARTS + GAP_END
                }
                if (square + 1 !in squares) {
                    wall(line, from, (square + 1) * PARTS)
                    from = null
                }
            }
        }
    }

    private fun wall(line: WallLine, from: Int, to: Int) = with(scope) {
        fun place(part: Int): Offset {
            val along = part * layout.square / PARTS
            val across = line.at * layout.square
            return layout.corner + if (line.level) Offset(along, across) else Offset(across, along)
        }
        val parts = (listOf(from) + ((from / STEP + 1) * STEP until to step STEP) + to)
        fun random(index: Int) = Random((line.hashCode() * 31 + parts[index]) * 31)
        val points = parts.map(::place)
        stroke(points, inks.tone, 0.26f) { index -> random(index).run { swell(7f, 0.4f) to swell(7f, 0.4f) } }
        // Round off the ends, so that corners meet.
        for (end in listOf(points.first(), points.last())) drawCircle(inks.ink, 1.5f * dp, end)
        stroke(points, inks.ink) { index ->
            random(index).run {
                repeat(2) { nextFloat() }
                swell(3.7f, 0.35f) to swell(3.7f, 0.35f)
            }
        }
    }

    private fun Random.swell(width: Float, rough: Float) = width * dp * (1 + (nextFloat() - 0.5f) * 2 * rough)

    private fun way(way: PlanWay) = with(scope) {
        // Not hashCode: that of an enum such as the side changes every time the app starts.
        val hand = Hand(way.spot.run { (x * 31 + y) * 31 + side.ordinal })
        val (start, end) = layout.gap(way.spot)
        val across = way.spot.inward() * (4 * dp)
        fun bar(from: Offset, to: Offset, width: Float, color: Color) {
            brush(hand, listOf(from, to), width * 2.2f * dp, color, 0.25f, rough = 0.4f)
            brush(hand, listOf(from, to), width * dp, color)
        }
        when (way.look) {
            WayLook.OPEN_DOOR -> for (post in listOf(start, end)) bar(post - across, post + across, 2.6f, inks.ink)
            WayLook.LOCKED_DOOR -> bar(start, end, 4.6f, inks.danger)
            WayLook.BRACED_DOOR -> {
                bar(start, end, 4.6f, inks.danger)
                bar(start - across * 1.3f, end + across * 1.3f, 2.4f, inks.danger)
                bar(start + across * 1.3f, end - across * 1.3f, 2.4f, inks.danger)
            }
            // Planks nailed across an open doorway. In ink, because the survivor can take them down.
            WayLook.BOARDED_DOOR -> {
                for (post in listOf(start, end)) bar(post - across, post + across, 2.6f, inks.ink)
                bar(start - across * 1.3f, end + across * 1.3f, 3f, inks.ink)
                bar(start + across * 1.3f, end - across * 1.3f, 3f, inks.ink)
            }
            // What is left of the door hangs into the room from both sides.
            WayLook.BROKEN_DOOR -> {
                bar(start, between(start, end, 0.25f) + across * 1.3f, 2.6f, inks.ink)
                bar(end, between(end, start, 0.25f) - across * 1.3f, 2.6f, inks.ink)
            }
            WayLook.WINDOW -> for (side in listOf(-0.5f, 0.5f)) bar(start + across * side, end + across * side, 1.2f, inks.ink)
            WayLook.BROKEN_WINDOW -> for ((from, to, side) in SHARDS) {
                bar(between(start, end, from), between(start, end, to) + across * side, 1.7f, inks.ink)
            }
        }
    }

    private fun pointer(name: NameSpot) = with(scope) {
        val (from, to) = name.pointer ?: return@with
        drawLine(inks.paper, from, to, 3 * dp, alpha = 0.7f)
        brush(Hand(name.room.area.hashCode()), listOf(from, to), 1.2f * dp, inks.ink, 0.9f)
        drawCircle(inks.ink, 2 * dp, to)
    }

    private fun heading(dead: DeadSpot) = with(scope) {
        val door = layout.middle(dead.enemy.heading ?: return@with)
        val along = (door - dead.at).unit()
        val from = dead.at + along * dead.radius
        val tip = door + along * (3 * dp)
        dashes(from, tip - along * (5 * dp), 2 * dp, inks.danger, 4 * dp, 3 * dp)
        val back = tip - along * (7 * dp)
        shape(listOf(tip, back + along.sideways() * (4 * dp), back - along.sideways() * (4 * dp)), inks.danger)
    }

    /** Those awake are filled in, and those asleep are only an outline. */
    private fun dead(dead: DeadSpot) = with(scope) {
        val hand = Hand(dead.enemy.label.hashCode())
        val edge = ring(dead.at, dead.radius)
        if (dead.enemy.awake) {
            shape(edge, inks.danger)
        } else {
            shape(edge, inks.paper)
            val line = ring(dead.at, dead.radius - 0.8f * dp)
            brush(hand, line + line.first(), 1.8f * dp, inks.danger, ends = 0.8f, step = 3 * dp)
        }
        letter(dead.enemy.label, dead.at, if (dead.enemy.awake) inks.paper else inks.danger, small = dead.radius < 6.5f * dp)
    }

    private fun survivor() = with(scope) {
        val (at, radius) = layout.survivor
        shape(ring(at, radius), inks.paper)
        val line = ring(at, radius - 1.2f * dp)
        brush(Hand(0), line + line.first(), 2.2f * dp, inks.ink, ends = 0.8f, step = 3 * dp)
        drawCircle(inks.ink, radius * 0.35f, at)
    }

    private fun name(name: NameSpot) = with(scope) {
        val drawn = text.measure(name.text, nameStyle(name.size, name.room.here))
        // Paper around the letters keeps them readable on gray and over furniture.
        if (name.pointer == null) {
            drawText(drawn, inks.floor, name.area.topLeft, alpha = 0.85f, drawStyle = haloStroke(4 * dp))
        }
        // Without a style of its own, it would keep the one of the halo.
        drawText(drawn, inks.ink, name.area.topLeft, drawStyle = Fill)
    }

    private fun letter(letter: String, at: Offset, color: Color, small: Boolean = false) = with(scope) {
        val style = TextStyle(fontSize = if (small) 9.sp else 11.sp, fontWeight = FontWeight.Bold)
        val drawn = text.measure(letter, style)
        drawText(drawn, color, at - Offset(drawn.size.width / 2f, drawn.size.height / 2f))
    }

    private companion object {
        /** Walls are measured in twentieths of a square, so that the ends of a gap fall on a whole number. */
        const val PARTS = 20
        const val GAP_START = (PlanLayout.GAP_START * PARTS).toInt()
        const val GAP_END = (PlanLayout.GAP_END * PARTS).toInt()
        const val STEP = 5

        /** Along the window from and to, and how far each piece of glass sticks out. */
        val SHARDS = listOf(Triple(0f, 0.22f, 0.5f), Triple(0.36f, 0.5f, -0.7f), Triple(0.62f, 0.7f, 0.7f), Triple(0.84f, 1f, -0.5f))
    }
}

/** A line of the grid that walls can be on. */
private data class WallLine(val level: Boolean, val at: Int)

private fun WallSpot.edge(): Pair<WallLine, Int> = when (side) {
    Side.TOP -> WallLine(true, y) to x
    Side.BOTTOM -> WallLine(true, y + 1) to x
    Side.LEFT -> WallLine(false, x) to y
    Side.RIGHT -> WallLine(false, x + 1) to y
}
