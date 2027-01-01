package dev.whatsleft.worldgen

import dev.whatsleft.content.Alarm
import dev.whatsleft.content.Bell
import dev.whatsleft.content.Bench
import dev.whatsleft.content.Crane
import dev.whatsleft.content.Dominoes
import dev.whatsleft.content.Glass
import dev.whatsleft.content.Ladder
import dev.whatsleft.content.ThickWalls
import dev.whatsleft.content.Vault
import dev.whatsleft.content.Gas
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Lever
import dev.whatsleft.content.Recipe
import dev.whatsleft.content.SleepingWard
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.model.*
import dev.whatsleft.testing.many
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

private val content = loadContent()
private val generator = BuildingGenerator(content)

private fun build(type: BuildingTypeId, seed: Long, random: RandomStreams = RandomStreams.fromSeed(seed)) =
    generator.generate(BuildingId(1), type, random)

/** Every type of building for each of 10,000 seeds in the deep check. Built once for all tests, because that takes longer than checking. */
private val buildings: List<Pair<Building, String>> by lazy {
    content.buildings.keys.flatMap { type -> (1L..many(deep = 10_000, everyday = 1_000)).map { type to it } }.parallelStream()
        .map { (type, seed) -> build(type, seed) to "${type.value} from seed $seed" }.toList()
}

class BuildingGeneratorTest {
    /** Asks for each point of a room whether somebody fits there and can walk there [from] its first door. */
    private fun Room.floor(from: Place): (Place) -> Boolean {
        val solid = furniture.flatMap { it.solid }
        val (left, top) = area.x * POINTS_PER_SQUARE to area.y * POINTS_PER_SQUARE
        val (columns, rows) = area.width * POINTS_PER_SQUARE to area.height * POINTS_PER_SQUARE
        val fits = BooleanArray(columns * rows) { index ->
            val (x, y) = index % columns + left to index / columns + top
            val inside = index % columns in WALL + BODY..columns - WALL - BODY && index / columns in WALL + BODY..rows - WALL - BODY
            inside && solid.none { x + BODY > it.x && x - BODY < it.right && y + BODY > it.y && y - BODY < it.bottom }
        }
        val been = BooleanArray(fits.size)
        val next = ArrayDeque(listOf((from.y - top) * columns + from.x - left))
        while (next.isNotEmpty()) {
            val at = next.removeLast()
            if (!fits[at] || been[at]) continue
            been[at] = true
            // Nobody fits at the edge, so none of these is outside.
            for (step in listOf(1, -1, columns, -columns)) if (fits[at + step] && !been[at + step]) next += at + step
        }
        return { (x, y) -> x - left in 0..<columns && y - top in 0..<rows && been[(y - top) * columns + x - left] }
    }

    @Test
    fun `furniture leaves a way from every door to every other one and to the front of each piece`() = forEveryBuilding { building, name ->
        for (room in building.rooms) {
            // Seen from this side of the wall.
            val doors = building.passages.filter { it.from == room.id || it.to == room.id }.map { way ->
                val (x, y) = way.spot
                if (way.from == room.id || room.under != null) way.spot else when (way.spot.side) {
                    Side.TOP -> WallSpot(x, y - 1, Side.BOTTOM)
                    Side.BOTTOM -> WallSpot(x, y + 1, Side.TOP)
                    Side.LEFT -> WallSpot(x - 1, y, Side.RIGHT)
                    Side.RIGHT -> WallSpot(x + 1, y, Side.LEFT)
                }.also { spot -> assertTrue(spot.x in room.area.x..<room.area.x + room.area.width && spot.y in room.area.y..<room.area.y + room.area.height, name) }
            }.map { it.doorstep() }
            val floor = room.floor(doors.first())
            assertTrue(doors.all(floor), "$name: a door of the ${room.type.value} is cut off")
            for (thing in room.furniture) assertTrue(floor(thing.front()), "$name: nobody gets to the ${thing.type.value} in the ${room.type.value}")
            for ((index, thing) in room.furniture.withIndex()) assertTrue(room.furniture.drop(index + 1).none { it.box.x < thing.box.right && thing.box.x < it.box.right && it.box.y < thing.box.bottom && thing.box.y < it.box.bottom }, "$name: two things in one place")
        }
    }

