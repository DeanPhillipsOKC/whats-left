package dev.whatsleft.engine.walking

import dev.whatsleft.model.Area
import dev.whatsleft.model.BODY
import dev.whatsleft.model.Box
import dev.whatsleft.model.Building
import dev.whatsleft.model.FurnitureId
import dev.whatsleft.model.POINTS_PER_SQUARE
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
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
 * Where a body fits in a building, and what a hand or a look goes through, point by point. It is the same for as long as nothing in
 * the building opens, shuts or falls, so [mapOf] keeps the last few of them, and each keeps the last few ways through it.
 */
internal class PointMap(plan: Plan) {
    val columns = plan.rooms.maxOf { it.area.x + it.area.width } * POINTS_PER_SQUARE + 1
    val rows = plan.rooms.maxOf { it.area.y + it.area.height } * POINTS_PER_SQUARE + 1
    val level = columns * rows
    val size = level * LEVELS

    /** For each point, whether the middle of somebody can be there. */
    val fits = BooleanArray(size)

    /** For each point, whether a hand gets through it, and a look. */
    val clear = BooleanArray(size)
    val airy = BooleanArray(size)

    /** From one end of the ladder of each door in the floor that is open to the other one, or -1. */
    val ladders = IntArray(size) { -1 }

    private val ways = Recent<Walk, Ways>(WAYS_KEPT)

    /** The same number for all points between which somebody could walk. Nobody can be where it is 0. */
    private val parts by lazy(LazyThreadSafetyMode.NONE) { findParts() }

    init {
        for (room in plan.rooms) if (room.isGlass) fill(airy, room.area.box(), room.isBelow, true)
        for (room in plan.rooms) if (!room.isGlass) room.area.box().run {
            for (edge in listOf(Box(x, y, width, 0), Box(x, bottom, width, 0), Box(x, y, 0, height), Box(right, y, 0, height))) fill(airy, edge, room.isBelow, false)
        }
        for (room in plan.rooms) {
            val (floor, below) = room.area.box() to room.isBelow
            fill(fits, floor.grown(-WALL - BODY), below, true)
            fill(clear, floor.grown(-WALL), below, true)
            fill(airy, floor.grown(-WALL), below, true)
            for ((solid, isHigh) in room.things) for (part in solid) {
                fill(fits, part.grown(BODY - 1), below, false)
                fill(clear, part, below, false)
                if (isHigh) fill(airy, part, below, false)
            }
        }
        for ((spot, isHatch) in plan.openings) {
            if (isHatch) {
                val top = spot.square().run { Place(x + width / 2, y + height / 2) }
                val (up, down) = indexOf(top) to indexOf(top.copy(below = true))
                ladders[up] = down
                ladders[down] = up
            } else {
                fill(fits, spot.gap(GAP - BODY, WALL + BODY), below = false, true)
                for (map in listOf(clear, airy)) fill(map, spot.gap(GAP, WALL), below = false, true)
            }
        }
    }

    private fun fill(map: BooleanArray, box: Box, below: Boolean, value: Boolean) {
        for (y in box.y.coerceAtLeast(0)..box.bottom.coerceAtMost(rows - 1)) {
            for (x in box.x.coerceAtLeast(0)..box.right.coerceAtMost(columns - 1)) map[y * columns + x + if (below) level else 0] = value
        }
    }

    fun isInside(place: Place) = place.x in 0..<columns && place.y in 0..<rows

    fun indexOf(place: Place) = place.y * columns + place.x + if (place.below) level else 0

    fun placeAt(index: Int) = Place(index % level % columns, index % level / columns, index >= level)

    /** Whether there is a way from one to the other, as long as nobody stands in it. */
    fun connects(one: Place, other: Place): Boolean = isInside(one) && isInside(other) && parts[indexOf(one)].let { it != 0 && it == parts[indexOf(other)] }

