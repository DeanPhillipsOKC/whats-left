package dev.whatsleft.worldgen

import dev.whatsleft.content.Blocks
import dev.whatsleft.content.FurnitureType
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Rows
import dev.whatsleft.model.Area
import dev.whatsleft.model.BODY
import dev.whatsleft.model.Box
import dev.whatsleft.model.Furniture
import dev.whatsleft.model.POINTS_PER_SQUARE
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Place
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.Side
import dev.whatsleft.model.WALL
import dev.whatsleft.model.WallSpot
import dev.whatsleft.model.box
import dev.whatsleft.model.doorstep
import dev.whatsleft.model.front
import dev.whatsleft.model.overlaps
import dev.whatsleft.model.shuffled
import dev.whatsleft.model.square

/**
 * Puts furniture into rooms: at the walls, clear of every door and window, and so that a person can still walk from each
 * of these to every other one and to the front of each piece.
 */
class FurniturePlacer(private val content: GameContent) {
    /** For a room of this [type]. The [ways] are all the openings in its walls and its floor, whichever side they are counted from. */
    fun furnish(type: RoomTypeId, area: Area, ways: List<WallSpot>, random: RandomStream): List<Furniture> {
        val room = area.box()
        val openings = ways.flatMap { listOf(it, it.fromBeyond()) }.filter { it.x in area.x..<area.x + area.width && it.y in area.y..<area.y + area.height }.distinct()
        val taken = openings.map { it.square() }.toMutableList()
        val doors = openings.map { it.doorstep() }
        // Not so full that nobody can fight in it.
        var space = room.width * room.height * MOST_PERCENT / 100
        val things = mutableListOf<Furniture>()
        for (choice in content.rooms.getValue(type).furniture) {
            val thing = choice.map(content.furniture::getValue).filter { it.width * it.depth <= space }.firstNotNullOfOrNull { piece ->
                places(piece, room, random).firstOrNull { group -> group.sumOf { it.box.width * it.box.height } <= space && group.all { place -> place.box.grown(GAP).let { taken.none(it::overlaps) } } && canWalk(room, things + group, doors) }
            } ?: continue
            things += thing
            taken += thing.map { it.box }
            space -= thing.sumOf { it.box.width * it.box.height }
        }
        return things
    }

    private fun places(piece: FurnitureType, room: Box, random: RandomStream): List<List<Furniture>> {
        piece.rows?.let { return inRows(piece, it, room) }
        if (piece.center) {
            if (minOf(room.width, room.height) < SMALLEST_WITH_MIDDLE) return emptyList()
            return listOf(listOf(piece.at(room.x + (room.width - piece.width) / 2, room.y + (room.height - piece.depth) / 2, Side.TOP)))
        }
        return random.shuffled(Side.entries).flatMap { wall ->
            val across = wall == Side.LEFT || wall == Side.RIGHT
            val (length, deep) = if (across) room.height to room.width else room.width to room.height
            val last = length - WALL - piece.width
            if (last < WALL || deep < piece.depth + 2 * WALL) return@flatMap emptyList()
            // From one corner to the other, because furniture is seldom in the middle of a wall.
            val spots = ((WALL..<last step 2) + last).let { if (random.nextInt(2) == 0) it else it.asReversed() }
            spots.map { along ->
                when (wall) {
                    Side.TOP -> piece.at(room.x + along, room.y + WALL, wall)
                    Side.BOTTOM -> piece.at(room.x + along, room.bottom - WALL - piece.depth, wall)
                    Side.LEFT -> piece.at(room.x + WALL, room.y + along, wall)
                    Side.RIGHT -> piece.at(room.right - WALL - piece.depth, room.y + along, wall)
                }.let(::listOf)
            }
        }
    }