    @Test
    fun `most rooms have furniture, and every kind of it stands somewhere`() {
        val rooms = buildings.flatMap { it.first.rooms }
        assertTrue(rooms.count { it.furniture.isEmpty() } < rooms.size / 20, "${rooms.count { it.furniture.isEmpty() }} of ${rooms.size} are bare")
        assertEquals(emptySet(), content.furniture.keys - rooms.flatMap { room -> room.furniture.map { it.type } }.toSet())
    }

    private fun forEveryBuilding(check: (building: Building, name: String) -> Unit) =
        buildings.parallelStream().forEach { (building, name) -> check(building, name) }

    private fun Building.entry() = passages.first { it.id == frontDoor }.from

    private fun Building.upstairs() = rooms.filter { it.under == null }

    /** The way down to a cellar. */
    private fun Building.hatch() = rooms.firstOrNull { it.under != null }?.let { cellar -> passages.filterIsInstance<Door>().single { it.to == cellar.id } }

    @Test
    fun `what only one kind of building has is where the content says`() = forEveryBuilding { building, name ->
        val rule = content.buildings.getValue(building.type).feature
        val feature = checkNotNull(building.feature)
        val at = building.rooms.first { it.id == feature.room }
        assertEquals(false, feature.used)
        when (rule) {
            is Bell -> assertTrue(at.type == rule.room && building.rooms.count { it.type == rule.to } == 1, name)
            is Lever -> assertTrue(at.type == rule.room && building.rooms.count { it.type == rule.frees } == 1, name)
            is Bench -> assertEquals(rule.room, at.type, name)
            is Gas -> assertTrue(at.type == rule.room && at.id != building.entry(), name)
            is Alarm, is Vault -> assertEquals(building.prize.room, at.id, name)
            is SleepingWard -> {
                assertEquals(rule.room, at.type, name)
                val past = distancesFrom(building.entry(), building) { it.from != at.id && it.to != at.id }
                assertTrue(building.prize.room !in past && past.size > 2, name)
            }
            is Glass -> assertTrue(rule.rooms.containsAll(building.rooms.filter { it.id == building.entry() || building.typeOf(it.id) == "open_office" }.map { it.type }), name)
            is ThickWalls -> Unit
            is Dominoes -> {
                // At least two racks, one behind the other, with a way between them.
                val racks = at.furniture.filter { content.furniture.getValue(it.type).topples }
                assertTrue(at.type == rule.room && racks.map { it.box.y }.distinct().size >= 3, name)
            }
            is Crane -> assertTrue(at.type == rule.room && building.rooms.count { it.type == rule.over } == 1, name)
            is Ladder -> {
                val hatch = checkNotNull(building.hatch())
                val above = building.rooms.first { it.id == at.under }
                assertEquals(rule.room to rule.under, at.type to above.type, name)
                assertTrue(at.area == above.area && hatch.from == above.id && hatch.spot.x to hatch.spot.y in above.area.squares(), name)
                assertEquals(listOf(hatch), building.passages.filter { it.from == at.id || it.to == at.id }, name)
                val others = (building.passages - hatch).flatMap { listOf(it.spot.x to it.spot.y, it.spot.beyond()) }
                // In a tiny kitchen every square can have a way in.
                assertTrue(hatch.spot.x to hatch.spot.y !in others || others.containsAll(above.area.squares()), name)
            }
        }
        assertEquals(if (rule is Ladder) 1 else 0, building.rooms.count { it.under != null }, name)
    }

    private fun isKey(item: ItemTypeId) = ItemTag.KEY in content.items.getValue(item).tags