    private fun findParts(): IntArray {
        val parts = IntArray(size)
        val waiting = IntArray(size)
        var part = 0
        for (start in 0..<size) {
            if (!fits[start] || parts[start] != 0) continue
            var left = 0
            fun add(point: Int) {
                if (!fits[point] || parts[point] != 0) return
                parts[point] = part
                waiting[left++] = point
            }
            part++
            add(start)
            while (left > 0) {
                val at = waiting[--left]
                val (x, y) = at % columns to at / columns % rows
                for (toY in (y - 1).coerceAtLeast(0)..(y + 1).coerceAtMost(rows - 1)) for (toX in (x - 1).coerceAtLeast(0)..(x + 1).coerceAtMost(columns - 1)) add(at + (toY - y) * columns + toX - x)
                if (ladders[at] >= 0) add(ladders[at])
            }
        }
        return parts
    }

    /** The same as [find] gives, without looking for it again. */
    fun waysFor(walk: Walk, find: () -> Ways): Ways = ways.getOrPut(walk, find)

    companion object {
        private const val LEVELS = 2
        private const val WAYS_KEPT = 48
        private const val MAPS_KEPT = 6
        private val maps = ThreadLocal.withInitial { Recent<Plan, PointMap>(MAPS_KEPT) }

        fun mapOf(plan: Plan): PointMap = maps.get().getOrPut(plan) { PointMap(plan) }
    }
}

/** What a [PointMap] is made of, and nothing else. */
internal data class Plan(val rooms: List<PlanRoom>, val openings: List<Pair<WallSpot, Boolean>>)

/** Each of the [things] covers some boxes and may be too high to look over. The walls between two that are glass hide nothing. */
internal data class PlanRoom(val area: Area, val isBelow: Boolean, val things: List<Pair<List<Box>, Boolean>>, val isGlass: Boolean = false)

/** From one place around [others], no longer than [atMost], and only until [goal] is in reach when there is one. */
internal data class Walk(val from: Place, val others: Set<Place>, val atMost: Int, val goal: Place? = null, val past: Set<Place> = emptySet())

/** Remembers the last [most] things that were worked out. They only ever depend on their key. Each thread has its own. */
private class Recent<K, V>(private val most: Int) {
    private val kept = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<K, V>) = size > most
    }

    fun getOrPut(key: K, make: () -> V): V = kept[key] ?: make().also { kept[key] = it }
}

/**
 * Where a body fits in a [building], and what a hand or a look goes through. It knows nothing about who is there.
 * Only [open] passages let anybody or anything through, and only furniture that is [high] hides what is behind it.
 */
class Ground(private val building: Building, high: (FurnitureId) -> Boolean, isGlass: (Room) -> Boolean = { false }, open: (Passage) -> Boolean) {
    internal val map = PointMap.mapOf(
        Plan(
            building.rooms.map { room -> PlanRoom(room.area, room.under != null, room.furniture.map { it.solid to high(it.type) }, isGlass(room)) },
            building.passages.filter(open).map { it.spot to building.isHatch(it) },
        ),
    )

    internal fun isInside(place: Place) = map.isInside(place)

    internal fun indexOf(place: Place) = map.indexOf(place)

    /** Whether there is a way from one to the other, as long as nobody stands in it. */
    internal fun connects(one: Place, other: Place): Boolean = map.connects(one, other)

    /** Whether somebody can stand here, as far as walls and furniture go. */
    fun fits(place: Place): Boolean = isInside(place) && map.fits[indexOf(place)]

    /** The room that this place is in. Whoever stands in a doorway is in the room that it is counted from. */
    fun roomAt(place: Place): Room? =
        building.rooms.filter { (it.under != null) == place.below }.firstOrNull { room -> room.area.box().run { place.x in x + 1..<right && place.y in y + 1..<bottom } }
            ?: building.passages.firstOrNull { !building.isHatch(it) && !place.below && it.spot.gap(GAP, 0).run { place.x in x..right && place.y in y..bottom } }
                ?.let { way -> building.rooms.first { it.id == way.from } }

    /** Asked for hundreds of places in a row, so each door is only looked at once. */
    private inner class Doorway(val gap: Box?, val steps: List<Place>) {
        /** Everywhere that a hand gets to it from. */
        val near: Set<Place> by lazy {
            steps.flatMap { step -> (step.y - REACH..step.y + REACH).flatMap { y -> (step.x - REACH..step.x + REACH).map { x -> Place(x, y, step.below) } }.filter { map.isInside(it) && canTouch(it, step) } }.toSet()
        }
    }

