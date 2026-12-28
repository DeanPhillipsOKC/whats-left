package dev.whatsleft.worldgen

import dev.whatsleft.content.BuildingType
import dev.whatsleft.content.RoomLayout
import dev.whatsleft.content.RoomType
import dev.whatsleft.model.Area
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot
import dev.whatsleft.model.shuffled

/**
 * Cuts up the footprint again and again until the rooms fit it by the building's layout rules.
 * [types] starts with the entry, and the areas come back in the same order.
 *
 * Some buildings need hundreds of tries, so everything that stays the same between tries is worked out once.
 */
internal fun placeRooms(
    building: BuildingType,
    types: List<RoomType>,
    outside: Area,
    random: RandomStream,
): List<Area> {
    val steps = placingOrder(building, types)
    repeat(MOST_TRIES) {
        val areas = random.shuffled(splitIntoRooms(outside, types.size, building.smallestSide, random))
        fit(steps, areas, outside, building.entryFillsFront)?.let { return it }
    }
    error("The layout of ${building.id.value} never fits ${types.map { it.id.value }} in $outside")
}

/** Far more than any building needs. It only stops content that can never fit from running forever. */
private const val MOST_TRIES = 100_000

/** Cuts the footprint in two, then a part of it, and so on until there are enough rooms. */
private fun splitIntoRooms(footprint: Area, count: Int, smallestSide: Int, random: RandomStream): List<Area> {
    val areas = mutableListOf(footprint)
    while (areas.size < count) {
        // Every cut is as likely as any other. Content checks that there is always one left to make.
        var cut = random.nextInt(areas.sumOf { it.cutsAcross(smallestSide) + it.cutsDown(smallestSide) })
        val index = areas.indexOfFirst {
            val cuts = it.cutsAcross(smallestSide) + it.cutsDown(smallestSide)
            (cut < cuts).also { found -> if (!found) cut -= cuts }
        }
        val area = areas.removeAt(index)
        val across = area.cutsAcross(smallestSide)
        if (cut < across) {
            val at = smallestSide + cut
            areas += area.copy(width = at)
            areas += area.copy(x = area.x + at, width = area.width - at)
        } else {
            val at = smallestSide + cut - across
            areas += area.copy(height = at)
            areas += area.copy(y = area.y + at, height = area.height - at)
        }
    }
    return areas
}

private fun Area.cutsAcross(smallestSide: Int) = (width - 2 * smallestSide + 1).coerceAtLeast(0)

private fun Area.cutsDown(smallestSide: Int) = (height - 2 * smallestSide + 1).coerceAtLeast(0)

/** One room to place. [opensOff] are the rooms placed before it that it can have its door from. */
private class Step(val room: Int, val layout: RoomLayout, val opensOff: List<Int>)

/** The entry first, and then always a room that opens off one that already has its place. */
private fun placingOrder(building: BuildingType, types: List<RoomType>): List<Step> {
    val layouts = types.map { building.layoutOf(it.id) }
    val steps = mutableListOf(Step(room = 0, layouts[0], opensOff = emptyList()))
    while (steps.size < types.size) {
        val placed = steps.map { it.room }
        // Content checks that every room can open off one that is always there, so there is always a next one.
        val room = types.indices.first { it !in placed && placed.any { other -> types[other].id in layouts[it].opensOff } }
        steps += Step(room, layouts[room], placed.filter { types[it].id in layouts[room].opensOff })
    }
    return steps
}

/** Gives each room an area next to one it opens off, starting at the entry. Null when that does not work out. */
private fun fit(steps: List<Step>, areas: List<Area>, outside: Area, entryFillsFront: Boolean): List<Area>? {
    // Most tries end here, because some room fits none of the areas.
    val choices = steps.map { step -> areas.filter(step.layout::allows).ifEmpty { return null } }
    val placed = arrayOfNulls<Area>(steps.size)

    fun placeFrom(index: Int): Boolean {
        if (index == steps.size) return true
        val step = steps[index]
        for (area in choices[index]) {
            // The front door is at the bottom of the map, nearest the player's thumb.
            val isInPlace = if (index == 0) {
                area.isOnEdge(outside, Side.BOTTOM) && (!entryFillsFront || area.width == outside.width)
            } else {
                step.opensOff.any { area.touches(checkNotNull(placed[it])) }
            }
            if (!isInPlace || area in placed) continue
            placed[step.room] = area
            if (placeFrom(index + 1)) return true
            placed[step.room] = null
        }
        return false
    }

    return if (placeFrom(0)) placed.map(::checkNotNull) else null
}

private fun RoomLayout.allows(area: Area): Boolean {
    val shorter = minOf(area.width, area.height)
    val longer = maxOf(area.width, area.height)
    return shorter >= sides.min && longer <= sides.max && shorter <= (mostAcross ?: shorter)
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
