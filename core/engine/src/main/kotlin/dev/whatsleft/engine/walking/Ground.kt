package dev.whatsleft.engine.walking

import dev.whatsleft.model.BODY
import dev.whatsleft.model.Box
import dev.whatsleft.model.Building
import dev.whatsleft.model.FurnitureId
import dev.whatsleft.model.POINTS_PER_SQUARE
import dev.whatsleft.model.Passage
import dev.whatsleft.model.Place
import dev.whatsleft.model.Room
import dev.whatsleft.model.Side
import dev.whatsleft.model.WALL
import dev.whatsleft.model.WallSpot
import dev.whatsleft.model.box
import dev.whatsleft.model.doorstep
import dev.whatsleft.model.square
import kotlin.math.abs
import kotlin.math.max

/**
 * Where a body fits in a [building], and what a hand or a look goes through. It knows nothing about who is there.
 * Only [open] passages let anybody or anything through, and only furniture that is [high] hides what is behind it.
 */
class Ground(private val building: Building, high: (FurnitureId) -> Boolean, open: (Passage) -> Boolean) {
    internal val columns = building.rooms.maxOf { it.area.x + it.area.width } * POINTS_PER_SQUARE + 1
    internal val rows = building.rooms.maxOf { it.area.y + it.area.height } * POINTS_PER_SQUARE + 1
    private val level = columns * rows

    /** For each point, whether the middle of somebody can be there. */
    private val fits = BooleanArray(level * LEVELS)

    /** For each point, whether a hand gets through it, and a look. */
    private val clear = BooleanArray(level * LEVELS)
    private val airy = BooleanArray(level * LEVELS)

    /** Both ends of the ladder of each door in the floor that is open. */
    private val ladders = mutableMapOf<Int, Int>()

    internal val size get() = fits.size

    init {
        for (room in building.rooms) {
            val (floor, below) = room.area.box() to (room.under != null)
            fill(fits, floor.grown(-WALL - BODY), below, true)
            fill(clear, floor.grown(-WALL), below, true)
            fill(airy, floor.grown(-WALL), below, true)
            for (thing in room.furniture) for (part in thing.solid) {
                fill(fits, part.grown(BODY - 1), below, false)
                fill(clear, part, below, false)
                if (high(thing.type)) fill(airy, part, below, false)
            }
        }
        for (passage in building.passages.filter(open)) {
            if (building.isHatch(passage)) {
                val top = passage.spot.square().run { Place(x + width / 2, y + height / 2) }
                val (up, down) = indexOf(top) to indexOf(top.copy(below = true))
                ladders[up] = down
                ladders[down] = up
            } else {
                fill(fits, passage.spot.gap(GAP - BODY, WALL + BODY), below = false, true)
                for (map in listOf(clear, airy)) fill(map, passage.spot.gap(GAP, WALL), below = false, true)
            }
        }
    }

    private fun fill(map: BooleanArray, box: Box, below: Boolean, value: Boolean) {
        for (y in box.y.coerceAtLeast(0)..box.bottom.coerceAtMost(rows - 1)) {
            for (x in box.x.coerceAtLeast(0)..box.right.coerceAtMost(columns - 1)) map[y * columns + x + if (below) level else 0] = value
        }
    }

    internal fun isInside(place: Place) = place.x in 0..<columns && place.y in 0..<rows

    internal fun indexOf(place: Place) = place.y * columns + place.x + if (place.below) level else 0

    internal fun placeAt(index: Int) = Place(index % level % columns, index % level / columns, index >= level)

    internal fun fits(index: Int) = fits[index]

    internal fun ladderFrom(index: Int): Int? = ladders[index]

    /** Whether somebody can stand here, as far as walls and furniture go. */
    fun fits(place: Place): Boolean = isInside(place) && fits[indexOf(place)]

    /** The room that this place is in. Whoever stands in a doorway is in the room that it is counted from. */
    fun roomAt(place: Place): Room? =
        building.rooms.filter { (it.under != null) == place.below }.firstOrNull { room -> room.area.box().run { place.x in x + 1..<right && place.y in y + 1..<bottom } }
            ?: building.passages.firstOrNull { !building.isHatch(it) && !place.below && it.spot.gap(GAP, 0).run { place.x in x..right && place.y in y..bottom } }
                ?.let { way -> building.rooms.first { it.id == way.from } }

    /** Whether somebody here is in the way when this door is shut. */
    fun isInDoorway(place: Place, passage: Passage): Boolean =
        !building.isHatch(passage) && !place.below && passage.spot.gap(GAP - BODY, WALL + BODY - 1).run { place.x in x..right && place.y in y..bottom }

