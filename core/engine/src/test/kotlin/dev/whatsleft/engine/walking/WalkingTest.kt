package dev.whatsleft.engine.walking

import dev.whatsleft.content.Blocks
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.*
import dev.whatsleft.worldgen.BuildingGenerator
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

private val content = loadContent()

private fun isHigh(type: FurnitureId) = content.furniture.getValue(type).blocks == Blocks.VIEW

private fun ground(building: Building, open: (Passage) -> Boolean = { true }) = Ground(building, ::isHigh, open = open)

private val buildings = content.buildings.keys.flatMap { type -> (1L..50L).map { BuildingGenerator(content).generate(BuildingId(1), type, RandomStreams.fromSeed(it)) } }

class WalkingTest {
    private fun Building.start() = passages.first { it.id == frontDoor }.spot.doorstep()

    private fun Building.solid(below: Boolean) = rooms.filter { (it.under != null) == below }.flatMap { it.furniture }.flatMap { it.solid }

    private fun gapTo(place: Place, box: Box): Int =
        maxOf(box.x - place.x, place.x - box.right, box.y - place.y, place.y - box.bottom)

    @Test
    fun `nobody ends inside a wall, furniture or somebody else`() {
        for ((index, building) in buildings.withIndex()) {
            val ground = ground(building)
            val random = RandomStream(index.toLong())
            val floor = ground.waysFrom(building.start()).places
            val crowd = random.shuffled(floor).take(200).fold(emptyList<Place>()) { some, place -> if (some.size < 8 && ground.isFree(place, some)) some + place else some }
            val me = crowd.first()
            val others = crowd.drop(1)
            val ways = ground.waysFrom(me, others)
            for (place in ways.places) {
                assertTrue(building.solid(place.below).all { gapTo(place, it) >= BODY }, "In furniture at $place")
                assertTrue(others.all { it.below != place.below || hypot((it.x - place.x).toDouble(), (it.y - place.y).toDouble()) >= 0.7 * POINTS_PER_STEP }, "In somebody at $place")
                val inRoom = building.rooms.any { room -> (room.under != null) == place.below && gapTo(place, room.area.box()) <= -WALL - BODY }
                val inDoor = !place.below && building.passages.any { way -> way.spot.doorstep().let { abs(it.x - place.x) <= 4 && abs(it.y - place.y) <= 4 } }
                assertTrue(inRoom || inDoor, "In a wall at $place")
                assertNotNull(ground.roomAt(place), "Nowhere at $place")
            }
        }
    }

    @Test
    fun `every way is the shortest, goes one point at a time and is the same each time`() {
        for (building in buildings.filterIndexed { index, _ -> index % 4 == 0 }) {
            val ground = ground(building)
            val ways = ground.waysFrom(building.start())
            assertEquals(ways.places, ground.waysFrom(building.start()).places)
            assertEquals(ways.places.sortedBy { ways.lengthTo(it) }, ways.places)
            for (place in ways.places) {
                val here = ways.lengthTo(place)!!
                // No neighbor offers a shorter way.
                for (dx in -1..1) for (dy in -1..1) {
                    val beside = ways.lengthTo(Place(place.x + dx, place.y + dy, place.below)) ?: continue
                    assertTrue(here <= beside + if (dx != 0 && dy != 0) 14 else 10, "A detour to $place")
                }
            }
            for (place in ways.places.filterIndexed { index, _ -> index % 97 == 0 }) {
                val path = ways.pathTo(place)
                assertEquals(place, path.lastOrNull() ?: ways.from)
                for ((one, next) in (listOf(ways.from) + path).zipWithNext()) assertTrue(if (one.below == next.below) abs(one.x - next.x) <= 1 && abs(one.y - next.y) <= 1 else one.x == next.x && one.y == next.y)
                val halfway = ways.along(place, ways.lengthTo(place)!! / 2)
                assertTrue(halfway == ways.from || halfway in path)
                assertTrue(ways.lengthTo(halfway)!! <= ways.lengthTo(place)!! / 2)
            }
        }
    }

    @Test
    fun `open doors lead through the whole building, and shut ones nowhere`() {
        for (building in buildings) {
            val all = ground(building).let { ground -> ground.waysFrom(building.start()).places.mapNotNull { ground.roomAt(it)?.id }.toSet() }
            assertEquals(building.rooms.map { it.id }.toSet(), all)
            val shut = ground(building) { false }
            val from = building.passages.first { it.id == building.frontDoor }.from
            assertEquals(setOf(from), shut.waysFrom(building.start()).places.mapNotNull { shut.roomAt(it)?.id }.toSet())
        }
        assertTrue(buildings.any { building -> building.rooms.any { it.under != null } })
    }

    @Test
    fun `a walk is as long as its steps`() {
        val room = Room(RoomId(0), content.rooms.keys.first(), seen = true, SearchState.UNTOUCHED, emptyList(), emptyList(), Area(0, 0, 4, 4))
        val ground = ground(buildings.first().copy(rooms = listOf(room), passages = emptyList()))
        val ways = ground.waysFrom(Place(4, 4), atMost = steps(3))
        assertEquals(steps(3), ways.lengthTo(Place(16, 4)))
        assertNull(ways.lengthTo(Place(17, 4)))
        // Somebody in the way costs a little, and somebody all around costs everything.
        val around = ground.waysFrom(Place(4, 4), listOf(Place(8, 4)))
        assertTrue(around.lengthTo(Place(16, 4))!! in steps(3) + 1..steps(5))
        assertFalse(Place(8, 4) in around || Place(9, 5) in around)
        // Whoever is pressed against somebody still gets away.
        assertTrue(Place(16, 16) in ground.waysFrom(Place(4, 4), listOf(Place(5, 4))))
    }

