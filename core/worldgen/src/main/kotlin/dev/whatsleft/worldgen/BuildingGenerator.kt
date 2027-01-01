package dev.whatsleft.worldgen

import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.BuildingType
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Outcome
import dev.whatsleft.content.Ladder
import dev.whatsleft.content.Lever
import dev.whatsleft.content.Loft
import dev.whatsleft.content.Crane
import dev.whatsleft.content.Dominoes
import dev.whatsleft.content.Glass
import dev.whatsleft.content.ThickWalls
import dev.whatsleft.content.Vault
import dev.whatsleft.content.RoomType
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.model.Area
import dev.whatsleft.model.Building
import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.Door
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.Feature
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Meal
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Prize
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
    private val placer = FurniturePlacer(content)

    /** What somebody could have left in a building. The rest is grown at home. */
    private val foods = content.items.keys.filter { ItemTag.FOOD in content.items.getValue(it).tags } - content.jobs.values.mapNotNull { (it.result as? Outcome.Harvest)?.item }.toSet()

    /** Every room that can hold anything gets [moreFinds] besides its usual number. */
    fun generate(id: BuildingId, type: BuildingTypeId, random: RandomStreams, moreFinds: Int = 0): Building {
        val building = content.buildings.getValue(type)
        val city = random.city
        // Its own chances, or everything else in the building would change with the furniture.
        val things = RandomStream(RandomStream(city.position xor FURNITURE).nextLong())

        val outside = footprint(building, city)
        val types = roomTypes(building, city.pick(building.rooms), city)
        val areas = placeRooms(building, types, outside, city)

        val doors = lock(insideDoors(areas, types, building, city), types, building, city)
        val exits = exits(areas, types, outside, building, city)
        val upstairs = (exits + doors).mapIndexed { index, make -> make(PassageId(index)) }
        val cellar = (building.feature as? Ladder)?.let { cellar -> content.rooms.getValue(cellar.room) to types.indexOfFirst { it.id == cellar.under } }
        // Nothing that is needed upstairs is ever put down there.
        val hatch = cellar?.let { (_, above) -> Door(PassageId(upstairs.size), RoomId(above), RoomId(types.size), DoorState.UNLOCKED, key = null, freeSpot(areas[above], upstairs, city)) }
        val passages = upstairs + listOfNotNull(hatch)
        val keys = placeKeys(upstairs.filterIsInstance<Door>(), city)
        val finds = types.map { findsIn(it, moreFinds, random.loot) }
        val weapon = random.loot.pickWeighted(building.earlyWeapon) { it.weight }.item
        val weaponRoom = random.loot.pick(listOf(ENTRY) + openDoors(passages).neighborsOf(ENTRY))
        val parts = if (random.loot.chance(building.chances.recipePercent)) recipeParts(openRooms(upstairs.filterIsInstance<Door>()), random.loot) else emptyMap()
        // Going on without a meal costs health, so there always is one. It is behind no locked door, and
        // in the first room only when every other room is shut off.
        val meal = random.loot.pick(foods)
        val mealRoom = random.loot.pick(openRooms(upstairs.filterIsInstance<Door>()))
        // The first room has none, or a look behind every door would be all that anybody needs.
        fun scrapIn(room: Int) = content.rules.home.scrap.let { if (room != ENTRY && random.loot.chance(it.percent)) listOf(it.item) else emptyList() }
        val below = cellar?.let { (type, above) ->
            Room(RoomId(types.size), type.id, seen = false, SearchState.UNTOUCHED, stacksOf(findsIn(type, moreFinds, random.loot) + scrapIn(types.size)), floor = emptyList(), areas[above], under = RoomId(above))
        }
        val prizeRoom = if (building.feature is Loft) RoomId(types.size) else farthest(types.indices.filter { types[it].id in building.prize.rooms && it != ENTRY }, passages, random.loot)

        // A door in the floor belongs to one room on each side, and so does any other. A window or a way out has only one.
        fun Room.furnished() = copy(furniture = placer.furnish(this.type, area, passages.filter { it.from == this.id || it.to == this.id }.map { it.spot }, things))

        return Building(
            id = id,
            type = type,
            rooms = (areas.mapIndexed { index, area ->
                val early = if (index == weaponRoom) listOf(weapon) else emptyList()
                val food = if (index == mealRoom) listOf(meal) else emptyList()
                val loot = keys[index].orEmpty() + stacksOf(finds[index] + early + food + parts[index].orEmpty() + scrapIn(index))
                Room(RoomId(index), types[index].id, seen = false, SearchState.UNTOUCHED, loot, floor = emptyList(), area)
            } + listOfNotNull(below)).map { it.furnished() },
            passages = passages,
            frontDoor = PassageId(0),
            meal = Meal(RoomId(mealRoom), meal),
            prize = Prize(prizeRoom, building.prize.holds.map { ItemStack(it.item, it.count) }),
            feature = Feature(
                when (val feature = building.feature) {
                    is Bell -> types.roomOf(feature.room)
                    is Lever -> types.roomOf(feature.room)
                    is Bench -> types.roomOf(feature.room)
                    is Gas -> types.roomOf(feature.room)
                    is SleepingWard -> types.roomOf(feature.room)
                    is Alarm, is Vault -> prizeRoom
                    is Ladder -> RoomId(types.size)
                    is Dominoes -> types.roomOf(feature.room)
                    is Crane -> types.roomOf(feature.room)
                    is Glass, is ThickWalls -> RoomId(ENTRY)
                },
            ),
        )
    }

    /** The one of these [rooms] with the most doors between it and the way in, whether or not they are locked. */
    private fun farthest(rooms: List<Int>, passages: List<Passage>, random: RandomStream): RoomId {
        val doors = passages.filterIsInstance<Door>().mapNotNull { door -> door.to?.let { door.from.value to it.value } }
        val away = mutableMapOf(ENTRY to 0)
        val next = ArrayDeque(listOf(ENTRY))
        while (next.isNotEmpty()) {
            val room = next.removeFirst()
            for (other in doors.neighborsOf(room)) if (other !in away) {
                away[other] = away.getValue(room) + 1
                next += other
            }
        }
        val most = rooms.maxOf(away::getValue)
        return RoomId(random.pick(rooms.filter { away[it] == most }))
    }

    private fun List<RoomType>.roomOf(type: RoomTypeId) = RoomId(indexOfFirst { it.id == type })

    /** By a wall of this [area], in a square that no way opens into. A tiny room can have a way in every square, and then only the piece of wall is free. */
    private fun freeSpot(area: Area, ways: List<Passage>, random: RandomStream): WallSpot {
        val walls = Side.entries.flatMap(area::wall)
        val used = ways.flatMap { listOf(it.spot.x to it.spot.y, it.spot.beyond()) }.toSet()
        val openings = ways.flatMap { listOf(it.spot.x to it.spot.y to it.spot.beyond(), it.spot.beyond() to (it.spot.x to it.spot.y)) }.toSet()
        return random.pick(walls.filter { it.x to it.y !in used }.ifEmpty { walls.filter { it.x to it.y to it.beyond() !in openings } })
    }

    /** The square on the other side of the wall. */
    private fun WallSpot.beyond() = when (side) {
        Side.TOP -> x to y - 1
        Side.BOTTOM -> x to y + 1
        Side.LEFT -> x - 1 to y
        Side.RIGHT -> x + 1 to y
    }

    /** The entry comes first. */
    private fun roomTypes(building: BuildingType, count: Int, random: RandomStream): List<RoomType> {
        val others = building.always.toMutableList<RoomTypeId>()
        val sometimes = building.sometimes.toMutableList()
        while (others.size < count - 1) {
            val choice = random.pickWeighted(sometimes) { it.weight }
            sometimes -= choice
            others += choice.room
        }
        return (listOf(building.entry) + others).map(content.rooms::getValue)
    }

    /**
     * Where the survivor can walk without opening any shut door. The entry is only among them when there is nowhere else,
     * because being handed something at the front door is dull.
     */
    private fun openRooms(doors: List<Door>): List<Int> {
        val open = openDoors(doors)
        val reachable = mutableListOf(ENTRY)
        var next = 0
        while (next < reachable.size) {
            val room = reachable[next++]
            reachable += open.neighborsOf(room).filter { it !in reachable }
        }
        return reachable.drop(1).ifEmpty { reachable }
    }

    /** Only in open rooms, so no key is ever behind its own door. */
    private fun placeKeys(doors: List<Door>, random: RandomStream): Map<Int, List<ItemStack>> {
        val spots = openRooms(doors)
        return doors.filter { it.state == DoorState.LOCKED }.mapNotNull { it.key }.distinct()
            .groupBy({ random.pick(spots) }, { ItemStack(it, 1) })
    }

    private fun findsIn(type: RoomType, more: Int, random: RandomStream): List<ItemTypeId> =
        List(random.pick(type.finds) + if (type.finds.max > 0) more else 0) { random.pickWeighted(type.loot) { it.weight }.item }

    /**
     * Everything one recipe needs, all in one room, as if someone had been about to make it. Parts that lie apart hardly
     * ever meet in one pack.
     */
    private fun recipeParts(spots: List<Int>, random: RandomStream): Map<Int, List<ItemTypeId>> {
        val recipe = random.pick(content.recipes.values.toList())
        val tool = if (recipe.tools.isEmpty()) emptyList() else listOf(random.pick(recipe.tools))
        return mapOf(random.pick(spots) to recipe.uses.flatMap { part -> List(part.count) { part.item } } + tool)
    }

    private fun stacksOf(items: List<ItemTypeId>): List<ItemStack> =
        items.groupingBy { it }.eachCount().map { (item, count) -> ItemStack(item, count) }

    /** The rooms on each side of every inside door that is open from the start. */
    private fun openDoors(passages: List<Passage>): List<Pair<Int, Int>> =
        passages.filterIsInstance<Door>().filter { it.state == DoorState.UNLOCKED }.mapNotNull { door ->
            door.to?.let { door.from.value to it.value }
        }
}