    /** Right in front of it, on each side that is in the building. */
    internal fun doorsteps(passage: Passage): List<Place> {
        val spot = passage.spot
        if (building.isHatch(passage)) return spot.square().run { Place(x + width / 2, y + height / 2) }.let { listOf(it, it.copy(below = true)) }
        val step = spot.doorstep()
        val across = 2 * (WALL + BODY)
        val other = when (spot.side) {
            Side.TOP -> step.copy(y = step.y - across)
            Side.BOTTOM -> step.copy(y = step.y + across)
            Side.LEFT -> step.copy(x = step.x - across)
            Side.RIGHT -> step.copy(x = step.x + across)
        }
        return if (passage.to == null) listOf(step) else listOf(step, other)
    }

    /** Whether somebody here can do something to this door or window. */
    fun reachesDoor(place: Place, passage: Passage): Boolean = !isInDoorway(place, passage) && doorsteps(passage).any { canTouch(place, it) }

    /** Everywhere in this [room] that somebody can stand, but for the doorways. */
    internal fun placesIn(room: Room): List<Place> = room.area.box().run {
        (y + 1..<bottom).flatMap { y -> (x + 1..<right).map { x -> Place(x, y, below = room.under != null) } }
    }.filter { place -> fits(place) && building.passages.none { isInDoorway(place, it) } }

    /** The place in this [room] that is nearest to its middle. */
    internal fun middleOf(room: Room): Place = room.area.box().run { Place(x + width / 2, y + height / 2, below = room.under != null) }.let { middle -> placesIn(room).minBy { it.squaredTo(middle) } }

    /** Close enough to touch each other, with nothing in between. */
    fun canTouch(one: Place, other: Place): Boolean = one.squaredTo(other) <= FARTHEST_TOUCH && isFree(clear, one, other)

    /** Whether they see each other. That is always so for both or for neither. People and the dead hide nobody. */
    fun canSee(one: Place, other: Place): Boolean = isFree(airy, one, other)

    /** Whether none of [others] stands in the line of a shot. It says nothing about walls. */
    fun isLineFree(from: Place, to: Place, others: Collection<Place>): Boolean = others.none { it.isBetween(from, to) }

    private fun Place.isBetween(from: Place, to: Place): Boolean {
        if (below != from.below || below != to.below) return false
        val (dx, dy) = to.x - from.x to to.y - from.y
        val along = (x - from.x) * dx + (y - from.y) * dy
        val length = dx * dx + dy * dy
        val across = (x - from.x) * dy - (y - from.y) * dx
        // Nearer to the line than about a third of a step.
        return along in 1..<length && 5 * across * across < 8 * length
    }

    private fun isFree(map: BooleanArray, one: Place, other: Place): Boolean {
        if (one.below != other.below || !isInside(one) || !isInside(other)) return false
        // Always from the same end, so that rounding is the same for both.
        val (from, to) = if (indexOf(one) <= indexOf(other)) one to other else other to one
        val (dx, dy) = to.x - from.x to to.y - from.y
        val parts = 2 * max(abs(dx), abs(dy))
        for (part in 1..<parts) {
            val x = Math.floorDiv(2 * (from.x * parts + dx * part) + parts, 2 * parts)
            val y = Math.floorDiv(2 * (from.y * parts + dy * part) + parts, 2 * parts)
            if (!map[y * columns + x + if (from.below) level else 0]) return false
        }
        return true
    }

    companion object {
        private const val LEVELS = 2

        /** From the middle of a door to its frame. */
        private const val GAP = 3

        /** Two bodies are never closer than this, and touch each other up to that. Both are squares of the distance in points. */
        internal const val CLOSEST = 9
        private const val FARTHEST_TOUCH = 23

        /** The points around the middle of an opening: [wide] to each side, and [deep] into both rooms. */
        private fun WallSpot.gap(wide: Int, deep: Int): Box {
            val step = doorstep()
            return when (side) {
                Side.TOP -> Box(step.x - wide, square().y - deep, 2 * wide, 2 * deep)
                Side.BOTTOM -> Box(step.x - wide, square().bottom - deep, 2 * wide, 2 * deep)
                Side.LEFT -> Box(square().x - deep, step.y - wide, 2 * deep, 2 * wide)
                Side.RIGHT -> Box(square().right - deep, step.y - wide, 2 * deep, 2 * wide)
            }
        }
    }
}

/** A door in the floor, down to a cellar. */
internal fun Building.isHatch(passage: Passage): Boolean = rooms.any { it.id == passage.to && it.under != null }

private fun Box.grown(by: Int) = Box(x - by, y - by, width + 2 * by, height + 2 * by)

internal fun Place.squaredTo(other: Place): Int =
    if (below != other.below) Int.MAX_VALUE else (x - other.x) * (x - other.x) + (y - other.y) * (y - other.y)