    /** Plays it out: walk, pick up keys and unlock with them, over and over. Nothing is ever forced. */
    private fun Building.explore(without: ItemTypeId? = null): Pair<Set<RoomId>, Set<ItemTypeId>> {
        val reached = mutableSetOf(entry())
        val keys = mutableSetOf<ItemTypeId>()
        do {
            val before = reached.size to keys.size
            keys += rooms.filter { it.id in reached }.flatMap { it.loot }.map { it.item }.filter(::isKey)
            for (door in passages.filterIsInstance<Door>()) {
                val to = door.to ?: continue
                val opens = door.state == DoorState.UNLOCKED ||
                    (door.state == DoorState.LOCKED && door.key != without && door.key in keys)
                if (opens && (door.from in reached || to in reached)) reached += setOf(door.from, to)
            }
        } while (before != reached.size to keys.size)
        return reached to keys
    }

    @Test
    fun `every room can be reached without forcing anything`() = forEveryBuilding { building, name ->
        assertEquals(building.rooms.map { it.id }.toSet(), building.explore().first, name)
    }

    @Test
    fun `no key is behind its own door`() = forEveryBuilding { building, name ->
        val needed = building.passages.filterIsInstance<Door>().filter { it.state == DoorState.LOCKED }
            .map { checkNotNull(it.key) }.toSet()
        for (key in needed) assertTrue(key in building.explore(without = key).second, "$key in $name")
        // No key without a lock, and never two of the same.
        val placed = building.rooms.flatMap { it.loot }.filter { isKey(it.item) }
        assertEquals(needed.map { ItemStack(it, 1) }.toSet(), placed.toSet(), name)
        assertEquals(needed.size, placed.size, name)
    }

    @Test
    fun `rooms fill the footprint without overlapping`() = forEveryBuilding { building, name ->
        val type = content.buildings.getValue(building.type)
        val squares = building.upstairs().flatMap { it.area.squares() }
        val width = squares.maxOf { it.first } + 1
        val height = squares.maxOf { it.second } + 1
        assertEquals(width * height, squares.size, name)
        assertEquals(squares.size, squares.toSet().size, name)
        assertTrue(width in type.width.min..type.width.max && height in type.height.min..type.height.max, name)
        assertTrue(building.upstairs().size in type.rooms.min..type.rooms.max, name)
        assertTrue(building.rooms.all { minOf(it.area.width, it.area.height) >= type.smallestSide }, name)
    }

    @Test
    fun `every passage sits in the wall it goes through`() = forEveryBuilding { building, name ->
        val roomAt = building.upstairs().flatMap { room -> room.area.squares().map { it to room.id } }.toMap()
        for (passage in building.passages - listOfNotNull(building.hatch()).toSet()) {
            assertEquals(passage.from, roomAt[passage.spot.x to passage.spot.y], name)
            assertEquals(passage.to, roomAt[passage.spot.beyond()], name)
        }
        assertEquals(building.passages.size, building.passages.map { it.spot }.toSet().size, name)
        assertEquals(building.passages.size, building.passages.map { it.id }.toSet().size, name)
    }

    @Test
    fun `the meal is in the room that everybody knows about`() = forEveryBuilding { building, name ->
        val room = building.rooms.first { it.id == building.meal.room }
        assertTrue(room.loot.any { it.item == building.meal.item } && ItemTag.FOOD in content.items.getValue(building.meal.item).tags, name)
        assertEquals(null, room.under, name)
    }

    @Test
    fun `the prize is in the farthest room it can be in`() = forEveryBuilding { building, name ->
        val type = content.buildings.getValue(building.type).prize
        val away = mutableMapOf(building.entry() to 0)
        val doors = building.insideDoors().flatMap { listOf(it.from to it.to!!, it.to!! to it.from) }
        while (away.size < building.rooms.size) away += doors.filter { it.first in away && it.second !in away }.map { it.second to away.getValue(it.first) + 1 }
        val rooms = building.rooms.filter { it.type in type.rooms && it.id != building.entry() }.map { it.id }
        assertTrue(building.prize.room in rooms && away.getValue(building.prize.room) == rooms.maxOf(away::getValue), name)
        assertEquals(type.holds.map { it.item to it.count }, building.prize.holds.map { it.item to it.count })
        assertEquals(false, building.prize.opened)
    }