    private val doorways = HashMap<PassageId, Doorway>()

    private fun doorwayOf(passage: Passage) = doorways.getOrPut(passage.id) { Doorway(if (building.isHatch(passage)) null else passage.spot.gap(GAP - BODY, WALL + BODY - 1), stepsAt(passage)) }

    /** Whether somebody here is in the way when this door is shut. */
    fun isInDoorway(place: Place, passage: Passage): Boolean = !place.below && doorwayOf(passage).gap?.run { place.x in x..right && place.y in y..bottom } ?: false

    /** Right in front of it, on each side that is in the building. */
    fun doorsteps(passage: Passage): List<Place> = doorwayOf(passage).steps

    private fun stepsAt(passage: Passage): List<Place> {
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
    fun reachesDoor(place: Place, passage: Passage): Boolean = place in doorwayOf(passage).near && !isInDoorway(place, passage)

    /** Everywhere in this [room] that somebody can stand, but for the doorways. */
    internal fun placesIn(room: Room): List<Place> = room.area.box().run {
        (y + 1..<bottom).flatMap { y -> (x + 1..<right).map { x -> Place(x, y, below = room.under != null) } }
    }.filter { place -> fits(place) && building.passages.none { isInDoorway(place, it) } }

    /** The place in this [room] that is nearest to its middle. */
    internal fun middleOf(room: Room): Place = room.area.box().run { Place(x + width / 2, y + height / 2, below = room.under != null) }.let { middle -> placesIn(room).minBy { it.squaredTo(middle) } }

    /** Close enough to touch each other, with nothing in between. */
    fun canTouch(one: Place, other: Place): Boolean = one.squaredTo(other) <= FARTHEST_TOUCH && isFree(map.clear, one, other)

    /** Whether they see each other. That is always so for both or for neither. People and the dead hide nobody. */
    fun canSee(one: Place, other: Place): Boolean = isFree(map.airy, one, other)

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

    private fun isFree(free: BooleanArray, one: Place, other: Place): Boolean {
        if (one.below != other.below || !isInside(one) || !isInside(other)) return false
        // Always from the same end, so that rounding is the same for both.
        val (from, to) = if (indexOf(one) <= indexOf(other)) one to other else other to one
        val (dx, dy) = to.x - from.x to to.y - from.y
        val parts = 2 * max(abs(dx), abs(dy))
        val columns = map.columns
        val start = if (from.below) map.level else 0
        for (part in 1..<parts) {
            val x = Math.floorDiv(2 * (from.x * parts + dx * part) + parts, 2 * parts)
            val y = Math.floorDiv(2 * (from.y * parts + dy * part) + parts, 2 * parts)
            if (!free[start + y * columns + x]) return false
        }
        return true
    }

    internal companion object {
        /** Two bodies are never closer than this, and touch each other up to that. Both are squares of the distance in points. */
        const val CLOSEST = 9
        private const val FARTHEST_TOUCH = 23

        /** Nobody touches anything that is farther away than this along either wall. */
        private const val REACH = 4

        /** The last few buildings. Any change makes a new one, so the same one always has the same ground. */
        private val known = ThreadLocal.withInitial { ArrayDeque<Pair<Building, Ground>>() }

        fun of(building: Building, make: () -> Ground): Ground = known.get().let { last ->
            last.firstOrNull { it.first === building }?.second ?: make().also { made ->
                if (last.size == GROUNDS_KEPT) last.removeFirst()
                last.addLast(building to made)
            }
        }

        private const val GROUNDS_KEPT = 4
    }
}

/** From the middle of a door to its frame. */
private const val GAP = 3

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

/** A door in the floor, down to a cellar. */
internal fun Building.isHatch(passage: Passage): Boolean = rooms.any { it.id == passage.to && it.under != null }

private fun Box.grown(by: Int) = Box(x - by, y - by, width + 2 * by, height + 2 * by)

internal fun Place.squaredTo(other: Place): Int =
    if (below != other.below) Int.MAX_VALUE else (x - other.x) * (x - other.x) + (y - other.y) * (y - other.y)
