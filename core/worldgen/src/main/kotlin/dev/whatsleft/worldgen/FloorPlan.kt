package dev.whatsleft.worldgen

import dev.whatsleft.content.BuildingType
import dev.whatsleft.content.RoomLayout
import dev.whatsleft.content.RoomType
import dev.whatsleft.model.Area
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot

/**
 * Cuts up the footprint again and again until the rooms fit it by the building's layout rules.
 * [types] starts with the entry, and the areas come back in the same order.
 */
internal fun placeRooms(
    building: BuildingType,
    types: List<RoomType>,
    outside: Area,
    random: RandomStream,
): List<Area> {
    repeat(MOST_TRIES) {
        val areas = splitIntoRooms(outside, types.size, building.smallestSide, random)
        fit(building, types, areas, outside, random)?.let { return it }
    }
    error("The layout of ${building.id.value} never fits ${types.map { it.id.value }} in $outside")
}

/** Far more than any building needs. It only stops content that can never fit from running forever. */
private const val MOST_TRIES = 100_000

/** Cuts the footprint in two, then a part of it, and so on until there are enough rooms. */
private fun splitIntoRooms(footprint: Area, count: Int, smallestSide: Int, random: RandomStream): List<Area> {
    val areas = mutableListOf(footprint)
    while (areas.size < count) {
        // Content checks that there is always a cut left to make.
        val (area, parts) = random.pick(areas.flatMap { area -> area.cuts(smallestSide).map { area to it } })
        areas -= area
        areas += parts
    }
    return areas
}

private fun Area.cuts(smallestSide: Int): List<List<Area>> =
    (smallestSide..width - smallestSide).map { listOf(copy(width = it), copy(x = x + it, width = width - it)) } +
        (smallestSide..height - smallestSide).map { listOf(copy(height = it), copy(y = y + it, height = height - it)) }

/** Gives each room an area next to one it opens off, starting at the entry. Null when that does not work out. */
private fun fit(
    building: BuildingType,
    types: List<RoomType>,
    areas: List<Area>,
    outside: Area,
    random: RandomStream,
): List<Area>? {
    val rules = types.map { building.layoutOf(it.id) }
    val order = random.shuffled(areas)
    val placed = mutableMapOf<Int, Area>()

    fun fits(room: Int, area: Area): Boolean {
        val (shorter, longer) = minOf(area.width, area.height) to maxOf(area.width, area.height)
        val rule = rules[room]
        return area !in placed.values && shorter >= rule.sides.min && longer <= rule.sides.max &&
            shorter <= (rule.mostAcross ?: shorter)
    }

    fun placeRest(): Boolean {
        if (placed.size == types.size) return true
        // Content checks that every room can open off one that is always there, so there is always a next one.
        val placedTypes = placed.keys.map { types[it].id }
        val room = types.indices.first { it !in placed && rules[it].opensOff.any(placedTypes::contains) }
        val opensOff = placed.filterKeys { types[it].id in rules[room].opensOff }.values
        for (area in order.filter { fits(room, it) && opensOff.any(it::touches) }) {
            placed[room] = area
            if (placeRest()) return true
            placed -= room
        }
        return false
    }

    // The front door is at the bottom of the map, nearest the player's thumb.
    val front = order.filter { it.isOnEdge(outside, Side.BOTTOM) && (!building.entryFillsFront || it.width == outside.width) }
    for (area in front.filter { fits(0, it) }) {
        placed[0] = area
        if (placeRest()) return types.indices.map(placed::getValue)
        placed.clear()
    }
    return null
}

internal fun BuildingType.layoutOf(room: RoomTypeId): RoomLayout = layout.first { it.room == room }

internal fun footprint(type: BuildingType, random: RandomStream) =
    Area(0, 0, width = random.pick(type.width), height = random.pick(type.height))

/** Every spot along one side of the area, seen from inside. */
internal fun Area.wall(side: Side): List<WallSpot> = when (side) {
    Side.TOP -> (x..<x + width).map { WallSpot(it, y, side) }
    Side.BOTTOM -> (x..<x + width).map { WallSpot(it, y + height - 1, side) }
    Side.LEFT -> (y..<y + height).map { WallSpot(x, it, side) }
    Side.RIGHT -> (y..<y + height).map { WallSpot(x + width - 1, it, side) }
}

/** The spots where a door in this area's wall would open into [other]. */
internal fun Area.wallTo(other: Area): List<WallSpot> =
    Side.entries.flatMap(::wall).filter { spot ->
        val (x, y) = spot.beyond()
        x in other.x..<other.x + other.width && y in other.y..<other.y + other.height
    }

/** Whether the two share enough wall for a door. The same as asking whether [wallTo] finds a spot, but quicker. */
private fun Area.touches(other: Area): Boolean {
    val sharedWidth = minOf(x + width, other.x + other.width) - maxOf(x, other.x)
    val sharedHeight = minOf(y + height, other.y + other.height) - maxOf(y, other.y)
    return (sharedWidth == 0 && sharedHeight > 0) || (sharedHeight == 0 && sharedWidth > 0)
}

internal fun Area.isOnEdge(outside: Area, side: Side): Boolean = when (side) {
    Side.TOP -> y == outside.y
    Side.BOTTOM -> y + height == outside.y + outside.height
    Side.LEFT -> x == outside.x
    Side.RIGHT -> x + width == outside.x + outside.width
}

/** The square on the far side of the wall. */
internal fun WallSpot.beyond(): Pair<Int, Int> = when (side) {
    Side.TOP -> x to y - 1
    Side.BOTTOM -> x to y + 1
    Side.LEFT -> x - 1 to y
    Side.RIGHT -> x + 1 to y
}
