package dev.whatsleft.engine.walking

import dev.whatsleft.model.POINTS_PER_STEP
import dev.whatsleft.model.Place

/**
 * Everywhere that somebody can walk to [from] one place, by the shortest way.
 * Lengths are in tenths of a point, so that a slanted way counts for what it is without any fractions.
 */
class Ways internal constructor(private val ground: Ground, val from: Place, private val lengths: IntArray, private val before: IntArray, private val reached: IntArray) {
    /** The nearest first, [from] included. */
    val places: List<Place> by lazy { reached.map(ground::placeAt) }

    operator fun contains(place: Place): Boolean = lengthTo(place) != null

    /** Null means that nobody gets there. */
    fun lengthTo(place: Place): Int? = if (ground.isInside(place)) lengths[ground.indexOf(place)].takeIf { it != FAR } else null

    /** From the first place after [from] up to [place]. */
    fun pathTo(place: Place): List<Place> {
        require(place in this) { "There is no way to $place" }
        return generateSequence(ground.indexOf(place)) { before[it].takeIf { index -> index >= 0 } }.map(ground::placeAt).toList().dropLast(1).asReversed()
    }

    /** The nearest place where [isGood], with the same one every time when there are several. */
    fun nearest(isGood: (Place) -> Boolean): Place? = reached.firstOrNull { isGood(ground.placeAt(it)) }?.let(ground::placeAt)

    /** How far on the way to [place] somebody comes who walks no longer than [length]. */
    fun along(place: Place, length: Int): Place = pathTo(place).lastOrNull { lengthTo(it)!! <= length } ?: from

    internal companion object {
        const val FAR = Int.MAX_VALUE
    }
}

/** The length of so many steps in a straight line. */
fun steps(count: Int): Int = count * POINTS_PER_STEP * STRAIGHT

/** All ways [from] here that are no longer than [atMost], around [others] who stand in them. Whoever starts too close to somebody can walk away. */
fun Ground.waysFrom(from: Place, others: Collection<Place> = emptyList(), atMost: Int = Int.MAX_VALUE - LADDER): Ways {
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
    // One list for each length that can still come up. No single move is longer than a ladder.
    val waiting = Array(LADDER + 1) { ArrayDeque<Int>() }
    var left = 1
    val start = indexOf(from)
    lengths[start] = 0
    waiting[0] += start
    fun goTo(next: Int, by: Int, length: Int) {
        if (length > atMost || !fits(next) || shut[next] || length >= lengths[next]) return
        lengths[next] = length
        before[next] = by
        waiting[length % waiting.size] += next
        left++
    }
    var length = 0
    while (left > 0) {
        val list = waiting[length % waiting.size]
        while (list.isNotEmpty()) {
            val at = list.removeFirst()
            left--
            if (done[at] || lengths[at] != length) continue
            done[at] = true
            reached[count++] = at
            val (x, y) = at % columns to at / columns % rows
            for ((move, along) in MOVES.withIndex()) {
                val (dx, dy) = along
                if (x + dx in 0..<columns && y + dy in 0..<rows) goTo(at + dy * columns + dx, at, length + if (move < 4) STRAIGHT else SLANTED)
            }
            ladderFrom(at)?.let { goTo(it, at, length + LADDER) }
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

/** The straight ones first, so that a path has no needless corners. */
private val MOVES = listOf(0 to -1, 1 to 0, 0 to 1, -1 to 0, 1 to -1, 1 to 1, -1 to 1, -1 to -1)
