package dev.whatsleft.worldgen

import dev.whatsleft.content.BuildingType
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.RoomType
import dev.whatsleft.model.Area
import dev.whatsleft.model.Building
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.model.Room
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot
import dev.whatsleft.model.Window

/** Builds one-story buildings. The plan and its keys come from the city stream, and other items from the loot stream. */
class BuildingGenerator(private val content: GameContent) {
    fun generate(id: BuildingId, type: BuildingTypeId, random: RandomStreams): Building {
        val building = content.buildings.getValue(type)
        val city = random.city

        val outside = footprint(building, city)
        val areas = splitIntoRooms(outside, city.pick(building.rooms), building.smallestSide, city)
        // The front door is at the bottom of the map, nearest the player's thumb.
        val entry = city.pick(areas.indices.filter { areas[it].isOnEdge(outside, Side.BOTTOM) })
        val types = roomTypes(building, areas.size, entry, city)

        val doors = lock(insideDoors(areas, entry, building, city), types, entry, building, city)
        val exits = exits(areas, outside, entry, building, city)
        val passages = (exits + doors).mapIndexed { index, make -> make(PassageId(index)) }
        val keys = placeKeys(passages.filterIsInstance<Door>(), entry, city)

        return Building(
            id = id,
            type = type,
            rooms = areas.mapIndexed { index, area ->
                val loot = keys[index].orEmpty() + findsIn(types[index], random.loot)
                Room(RoomId(index), types[index].id, seen = false, SearchState.UNTOUCHED, loot, area)
            },
            passages = passages,
            frontDoor = PassageId(0),
        )
    }

    private fun roomTypes(building: BuildingType, count: Int, entry: Int, random: RandomStream): List<RoomType> {
        val others = building.always.toMutableList<RoomTypeId>()
        val sometimes = building.sometimes.toMutableList()
        while (others.size < count - 1) {
            val choice = random.pickWeighted(sometimes) { it.weight }
            sometimes -= choice
            others += choice.room
        }
        val types = random.shuffled(others).toMutableList()
        types.add(entry, building.entry)
        return types.map(content.rooms::getValue)
    }

    /** Keys go only where the survivor can walk without opening any shut door, so none is ever behind its own. */
    private fun placeKeys(doors: List<Door>, entry: Int, random: RandomStream): Map<Int, List<ItemStack>> {
        val open = doors.filter { it.state == DoorState.UNLOCKED }.mapNotNull { door ->
            door.to?.let { door.from.value to it.value }
        }
        val reachable = mutableListOf(entry)
        var next = 0
        while (next < reachable.size) {
            val room = reachable[next++]
            reachable += open.neighborsOf(room).filter { it !in reachable }
        }
        // Handing over the key at the front door is dull, so only do it when there is nowhere else.
        val spots = reachable.drop(1).ifEmpty { reachable }
        return doors.filter { it.state == DoorState.LOCKED }.mapNotNull { it.key }.distinct()
            .groupBy({ random.pick(spots) }, { ItemStack(it, 1) })
    }

    private fun findsIn(type: RoomType, random: RandomStream): List<ItemStack> =
        List(random.pick(type.finds)) { random.pickWeighted(type.loot) { it.weight }.item }
            .groupingBy { it }.eachCount()
            .map { (item, count) -> ItemStack(item, count) }
}

/** A passage waiting for its number. */
private typealias NewPassage = (PassageId) -> Passage

private data class InsideDoor(
    val from: Int,
    val to: Int,
    val spot: WallSpot,
    val state: DoorState = DoorState.UNLOCKED,
    val key: ItemTypeId? = null,
)

/** Grows outward from the entry until every room has a door, then adds a few more so there are loops. */
private fun insideDoors(
    areas: List<Area>,
    entry: Int,
    building: BuildingType,
    random: RandomStream,
): List<InsideDoor> {
    val possible = areas.indices.flatMap { from ->
        (from + 1..areas.lastIndex).mapNotNull { to ->
            areas[from].wallTo(areas[to]).takeIf { it.isNotEmpty() }?.let { InsideDoor(from, to, random.pick(it)) }
        }
    }
    val connected = mutableSetOf(entry)
    val needed = mutableListOf<InsideDoor>()
    while (connected.size < areas.size) {
        val door = random.pick(possible.filter { (it.from in connected) != (it.to in connected) })
        needed += door
        connected += setOf(door.from, door.to)
    }
    val extra = (possible - needed.toSet()).filter { random.chance(building.chances.extraDoorPercent) }.map {
        if (random.chance(building.chances.bracedPercent)) it.copy(state = DoorState.BRACED) else it
    }
    return needed + extra
}

/** Locks every door into some of the rooms that have a key. A braced door stays braced. */
private fun lock(
    doors: List<InsideDoor>,
    types: List<RoomType>,
    entry: Int,
    building: BuildingType,
    random: RandomStream,
): List<NewPassage> {
    var result = doors
    val locked = mutableSetOf<Int>()
    for ((key, rooms) in types.indices.filter { it != entry }.groupBy { types[it].key }) {
        if (key == null || !random.chance(building.chances.lockedPercent)) continue
        val room = random.pick(rooms)
        // A door between two locked rooms would need two keys.
        if (doors.any { (it.from == room && it.to in locked) || (it.to == room && it.from in locked) }) continue
        locked += room
        result = result.map { door ->
            val opensInto = door.from == room || door.to == room
            if (opensInto && door.state == DoorState.UNLOCKED) door.copy(state = DoorState.LOCKED, key = key) else door
        }
    }
    return result.map { door ->
        { id -> Door(id, RoomId(door.from), RoomId(door.to), door.state, door.key, door.spot) }
    }
}

/** The front door comes first. Then perhaps a back door at the top, and windows wherever there is wall left. */
private fun exits(
    areas: List<Area>,
    outside: Area,
    entry: Int,
    building: BuildingType,
    random: RandomStream,
): List<NewPassage> {
    val used = mutableSetOf<WallSpot>()
    fun door(room: Int, side: Side): NewPassage {
        val spot = random.pick(areas[room].wall(side)).also(used::add)
        return { id -> Door(id, RoomId(room), null, DoorState.UNLOCKED, key = null, spot) }
    }
    return buildList {
        add(door(entry, Side.BOTTOM))
        if (random.chance(building.chances.backDoorPercent)) {
            add(door(random.pick(areas.indices.filter { areas[it].isOnEdge(outside, Side.TOP) }), Side.TOP))
        }
        areas.forEachIndexed { room, area ->
            for (side in Side.entries.filter { area.isOnEdge(outside, it) }) {
                val free = area.wall(side) - used
                if (free.isNotEmpty() && random.chance(building.chances.windowPercent)) {
                    val spot = random.pick(free)
                    add { id -> Window(id, RoomId(room), null, broken = false, spot) }
                }
            }
        }
    }
}

private fun Area.isOnEdge(outside: Area, side: Side): Boolean = when (side) {
    Side.TOP -> y == outside.y
    Side.BOTTOM -> y + height == outside.y + outside.height
    Side.LEFT -> x == outside.x
    Side.RIGHT -> x + width == outside.x + outside.width
}

private fun List<Pair<Int, Int>>.neighborsOf(room: Int): List<Int> =
    mapNotNull { (a, b) -> if (a == room) b else if (b == room) a else null }.distinct()