    @Test
    fun `rooms and loot follow the content`() = forEveryBuilding { building, name ->
        val type = content.buildings.getValue(building.type)
        assertEquals(type.entry, building.rooms.first { it.id == building.entry() }.type, name)
        val roomTypes = building.upstairs().map { it.type }
        // Each room is accounted for once, so a store never gets two bathrooms.
        val spare = roomTypes.toMutableList()
        assertTrue((type.always + type.entry).all(spare::remove), name)
        val sometimes = type.sometimes.map { it.room }.toMutableList()
        assertTrue(spare.all(sometimes::remove), name)
        val early = type.earlyWeapon.map { it.item }
        var extra = 0
        var sets = 0
        var meals = 0
        for (room in building.rooms) {
            val roomType = content.rooms.getValue(room.type)
            val finds = room.loot.filterNot { isKey(it.item) || it.item == content.rules.home.scrap.item }
            assertEquals(finds.size, finds.map { it.item }.toSet().size, name)
            val odd = finds.map { it.item } - (roomType.loot.map { it.item } + early).toSet()
            // A meal lies somewhere in every building, also where there usually is none.
            meals += odd.count { ItemTag.FOOD in content.items.getValue(it).tags }
            val unusual = odd.filter { ItemTag.FOOD !in content.items.getValue(it).tags }
            if (unusual.isNotEmpty()) {
                // Everything for one recipe lies together, and in the entry only if every door from there is shut.
                val shutIn = building.insideDoors().none { it.state == DoorState.UNLOCKED && (it.from == room.id || it.to == room.id) }
                assertTrue((room.id != building.entry() || shutIn) && content.recipes.values.any { it.isIn(room) && it.needs().containsAll(unusual) }, name)
                sets++
            }
            val count = finds.sumOf { it.count }
            assertTrue(count >= roomType.finds.min, name)
            extra += (count - roomType.finds.max).coerceAtLeast(0)
        }
        // Only the early weapon, the meal and what one recipe needs come on top.
        val largestSet = content.recipes.values.maxOf { recipe -> recipe.uses.sumOf { it.count } + 1 }
        assertTrue(sets <= 1 && meals <= 1 && extra <= 2 + largestSet, name)
    }

    private fun Recipe.needs() = uses.map { it.item } + tools

    private fun Recipe.isIn(room: Room): Boolean {
        fun has(item: ItemTypeId, count: Int) = room.loot.any { it.item == item && it.count >= count }
        return uses.all { has(it.item, it.count) } && (tools.isEmpty() || tools.any { has(it, 1) })
    }

    @Test
    fun `each recipe has all it needs together in at least one building of five`() {
        for (recipe in content.recipes.values) {
            val with = buildings.count { (building, _) -> building.rooms.any { recipe.isIn(it) } }
            // A little less when there are fewer of them, because then luck counts.
            assertTrue(with > buildings.size / many(deep = 5, everyday = 6), "${recipe.id}: $with of ${buildings.size}")
        }
    }

    @Test
    fun `the first two rooms always hold something useful, and a weapon is at most one open door away`() =
        forEveryBuilding { building, name ->
            val entry = building.rooms.first { it.id == building.entry() }
            // Whichever room comes second, the entry alone is enough.
            assertTrue(entry.loot.any { content.items.getValue(it.item).worksOnItsOwn && !isKey(it.item) }, name)
            val next = building.insideDoors().filter { it.state == DoorState.UNLOCKED }
                .mapNotNull { if (it.from == entry.id) it.to else if (it.to == entry.id) it.from else null }
            val early = content.buildings.getValue(building.type).earlyWeapon.map { it.item }
            assertTrue(building.rooms.any { room -> (room.id == entry.id || room.id in next) && room.loot.any { it.item in early } }, name)
        }

    private fun Building.insideDoors() = passages.filterIsInstance<Door>().filter { it.to != null }

    private fun Building.typeOf(room: RoomId) = rooms.first { it.id == room }.type.value.removePrefix("room.")

    /** How many doors each room is from the front one, whatever state they are in. */
    private fun Building.doorsFromEntry(): Map<RoomId, Int> {
        val depth = mutableMapOf(entry() to 0)
        val queue = ArrayDeque(depth.keys)
        while (queue.isNotEmpty()) {
            val room = queue.removeFirst()
            for (door in insideDoors().filter { it.from == room || it.to == room }) {
                val other = if (door.from == room) checkNotNull(door.to) else door.from
                if (other !in depth) {
                    depth[other] = depth.getValue(room) + 1
                    queue += other
                }
            }
        }
        return depth
    }

