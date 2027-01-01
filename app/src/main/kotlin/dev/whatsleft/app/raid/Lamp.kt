package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** A straight piece of wall between two openings, in squares. */
internal data class Wall(val from: Offset, val to: Offset, val isGlass: Boolean = false) {
    val level get() = from.y == to.y
}

/** Half of an opening, in squares. */
internal const val OPENING = 0.4f

/** Every wall of a seen room once, broken where a way is. */
internal fun walls(plan: PlanView): List<Wall> {
    // Level or not, and at which line of the grid, to the squares along it.
    val edges = mutableMapOf<Pair<Boolean, Int>, MutableSet<Int>>()
    for (room in plan.rooms.map { it.area }) {
        for (x in room.x until room.x + room.width) for (y in listOf(room.y, room.y + room.height)) edges.getOrPut(true to y) { sortedSetOf() } += x
        for (y in room.y until room.y + room.height) for (x in listOf(room.x, room.x + room.width)) edges.getOrPut(false to x) { sortedSetOf() } += y
    }
    val gaps = plan.ways.filterNot { it.hatch }.map { it.spot.edge() }.toSet()
    return buildList {
        for ((line, squares) in edges) {
            var isGlass = false
            fun add(from: Float, to: Float) {
                if (from < to) add(if (line.first) Wall(Offset(from, line.second.toFloat()), Offset(to, line.second.toFloat()), isGlass) else Wall(Offset(line.second.toFloat(), from), Offset(line.second.toFloat(), to), isGlass))
            }
            var from: Float? = null
            for (square in squares) {
                val glass = plan.isGlass(line.first, line.second, square)
                if (glass != isGlass) {
                    from?.let { add(it, square.toFloat()) }
                    from = null
                    isGlass = glass
                }
                val start = from ?: square.toFloat()
                from = start
                if (line to square in gaps) {
                    add(start, square + 0.5f - OPENING)
                    from = square + 0.5f + OPENING
                }
                if (square + 1 !in squares) {
                    add(from, square + 1f)
                    from = null
                }
            }
        }
    }
}

/** Rooms of glass are on both sides of this square of the wall. */
private fun PlanView.isGlass(level: Boolean, line: Int, square: Int): Boolean = glass.isNotEmpty() && listOf(line - 1, line).all { side ->
    val (x, y) = if (level) square to side else side to square
    rooms.any { it.type in glass && it.area.run { x in this.x..<this.x + width && y in this.y..<this.y + height } }
}

private fun WallSpot.edge(): Pair<Pair<Boolean, Int>, Int> = when (side) {
    Side.TOP -> (true to y) to x
    Side.BOTTOM -> (true to y + 1) to x
    Side.LEFT -> (false to x) to y
    Side.RIGHT -> (false to x + 1) to y
}

/** The opening itself, in squares. */
internal fun WallSpot.opening(): Wall = edge().let { (line, square) ->
    val (level, at) = line
    val (from, to) = square + 0.5f - OPENING to square + 0.5f + OPENING
    if (level) Wall(Offset(from, at.toFloat()), Offset(to, at.toFloat())) else Wall(Offset(at.toFloat(), from), Offset(at.toFloat(), to))
}

/** What the light of the lamp runs into. */
internal class Shade private constructor(
    /** Openings into rooms nobody has seen. Light falls a little way in, onto bare floor. */
    val curtains: List<Wall>,
    val solid: List<Wall>,
) {
    fun with(curtain: Wall) = Shade(curtains + curtain, solid)

    companion object {
        operator fun invoke(plan: PlanView): Shade {
            val ways = plan.ways.filterNot { it.hatch }
            val open = ways.filter { it.look == WayLook.OPEN_DOOR || it.look == WayLook.BROKEN_DOOR }
            fun PlanWay.sides() = listOf(spot.inward(), spot.inward() * -1f).map { Offset(spot.x + 0.5f, spot.y + 0.5f) + spot.inward() * -0.5f + it * 0.5f }
            fun seen(at: Offset) = plan.rooms.any { it.area.run { at.x > x && at.x < x + width && at.y > y && at.y < y + height } }
            fun inside(at: Offset) = at.x > 0 && at.y > 0 && at.x < plan.width && at.y < plan.height
            val curtains = open.filter { way -> way.sides().let { it.all(::inside) && !it.all(::seen) } }.map { it.spot.opening() }
            // No light leaves the building, so that nobody outside sees it.
            val solid = walls(plan).filterNot { it.isGlass } + ways.filter { way -> way !in open || !way.sides().all(::inside) }.map { it.spot.opening() }
            return Shade(curtains, solid)
        }
    }
}

/** What a lamp at [from] lights: the corners of one shape, in squares. Light goes [beyond] squares through a curtain. */
internal fun beam(from: Offset, shade: Shade, beyond: (Wall) -> Float): List<Offset> {
    val corners = (shade.solid + shade.curtains).flatMap { listOf(it.from, it.to) }.map { atan2(it.y - from.y, it.x - from.x) }
    val angles = corners.flatMap { listOf(it - NARROW, it, it + NARROW) } + List(ROUND) { (it / ROUND.toFloat() * 2 - 1) * PI.toFloat() }
    val curtains = shade.curtains.map { it to beyond(it) }
    return angles.sorted().map { angle ->
        val way = Offset(cos(angle), sin(angle))
        var far = shade.solid.minOfOrNull { it.hit(from, way) }?.coerceAtMost(DARKNESS) ?: DARKNESS
        // As far as the lit face of the wall.
        far += LIP
        for ((curtain, more) in curtains) far = minOf(far, curtain.hit(from, way) + more)
        from + way * far
    }
}

/** How far it is to this wall, or [DARKNESS] when the light misses it. */
private fun Wall.hit(at: Offset, way: Offset): Float {
    val (move, gap) = if (level) way.y to from.y - at.y else way.x to from.x - at.x
    if (abs(move) < 1e-6f) return DARKNESS
    val far = gap / move
    if (far <= 0f) return DARKNESS
    val along = if (level) at.x + way.x * far else at.y + way.y * far
    val (start, end) = if (level) from.x to to.x else from.y to to.y
    return if (along >= start - 0.02f && along <= end + 0.02f) far else DARKNESS
}

private const val DARKNESS = 12f
private const val LIP = 0.13f
private const val NARROW = 0.0015f
private const val ROUND = 96
