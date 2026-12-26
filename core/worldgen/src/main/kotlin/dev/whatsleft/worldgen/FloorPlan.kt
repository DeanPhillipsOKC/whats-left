package dev.whatsleft.worldgen

import dev.whatsleft.content.BuildingType
import dev.whatsleft.model.Area
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot

/** Cuts the footprint in two, then a part of it, and so on until there are enough rooms. */
internal fun splitIntoRooms(footprint: Area, count: Int, smallestSide: Int, random: RandomStream): List<Area> {
    val areas = mutableListOf(footprint)
    while (areas.size < count) {
        // The largest first, so no room swallows half the building. Content checks that one always fits.
        val area = areas.filter { maxOf(it.width, it.height) >= 2 * smallestSide }.maxBy { it.width * it.height }
        val longSide = maxOf(area.width, area.height)
        val cut = smallestSide + random.nextInt(longSide - 2 * smallestSide + 1)
        areas -= area
        areas += if (area.width >= area.height) {
            listOf(area.copy(width = cut), area.copy(x = area.x + cut, width = area.width - cut))
        } else {
            listOf(area.copy(height = cut), area.copy(y = area.y + cut, height = area.height - cut))
        }
    }
    return areas
}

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

/** The square on the far side of the wall. */
internal fun WallSpot.beyond(): Pair<Int, Int> = when (side) {
    Side.TOP -> x to y - 1
    Side.BOTTOM -> x to y + 1
    Side.LEFT -> x - 1 to y
    Side.RIGHT -> x + 1 to y
}