    @Test
    fun `rooms open off the ones the content says`() = forEveryBuilding { building, name ->
        val rules = content.buildings.getValue(building.type).layout.associateBy { it.room }
        val typeOf = building.upstairs().associate { it.id to it.type }
        fun opensOff(room: RoomId, other: RoomId) =
            typeOf.getValue(other) in rules.getValue(typeOf.getValue(room)).opensOff

        val doors = (building.insideDoors() - listOfNotNull(building.hatch()).toSet()).map { it.from to checkNotNull(it.to) }
        for ((a, b) in doors) assertTrue(opensOff(a, b) || opensOff(b, a), "$a to $b in $name")
        // Following only doors in the direction the rules give still leads everywhere.
        val reached = mutableSetOf(building.entry())
        do {
            val before = reached.size
            for ((a, b) in doors) {
                if (a in reached && opensOff(b, a)) reached += b
                if (b in reached && opensOff(a, b)) reached += a
            }
        } while (reached.size > before)
        assertEquals(typeOf.keys, reached, name)
    }

    @Test
    fun `room sizes, the front and the back door follow the content`() = forEveryBuilding { building, name ->
        val type = content.buildings.getValue(building.type)
        val rules = type.layout.associateBy { it.room }
        for (room in building.upstairs()) {
            val sides = rules.getValue(room.type).sides
            rules.getValue(room.type).mostAcross?.let {
                assertTrue(minOf(room.area.width, room.area.height) <= it, "${room.type} in $name")
            }
            assertTrue(minOf(room.area.width, room.area.height) >= sides.min, "${room.type} in $name")
            assertTrue(maxOf(room.area.width, room.area.height) <= sides.max, "${room.type} in $name")
        }
        val bottom = building.rooms.maxOf { it.area.y + it.area.height }
        val front = building.rooms.filter { it.area.y + it.area.height == bottom }.map { it.id }
        assertTrue(building.entry() in front, name)
        if (type.entryFillsFront) assertEquals(listOf(building.entry()), front, name)
        for (door in building.passages.filter { it is Door && it.to == null && it.id != building.frontDoor }) {
            val room = building.rooms.first { it.id == door.from }
            assertTrue(rules.getValue(room.type).backDoor, name)
            assertTrue(door.spot.side != Side.BOTTOM, name)
        }
    }

