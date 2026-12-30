package dev.whatsleft.engine.indoors

import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Done when, W-112: whoever searches walks from one thing to the next. */
class RoundsTest : TwoRooms() {
    private val shelves = Furniture(FurnitureId("furniture.shelves"), Box(10, 1, 14, 4), Side.TOP)
    private val desk = Furniture(FurnitureId("furniture.desk"), Box(1, 14, 8, 12), Side.LEFT)
    private val cabinet = Furniture(FurnitureId("furniture.cabinet"), Box(26, 26, 4, 4), Side.BOTTOM)
    private val plant = Furniture(FurnitureId("furniture.plant"), Box(1, 27, 4, 4), Side.BOTTOM)
    private val fast = IndoorAction.Search(YOU, SearchCare.FAST)

    private fun GameState.with(vararg things: Furniture) = copy(raid = raid.copy(building = raid.building.copy(rooms = raid.building.rooms.map { if (it.id == RoomId(0)) it.copy(furniture = things.toList()) else it })))

    private fun List<Any>.stops() = filterIsInstance<IndoorEvent.SearchedAt>()

    private fun Furniture.has(place: Place) = place.x in box.x..box.x + box.width && place.y in box.y..box.y + box.height

    @Test
    fun `whoever searches goes to every thing and works there, the nearest first`() {
        val step = rooms(Place(12, 12)).with(cabinet, desk, shelves, plant).does(careful)
        val stops = step.events.stops()
        assertEquals(3, stops.size)
        assertEquals(setOf(shelves, desk, cabinet), stops.map { stop -> listOf(shelves, desk, cabinet).single { it.has(stop.what) } }.toSet())
        assertTrue(!cabinet.has(stops.first().what))
        assertEquals(stops.last { it.path.isNotEmpty() }.path.last(), step.state.crowd().people.getValue(YOU).at)
        assertEquals(3, step.turns())
        assertEquals(step.events, rooms(Place(12, 12)).with(cabinet, desk, shelves, plant).does(careful).events)
    }

    @Test
    fun `one turn can visit more than one thing, and the one that was tapped comes first`() {
        for ((index, first) in listOf(cabinet, desk, shelves).withIndex()) {
            val stops = rooms(Place(12, 12)).with(cabinet, desk, shelves).does(fast.copy(room = RoomId(0), first = index)).run { assertEquals(1, turns()); events.stops() }
            assertTrue(stops.size >= 2)
            assertTrue(first.has(stops.first().what), "$stops")
        }
    }

    @Test
    fun `an empty room is searched along its walls`() {
        for (action in listOf(careful, fast)) {
            val stops = rooms(Place(16, 16)).does(action).events.stops()
            assertTrue(stops.size >= 2 && stops.map { it.what }.distinct().size == stops.size)
            assertTrue(stops.all { minOf(it.what.x, 32 - it.what.x, it.what.y, 32 - it.what.y) <= 3 }, "$stops")
        }
    }

    @Test
    fun `whoever is stopped stands where they were working, and the rest is searched later`() {
        val begun = rooms(Place(12, 12), dead(1, 24, 24, EnemyKind.SLEEPER, Mood.ASLEEP)).with(cabinet, desk, shelves).does(careful)
        assertEquals(2, begun.stop()?.turnsLeft)
        val first = begun.events.stops().single()
        assertEquals(first.path.lastOrNull() ?: Place(12, 12), begun.state.crowd().people.getValue(YOU).at)
        val rest = begun.state.with { it.copy(dead = emptyList()) }.does(careful)
        assertEquals(3, (rest.events.stops() + first).map { it.what }.distinct().size)
        assertEquals(2, rest.turns())
        // Or with another one of them first.
        val left = listOf(cabinet, desk, shelves).indexOfLast { thing -> !thing.has(first.what) }
        val other = begun.state.with { it.copy(dead = emptyList()) }.does(careful.copy(room = RoomId(0), first = left))
        assertTrue(listOf(cabinet, desk, shelves)[left].has(other.events.stops().first().what))
    }

    @Test
    fun `what is found, the turns and the noise are the same wherever they go`() {
        for (seed in 1L..40L) for (action in listOf(careful, fast)) {
            val steps = listOf(rooms(Place(12, 12)), rooms(Place(12, 12)).with(cabinet, desk, shelves), rooms(Place(28, 12)).with(desk)).map { it.does(action, seed) }
            for (step in steps) {
                assertEquals(steps[0].state.survivor.pack.toSet(), step.state.survivor.pack.toSet())
                assertEquals(steps[0].turns() to steps[0].state.raid.noise, step.turns() to step.state.raid.noise)
            }
        }
    }

    @Test
    fun `every find comes right after the thing it was in`() {
        val events = rooms(Place(12, 12)).with(cabinet, desk, shelves).does(careful).events.filter { it is IndoorEvent.SearchedAt || it is RaidEvent.ItemFound || it is RaidEvent.TurnPassed }
        assertTrue(events.first() is IndoorEvent.SearchedAt)
        for ((before, found) in events.zipWithNext()) if (found is RaidEvent.ItemFound) assertTrue(before !is RaidEvent.TurnPassed)
    }

    @Test
    fun `in a fight nobody searches their way out of reach`() {
        val state = rooms(Place(12, 12), dead(1, 8, 12)).with(cabinet)
        val step = state.does(careful)
        assertEquals(Place(12, 12), step.state.crowd().people.getValue(YOU).at)
        assertTrue(content.groundOf(state.raid).fits(step.state.crowd().people.getValue(YOU).at))
    }
}