    /** As many as there is space for, the most first. They are all the same way around, so that a whole row can fall. */
    private fun inRows(piece: FurnitureType, rows: Rows, room: Box): List<List<Furniture>> =
        (rows.count downTo 1).flatMap { count -> (rows.columns downTo 1).map { columns -> count to columns } }.filter { (count, columns) -> count * columns > 1 }.sortedByDescending { (count, columns) -> count * columns }.mapNotNull { (count, columns) ->
            val (width, height) = columns * piece.width + (columns - 1) * rows.gap to count * piece.depth + (count - 1) * rows.gap
            if (width + 2 * AISLE > room.width || height + 2 * AISLE > room.height) return@mapNotNull null
            val (left, top) = room.x + (room.width - width) / 2 to room.y + (room.height - height) / 2
            List(count * columns) { index -> piece.at(left + index % columns * (piece.width + rows.gap), top + index / columns * (piece.depth + rows.gap), Side.TOP) }
        }

    /** With its upper left corner at [x], [y] once it is turned. */
    private fun FurnitureType.at(x: Int, y: Int, back: Side): Furniture {
        fun turned(part: Box) = when (back) {
            Side.TOP -> Box(x + part.x, y + part.y, part.width, part.height)
            Side.BOTTOM -> Box(x + part.x, y + depth - part.bottom, part.width, part.height)
            Side.LEFT -> Box(x + part.y, y + part.x, part.height, part.width)
            Side.RIGHT -> Box(x + depth - part.bottom, y + part.x, part.height, part.width)
        }
        val whole = Box(0, 0, width, depth)
        return Furniture(id, turned(whole), back, if (blocks == Blocks.NOTHING) emptyList() else solid.ifEmpty { listOf(whole) }.map(::turned))
    }

    /** Whether all [doors], and the front of all [things], can be reached from each other. */
    private fun canWalk(room: Box, things: List<Furniture>, doors: List<Place>): Boolean {
        val goals = doors + things.map { it.front() }
        val floor = room.grown(-WALL - BODY)
        val columns = floor.width + 1
        // Where somebody can't be, or has been already.
        val shut = BooleanArray(columns * (floor.height + 1))
        fun index(x: Int, y: Int) = (y - floor.y) * columns + x - floor.x
        for (thing in things) for (part in thing.solid) {
            for (y in maxOf(part.y - BODY + 1, floor.y)..minOf(part.bottom + BODY - 1, floor.bottom)) {
                for (x in maxOf(part.x - BODY + 1, floor.x)..minOf(part.right + BODY - 1, floor.right)) shut[index(x, y)] = true
            }
        }
        val left = goals.map { (x, y) -> if (x in floor.x..floor.right && y in floor.y..floor.bottom) index(x, y) else return false }.toMutableSet()
        if (left.any { shut[it] }) return false
        val next = IntArray(shut.size)
        var (first, last) = 0 to 0
        fun goTo(at: Int) {
            if (shut[at]) return
            shut[at] = true
            left -= at
            next[last++] = at
        }
        goTo(left.first())
        while (first < last && left.isNotEmpty()) {
            val at = next[first++]
            if (at % columns > 0) goTo(at - 1)
            if (at % columns < columns - 1) goTo(at + 1)
            if (at >= columns) goTo(at - columns)
            if (at + columns < shut.size) goTo(at + columns)
        }
        return left.isEmpty()
    }

    private companion object {
        /** The most of a room that furniture covers. */
        const val MOST_PERCENT = 42

        /** Between two pieces, and between a piece and the way through a door. */
        const val GAP = 1

        /** What stays free around rows of something. */
        const val AISLE = WALL + 3

        /** Three squares. */
        const val SMALLEST_WITH_MIDDLE = 3 * POINTS_PER_SQUARE
    }
}

/** The same piece of wall, seen from its other side. */
private fun WallSpot.fromBeyond(): WallSpot = beyond().let { (x, y) ->
    WallSpot(x, y, when (side) { Side.TOP -> Side.BOTTOM; Side.BOTTOM -> Side.TOP; Side.LEFT -> Side.RIGHT; Side.RIGHT -> Side.LEFT })
}

private fun Box.grown(by: Int) = Box(x - by, y - by, width + 2 * by, height + 2 * by)