    /** Spelled out here as well, so a slip in the content does not go unnoticed. */
    @Test
    fun `every type of building makes sense`() = forEveryBuilding { building, name ->
        val nextToEntry = building.insideDoors().filter { it.from == building.entry() || it.to == building.entry() }
            .map { building.typeOf(if (it.from == building.entry()) checkNotNull(it.to) else it.from) }
        val depth = building.doorsFromEntry()
        val fillsFront = building.rooms.first { it.id == building.entry() }.area.width ==
            building.rooms.maxOf { it.area.x + it.area.width }
        when (building.type.value) {
            "building.house" -> {
                assertTrue("living_room" in nextToEntry, name)
                for (room in building.rooms.filter { building.typeOf(it.id) in setOf("bedroom", "bathroom") }) {
                    assertTrue(depth.getValue(room.id) >= 2, "${room.type} in $name")
                }
            }
            "building.pharmacy", "building.hardware_store" -> {
                assertEquals("shop_floor", building.typeOf(building.entry()), name)
                assertTrue(fillsFront, name)
                assertTrue("break_room" !in nextToEntry, name)
                if (building.type.value == "building.pharmacy") assertTrue("pharmacy_counter" in nextToEntry, name)
            }
            "building.diner" -> {
                assertTrue(fillsFront, name)
                assertTrue("kitchen" in nextToEntry, name)
                assertTrue("storeroom" !in nextToEntry && "break_room" !in nextToEntry, name)
            }
            "building.clinic" -> {
                assertTrue("hallway" in nextToEntry, name)
                // Patients are only seen past the hallway.
                assertTrue(nextToEntry.none { it == "exam_room" || it == "ward" || it == "storeroom" }, name)
            }
            "building.school" -> {
                // Every classroom has its own door to the hallway.
                assertEquals(building.rooms.count { building.typeOf(it.id) == "classroom" }, nextToEntry.count { it == "classroom" }, name)
                assertTrue("gym" in nextToEntry, name)
            }
            "building.police_station" -> {
                assertTrue(fillsFront, name)
                assertTrue("squad_room" in nextToEntry, name)
                for (room in building.rooms.filter { building.typeOf(it.id) in setOf("cells", "evidence_room") }) {
                    assertTrue(depth.getValue(room.id) >= 2, "${room.type} in $name")
                }
            }
            "building.church" -> {
                assertTrue(fillsFront, name)
                assertTrue("vestry" in nextToEntry && "chapel" in nextToEntry, name)
                val nave = building.rooms.first { it.id == building.entry() }.area
                assertTrue(building.rooms.all { it.area.width * it.area.height <= nave.width * nave.height }, name)
            }
            "building.offices" -> {
                assertTrue(fillsFront && "open_office" in nextToEntry, name)
                assertTrue("office" !in nextToEntry, name)
            }
            "building.bank" -> {
                assertTrue(fillsFront && "guard_room" in nextToEntry, name)
                // One way in, and the vault is behind the guards.
                assertTrue(depth.getValue(building.prize.room) == 2 && building.passages.count { it.to == null } == 1, name)
            }
            "building.hotel" -> {
                assertTrue("corridor" in nextToEntry && "guest_room" !in nextToEntry, name)
                assertTrue(building.rooms.count { building.typeOf(it.id) == "guest_room" } >= 3, name)
            }
            "building.department_store", "building.freight_hall" -> {
                assertTrue(fillsFront, name)
                // One room is huge.
                assertTrue(building.rooms.first { building.typeOf(it.id) in setOf("freight_floor", "sales_floor") }.area.run { width * height } >= 25, name)
            }
            "building.barn" -> assertTrue(fillsFront && building.passages.count { it.to == null } == 1, name)
            else -> error("Say here what makes sense in ${building.type.value}")
        }
    }

    @Test
    fun `the same seed gives the same building`() {
        for (type in content.buildings.keys) {
            for (seed in 1L..many(deep = 500, everyday = 100)) assertEquals(build(type, seed), build(type, seed))
            assertNotEquals(build(type, 1), build(type, 2))
        }
    }

    @Test
    fun `loot rolls never change the floor plan`() {
        fun plan(building: Building) = building.passages to building.rooms.map { it.area to it.type }
        for (type in content.buildings.keys) {
            for (seed in 1L..many(deep = 500, everyday = 100)) {
                val otherLoot = RandomStreams(RandomStreams.fromSeed(seed).positions().copy(loot = seed))
                assertEquals(plan(build(type, seed)), plan(build(type, seed, otherLoot)))
            }
        }
    }

    @Test
    fun `locks, braces, windows and back doors all turn up`() {
        for (type in content.buildings.keys) {
            val passages = (1L..500L).flatMap { build(type, it).passages }
            assertEquals(
                setOf(DoorState.UNLOCKED, DoorState.LOCKED, DoorState.BRACED),
                passages.filterIsInstance<Door>().map { it.state }.toSet(),
            )
            val chances = content.buildings.getValue(type).chances
            assertEquals(chances.windowPercent > 0, passages.any { it is Window })
            assertEquals(chances.backDoorPercent > 0, passages.any { it is Door && it.to == null && it.id != PassageId(0) })
        }
    }

    @Test
    fun `a building takes under 200 ms`() {
        for (type in content.buildings.keys) {
            val slowest = (1L..many(deep = 1_000, everyday = 200)).maxOf { seed -> measureTime { build(type, seed) } }
            assertTrue(slowest < 200.milliseconds, "The slowest ${type.value} took $slowest")
        }
    }

    private fun Area.squares() = (x..<x + width).flatMap { x -> (y..<y + height).map { x to it } }
}