/** Keeps the chances of the furniture apart from all others. */
private const val FURNITURE = 0x66726E69L

/** The entry is always the first room. */
private const val ENTRY = 0

/** A passage waiting for its number. */
private typealias NewPassage = (PassageId) -> Passage

private data class InsideDoor(
    val from: Int,
    val to: Int,
    val spot: WallSpot,
    val state: DoorState = DoorState.UNLOCKED,
    val key: ItemTypeId? = null,
)

/**
 * Grows outward from the entry until every room has a door from one it opens off, then adds a few more so there
 * are loops.
 */
private fun insideDoors(
    areas: List<Area>,
    types: List<RoomType>,
    building: BuildingType,
    random: RandomStream,
): List<InsideDoor> {
    fun opensOff(room: Int, other: Int) = types[other].id in building.layoutOf(types[room].id).opensOff
    val possible = areas.indices.flatMap { from ->
        (from + 1..areas.lastIndex).filter { opensOff(it, from) || opensOff(from, it) }.mapNotNull { to ->
            areas[from].wallTo(areas[to]).takeIf { it.isNotEmpty() }?.let { InsideDoor(from, to, random.pick(it)) }
        }
    }
    val connected = mutableSetOf(ENTRY)
    val needed = mutableListOf<InsideDoor>()
    while (connected.size < areas.size) {
        val door = random.pick(
            possible.filter {
                (it.from in connected && it.to !in connected && opensOff(it.to, it.from)) ||
                    (it.to in connected && it.from !in connected && opensOff(it.from, it.to))
            },
        )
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
    building: BuildingType,
    random: RandomStream,
): List<NewPassage> {
    var result = doors
    val locked = mutableSetOf<Int>()
    for ((key, rooms) in types.indices.filter { it != ENTRY }.groupBy { types[it].key }) {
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

/** The front door comes first. Then perhaps a back door, and windows wherever there is wall left. */
private fun exits(
    areas: List<Area>,
    types: List<RoomType>,
    outside: Area,
    building: BuildingType,
    random: RandomStream,
): List<NewPassage> {
    val used = mutableSetOf<WallSpot>()
    fun door(room: Int, side: Side): NewPassage {
        val spot = random.pick(areas[room].wall(side)).also(used::add)
        return { id -> Door(id, RoomId(room), null, DoorState.UNLOCKED, key = null, spot) }
    }
    return buildList {
        add(door(ENTRY, Side.BOTTOM))
        if (random.chance(building.chances.backDoorPercent)) {
            val rooms = areas.indices.filter { building.layoutOf(types[it].id).backDoor }
            // At the back if it can be, and otherwise on a side. With neither, there is no back door.
            val spots = listOf(listOf(Side.TOP), listOf(Side.LEFT, Side.RIGHT)).map { sides ->
                rooms.flatMap { room -> sides.filter { areas[room].isOnEdge(outside, it) }.map { room to it } }
            }
            spots.firstOrNull { it.isNotEmpty() }?.let { choices ->
                val (room, side) = random.pick(choices)
                add(door(room, side))
            }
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

private fun List<Pair<Int, Int>>.neighborsOf(room: Int): List<Int> =
    mapNotNull { (a, b) -> if (a == room) b else if (b == room) a else null }.distinct()