    /** What the example does with fractions: three points of the line between two, each of them on something hard or not. */
    private fun touchesInTheExample(building: Building, one: Place, other: Place): Boolean {
        val (dx, dy) = other.x - one.x to other.y - one.y
        if (one.below != other.below || hypot(dx.toDouble(), dy.toDouble()) > 1.2 * POINTS_PER_STEP) return false
        return listOf(0.3, 0.5, 0.7).none { part ->
            val (x, y) = one.x + dx * part to one.y + dy * part
            building.solid(one.below).any { x > it.x + 0.5 && x < it.right - 0.5 && y > it.y + 0.5 && y < it.bottom - 0.5 }
        }
    }

    @Test
    fun `a touch goes both ways, not further than in the example, and never through a wall`() {
        var touches = 0
        for ((index, building) in buildings.withIndex()) {
            val open = ground(building)
            val shut = ground(building) { false }
            val random = RandomStream(index.toLong())
            val floor = open.waysFrom(building.start()).places
            repeat(40) {
                val one = floor[random.nextInt(floor.size)]
                for (dx in -6..6) for (dy in -6..6) {
                    val other = Place(one.x + dx, one.y + dy, one.below)
                    if (!open.fits(other)) continue
                    assertEquals(open.canTouch(one, other), open.canTouch(other, one))
                    if (open.canTouch(one, other)) {
                        touches++
                        assertTrue(touchesInTheExample(building, one, other), "$one touches $other")
                    }
                    if (shut.fits(one) && shut.fits(other) && shut.roomAt(one) != shut.roomAt(other)) assertFalse(shut.canTouch(one, other), "$one touches $other through a wall")
                }
            }
        }
        assertTrue(touches > 100_000, "$touches")
    }

    @Test
    fun `a look goes both ways, over a table, not through shelves, and through a door only when it is open`() {
        var through = 0
        for ((index, building) in buildings.withIndex()) {
            val open = ground(building)
            val shut = ground(building) { false }
            val floor = shut.places(building)
            val random = RandomStream(index.toLong())
            repeat(300) {
                val (one, other) = floor[random.nextInt(floor.size)] to floor[random.nextInt(floor.size)]
                assertEquals(open.canSee(one, other), open.canSee(other, one))
                if (shut.canSee(one, other)) assertEquals(shut.roomAt(one), shut.roomAt(other))
                if (shut.canSee(one, other)) assertTrue(open.canSee(one, other))
                if (open.canSee(one, other) && open.roomAt(one) != open.roomAt(other)) through++
            }
        }
        assertTrue(through > 500, "$through")
        val low = content.furniture.values.first { it.blocks == Blocks.WAY && it.solid.isEmpty() }
        val high = content.furniture.values.first { it.blocks == Blocks.VIEW }
        for (type in listOf(low, high)) {
            val thing = Furniture(type.id, Box(10, 14, 12, 4), Side.TOP)
            val room = Room(RoomId(0), content.rooms.keys.first(), seen = true, SearchState.UNTOUCHED, emptyList(), emptyList(), Area(0, 0, 4, 4), furniture = listOf(thing))
            val ground = ground(buildings.first().copy(rooms = listOf(room), passages = emptyList()))
            assertEquals(type == low, ground.canSee(Place(16, 6), Place(16, 26)))
            assertTrue(ground.canSee(Place(4, 6), Place(4, 26)))
            assertFalse(ground.canTouch(Place(16, 13), Place(16, 19)))
        }
    }

    private fun Ground.places(building: Building) = building.rooms.flatMap { room ->
        room.area.box().let { box -> (box.x..box.right).flatMap { x -> (box.y..box.bottom).map { y -> Place(x, y, room.under != null) } } }.filter(::fits)
    }

    @Test
    fun `somebody in between spoils a shot, and somebody beside it does not`() {
        val ground = ground(buildings.first())
        val (from, to) = Place(4, 4) to Place(24, 4)
        assertFalse(ground.isLineFree(from, to, listOf(Place(14, 5))))
        assertTrue(ground.isLineFree(from, to, listOf(Place(14, 6), Place(26, 4), Place(2, 4), Place(14, 4, below = true))))
    }

    @Test
    fun `all ways through the biggest building take under 10 ms`() {
        val biggest = buildings.maxBy { building -> building.rooms.sumOf { it.area.width * it.area.height } }
        val ground = ground(biggest)
        val times = (1..60).map { measureTime { ground.waysFrom(biggest.start()) } }.drop(20).sorted()
        assertTrue(times[times.size / 2] < 10.milliseconds, "${times[times.size / 2]}")
        println("All ways: ${times[times.size / 2]}, a new ground: ${measureTime { ground(biggest) }}")
    }
}
