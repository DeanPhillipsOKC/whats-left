package dev.whatsleft.engine.walking

import dev.whatsleft.model.POINTS_PER_STEP
import dev.whatsleft.model.Place

/**
 * Everywhere that somebody can walk to [from] one place, by the shortest way.
 * Lengths are in tenths of a point, so that a slanted way counts for what it is without any fractions.
 */
class Ways internal constructor(private val map: PointMap, val from: Place, private val lengths: IntArray, private val before: IntArray, private val reached: IntArray) {
    /** The nearest first, [from] included. */
    val places: List<Place> by lazy { reached.map(map::placeAt) }

    operator fun contains(place: Place): Boolean = lengthTo(place) != null

    /** Null means that nobody gets there. */
    fun lengthTo(place: Place): Int? = if (map.isInside(place)) lengths[map.indexOf(place)].takeIf { it != FAR } else null

    /** From the first place after [from] up to [place]. */
    fun pathTo(place: Place): List<Place> {
        require(place in this) { "There is no way to $place" }
        return generateSequence(map.indexOf(place)) { before[it].takeIf { index -> index >= 0 } }.map(map::placeAt).toList().dropLast(1).asReversed()
    }

    /** The nearest place where [isGood], with the same one every time when there are several. */
    fun nearest(isGood: (Place) -> Boolean): Place? = reached.firstOrNull { isGood(map.placeAt(it)) }?.let(map::placeAt)

    /** How far on the way to [place] somebody comes who walks no longer than [length]. */
    fun along(place: Place, length: Int): Place = pathTo(place).lastOrNull { lengthTo(it)!! <= length } ?: from

    internal companion object {
        const val FAR = Int.MAX_VALUE
    }
}

/** The length of so many steps in a straight line. */
fun steps(count: Int): Int = stepsOf(count * POINTS_PER_STEP)

/** The length of so many [points] in a straight line. */
fun stepsOf(points: Int): Int = points * STRAIGHT

/** All ways [from] here that are no longer than [atMost], around [others] who stand in them. Whoever starts too close to somebody can walk away. */
fun Ground.waysFrom(from: Place, others: Collection<Place> = emptyList(), atMost: Int = FARTHEST): Ways =
    others.toSet().let { around -> map.waysFor(Walk(from, around, atMost)) { map.findWays(from, around, atMost) } }

/**
 * The same, but it only looks around until somebody could touch [goal]. So the nearest place for that is in here with the way to it,
 * and not much more. When there is none, it is everywhere they get to.
 */
internal fun Ground.waysToTouch(goal: Place, from: Place, others: Collection<Place> = emptyList()): Ways =
    others.toSet().let { around -> map.waysFor(Walk(from, around, FARTHEST, goal)) { map.findWays(from, around, FARTHEST) { canTouch(map.placeAt(it), goal) } } }

private fun PointMap.findWays(from: Place, others: Set<Place>, atMost: Int, isEnough: (Int) -> Boolean = { false }): Ways {
    val shut = BooleanArray(size)
    for (other in others) {
        // Whoever is too close already may stay so, but comes no closer.
        val least = minOf(Ground.CLOSEST, from.squaredTo(other))
        for (y in other.y - CROWDED..other.y + CROWDED) for (x in other.x - CROWDED..other.x + CROWDED) {
            val near = Place(x, y, other.below)
            if (isInside(near) && near.squaredTo(other) < least) shut[indexOf(near)] = true
        }
    }
    val lengths = IntArray(size) { Ways.FAR }
    val before = IntArray(size) { -1 }
    val done = BooleanArray(size)
    val reached = IntArray(size)
    var count = 0
    // One line of points for each length that can still come up. No single move is longer than a ladder.
    val lines = LADDER + 1
    val first = IntArray(lines) { -1 }
    val last = IntArray(lines) { -1 }
    var points = IntArray(size)
    var next = IntArray(size)
    var added = 0
    var left = 0
    fun goTo(point: Int, by: Int, length: Int) {
        if (length > atMost || length >= lengths[point] || by >= 0 && (!fits[point] || shut[point])) return
        lengths[point] = length
        before[point] = by
        if (added == points.size) {
            points = points.copyOf(2 * added)
            next = next.copyOf(2 * added)
        }
        points[added] = point
        next[added] = -1
        val line = length % lines
        if (first[line] < 0) first[line] = added else next[last[line]] = added
        last[line] = added++
        left++
    }
    goTo(indexOf(from), by = -1, length = 0)
    var length = 0
    while (left > 0) {
        val line = length % lines
        while (first[line] >= 0) {
            val at = points[first[line]]
            first[line] = next[first[line]]
            left--
            if (done[at] || lengths[at] != length) continue
            done[at] = true
            reached[count++] = at
            if (isEnough(at)) return Ways(this, from, lengths, before, reached.copyOf(count))
            val x = at % columns
            val y = at / columns % rows
            for (move in MOVES_X.indices) {
                val toX = x + MOVES_X[move]
                val toY = y + MOVES_Y[move]
                if (toX in 0..<columns && toY in 0..<rows) goTo(at + MOVES_Y[move] * columns + MOVES_X[move], at, length + if (move < 4) STRAIGHT else SLANTED)
            }
            if (ladders[at] >= 0) goTo(ladders[at], at, length + LADDER)
        }
        length++
    }
    return Ways(this, from, lengths, before, reached.copyOf(count))
}

/** Whether somebody can stand here, next to [others]. */
fun Ground.isFree(place: Place, others: Collection<Place>): Boolean = fits(place) && others.none { it.squaredTo(place) < Ground.CLOSEST }

/** Further away than this along one side, nobody is too close. */
private const val CROWDED = 3

private const val STRAIGHT = 10
private const val SLANTED = 14

/** Up or down takes as long as one step. */
private const val LADDER = POINTS_PER_STEP * STRAIGHT

/** As good as any length. */
private const val FARTHEST = Int.MAX_VALUE - LADDER

/** The straight ones first, so that a path has no needless corners. */
private val MOVES_X = intArrayOf(0, 1, 0, -1, 1, 1, -1, -1)
private val MOVES_Y = intArrayOf(-1, 0, 1, 0, -1, 1, 1, -1)
