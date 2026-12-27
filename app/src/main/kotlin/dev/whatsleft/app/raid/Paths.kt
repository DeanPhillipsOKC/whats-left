package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.util.PriorityQueue
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Where somebody stands to search something, and the middle of what they search. */
internal data class Stop(val at: Offset, val target: Offset)

/** The floor of one room, for somebody who walks around the furniture and not over it. All in pixels. */
internal class Paths(private val room: Rect, private val things: List<Rect>, private val radius: Float) {
    private val step = maxOf(radius / 3, 1f)
    private val columns = ceil(room.width / step).toInt().coerceAtLeast(1)
    private val rows = ceil(room.height / step).toInt().coerceAtLeast(1)
    private val size get() = (columns + 1) * (rows + 1)

    /** Elbows go over the edge of a table, but feet don't. */
    private val near = things.map { it.inflate(radius * 0.55f) }
    private val shut = BooleanArray(size) { index -> at(index).let { at -> near.any { it.contains(at) } } }

    private fun at(index: Int) = Offset(room.left + (index % (columns + 1)) * room.width / columns, room.top + (index / (columns + 1)) * room.height / rows)

    private fun index(at: Offset): Int {
        val column = ((at.x - room.left) / room.width * columns).roundToInt().coerceIn(0, columns)
        val row = ((at.y - room.top) / room.height * rows).roundToInt().coerceIn(0, rows)
        return row * (columns + 1) + column
    }

    private class Reach(val far: FloatArray, val by: IntArray)

    /** How far it is from here to everywhere. Getting out from between chairs is possible, but slow. */
    private fun reach(from: Offset): Reach {
        val reach = Reach(FloatArray(size) { Float.MAX_VALUE }, IntArray(size) { -1 })
        val open = PriorityQueue<Pair<Float, Int>>(compareBy { it.first })
        val start = index(from)
        reach.far[start] = 0f
        open += 0f to start
        while (open.isNotEmpty()) {
            val (far, here) = open.poll()!!
            if (far > reach.far[here]) continue
            val (column, row) = here % (columns + 1) to here / (columns + 1)
            for (down in -1..1) for (right in -1..1) {
                if ((down == 0 && right == 0) || column + right !in 0..columns || row + down !in 0..rows) continue
                val next = (row + down) * (columns + 1) + column + right
                val cost = far + (if (down != 0 && right != 0) DIAGONAL else 1f) * if (shut[next]) SQUEEZE else 1f
                if (cost < reach.far[next]) {
                    reach.far[next] = cost
                    reach.by[next] = here
                    open += cost to next
                }
            }
        }
        return reach
    }

    private fun isClear(from: Offset, to: Offset) = near.none { crosses(from, to, it) }

    /** The corners of a way from one place to another, with both of them. */
    fun route(from: Offset, to: Offset): List<Offset> {
        if (isClear(from, to)) return listOf(from, to)
        val by = reach(from).by
        val back = generateSequence(index(to)) { by[it].takeIf { it >= 0 } }.map(::at).toList().asReversed()
        val points = listOf(from) + back.drop(1).dropLast(1) + to
        // Straight on for as long as nothing is in the way.
        val corners = mutableListOf(from)
        var index = 0
        while (index < points.lastIndex) {
            index = (points.lastIndex downTo index + 2).firstOrNull { isClear(points[index], points[it]) } ?: (index + 1)
            corners += points[index]
        }
        return corners
    }

    /** What to search next to each other, from [from] on: furniture, and a corner of the room when there is not enough of it. */
    fun stops(from: Offset, count: Int): List<Stop> {
        val stops = mutableListOf<Stop>()
        val left = things.toMutableList()
        val corners = room.corners().map { Rect(it, 0.1f) }.toMutableList()
        while (stops.size < count) {
            val here = stops.lastOrNull()?.at ?: from
            val far = reach(here).far
            fun best(places: List<Rect>, apart: Float) = places.mapNotNull { thing ->
                (0 until size).filter { index ->
                    !shut[index] && at(index).let { at -> (at - at.within(thing)).getDistance() < radius * 1.5f && stops.none { (it.at - at).getDistance() < apart } }
                }.minByOrNull { index -> far[index] + (at(index) - at(index).within(thing)).getDistance() / step }?.let { thing to it }
            }.minByOrNull { (_, index) -> far[index] }
            val (thing, index) = APART.firstNotNullOfOrNull { apart -> best(left, radius * apart) ?: best(corners, radius * apart) }
                ?: return stops.ifEmpty { listOf(Stop(from, from + Offset(radius, 0f))) }
            left -= thing
            corners -= thing
            val at = at(index)
            // As far in as an arm reaches.
            val edge = at.within(thing)
            val inside = thing.center - edge
            stops += Stop(at, edge + inside * minOf(1f, radius * 1.2f / maxOf(inside.getDistance(), 0.01f)))
        }
        return stops
    }

    private companion object {
        val DIAGONAL = sqrt(2f)
        const val SQUEEZE = 40f

        /** Two stops are this many times their own size apart, or less in a small room. */
        val APART = listOf(2f, 1.2f, 0.8f, 0f)
    }
}
