package dev.whatsleft.worldgen

import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

class BuildingGeneratorTest {
    private val content = loadContent()
    private val generator = BuildingGenerator(content)

    private fun build(type: BuildingTypeId, seed: Long, random: RandomStreams = RandomStreams.fromSeed(seed)) =
        generator.generate(BuildingId(1), type, random)

    /** Every type of building for each of 10,000 seeds. */
    private fun forEveryBuilding(check: (building: Building, name: String) -> Unit) {
        for (type in content.buildings.keys) {
            for (seed in 1L..10_000L) check(build(type, seed), "${type.value} from seed $seed")
        }
    }

    private fun Building.entry() = passages.first { it.id == frontDoor }.from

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
        val squares = building.rooms.flatMap { it.area.squares() }
        val width = squares.maxOf { it.first } + 1
        val height = squares.maxOf { it.second } + 1
        assertEquals(width * height, squares.size, name)
        assertEquals(squares.size, squares.toSet().size, name)
        assertTrue(width in type.width.min..type.width.max && height in type.height.min..type.height.max, name)
        assertTrue(building.rooms.size in type.rooms.min..type.rooms.max, name)
        assertTrue(building.rooms.all { minOf(it.area.width, it.area.height) >= type.smallestSide }, name)
    }

    @Test
    fun `every passage sits in the wall it goes through`() = forEveryBuilding { building, name ->
        val roomAt = building.rooms.flatMap { room -> room.area.squares().map { it to room.id } }.toMap()
        for (passage in building.passages) {
            assertEquals(passage.from, roomAt[passage.spot.x to passage.spot.y], name)
            assertEquals(passage.to, roomAt[passage.spot.beyond()], name)
        }
        assertEquals(building.passages.size, building.passages.map { it.spot }.toSet().size, name)
        assertEquals(building.passages.size, building.passages.map { it.id }.toSet().size, name)
    }

    @Test
    fun `rooms and loot follow the content`() = forEveryBuilding { building, name ->
        val type = content.buildings.getValue(building.type)
        assertEquals(type.entry, building.rooms.first { it.id == building.entry() }.type, name)
        val roomTypes = building.rooms.map { it.type }
        // Each room is accounted for once, so a store never gets two bathrooms.
        val spare = roomTypes.toMutableList()
        assertTrue((type.always + type.entry).all(spare::remove), name)
        val sometimes = type.sometimes.map { it.room }.toMutableList()
        assertTrue(spare.all(sometimes::remove), name)
        for (room in building.rooms) {
            val roomType = content.rooms.getValue(room.type)
            val finds = room.loot.filterNot { isKey(it.item) }
            assertTrue(finds.sumOf { it.count } in roomType.finds.min..roomType.finds.max, name)
            assertTrue(roomType.loot.map { it.item }.containsAll(finds.map { it.item }), name)
        }
    }

    @Test
    fun `the same seed gives the same building`() {
        for (type in content.buildings.keys) {
            for (seed in 1L..500L) assertEquals(build(type, seed), build(type, seed))
            assertNotEquals(build(type, 1), build(type, 2))
        }
    }

    @Test
    fun `loot rolls never change the floor plan`() {
        fun plan(building: Building) = building.passages to building.rooms.map { it.area to it.type }
        for (type in content.buildings.keys) {
            for (seed in 1L..500L) {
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
            assertTrue(passages.any { it is Window })
            assertTrue(passages.any { it is Door && it.to == null && it.id != PassageId(0) })
        }
    }

    @Test
    fun `a building takes under 200 ms`() {
        val type = content.buildings.keys.first()
        val slowest = (1L..1_000L).maxOf { seed -> measureTime { build(type, seed) } }
        assertTrue(slowest < 200.milliseconds, "The slowest took $slowest")
    }

    private fun Area.squares() = (x..<x + width).flatMap { x -> (y..<y + height).map { x to it } }
}
