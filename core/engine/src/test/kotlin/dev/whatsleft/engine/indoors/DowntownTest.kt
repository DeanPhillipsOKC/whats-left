package dev.whatsleft.engine.indoors

import dev.whatsleft.content.Crane
import dev.whatsleft.content.Dominoes
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.Glass
import dev.whatsleft.content.Loft
import dev.whatsleft.content.ThickWalls
import dev.whatsleft.content.Vault
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Done when, W-130: each of the six new kinds of buildings has a rule of its own. */
class DowntownTest : TwoRooms() {
    private inline fun <reified F : FeatureType> rule(): F = content.buildings.values.firstNotNullOf { it.feature as? F }

    /** The two rooms are of these types and have been seen, in a building with the rule [F], which works in the room with this id. */
    private inline fun <reified F : FeatureType> GameState.of(room: Int, first: RoomTypeId? = null, second: RoomTypeId? = null): GameState {
        val type = content.buildings.values.first { it.feature is F }.id
        val rooms = raid.building.rooms.mapIndexed { index, it -> it.copy(type = listOf(first, second)[index] ?: it.type, seen = true) }
        return copy(raid = raid.copy(building = raid.building.copy(type = type, feature = Feature(RoomId(room)), rooms = rooms)))
    }

    private fun GameState.can(action: GameAction) = action in engine.legalActions(this)

    private val use = IndoorAction.UseFeature(YOU)

    @Test
    fun `everybody sees through the glass in the offices, and nobody walks through it`() {
        val rooms = rule<Glass>().rooms
        // Far from the door, which is shut.
        val state = rooms(Place(22, 28), dead(1, 40, 28, mood = Mood.IDLE), door = way.copy(state = DoorState.LOCKED))
        assertFalse(content.groundOf(state.raid).canSee(Place(22, 28), Place(40, 28)))
        val glass = state.of<Glass>(0, rooms[0], rooms[1])
        val ground = content.groundOf(glass.raid)
        assertTrue(ground.canSee(Place(22, 28), Place(40, 28)) && ground.canSee(Place(40, 28), Place(22, 28)))
        assertFalse(ground.connects(Place(22, 28), Place(40, 28)))
        // The wall to any other room is like all walls.
        assertFalse(content.groundOf(state.of<Glass>(0, rooms[0]).raid).canSee(Place(22, 28), Place(40, 28)))
        // With a way around, whoever sees them comes.
        val open = rooms(Place(22, 28), dead(1, 40, 28, mood = Mood.IDLE))
        assertEquals(Mood.IDLE, open.passes().state.dead(1).mood)
        assertEquals(Mood.HUNTING, open.of<Glass>(0, rooms[0], rooms[1]).passes().state.dead(1).mood)
    }

    @Test
    fun `the offices are seen from the door, but for whoever waits in there`() {
        val rooms = rule<Glass>().rooms
        for (seed in 1L..40L) {
            val raid = generator.start(seed, BuildingTypeId("building.offices")).state.raid
            for (room in raid.building.rooms) assertEquals(room.id == RoomId(0) || room.type in rooms && room.id != raid.meeting?.room, room.seen, "$seed $room")
        }
    }

    @Test
    fun `the vault has to be cracked, loudly, and nothing else opens it`() {
        val vault = rule<Vault>()
        val state = rooms(Place(4, 28)).of<Vault>(0).let { it.copy(raid = it.raid.copy(building = it.raid.building.copy(prize = Prize(RoomId(0), listOf(ItemStack(BANDAGE, 1)))))) }
        val open = IndoorAction.OpenPrize(YOU)
        assertEquals(vault.forced, engine.cost(state, open))
        assertFalse(state.can(use))
        val step = state.does(open)
        assertEquals(vault.forced.turns, step.turns())
        assertTrue(step.state.raid.building.prize.opened)
        assertEquals(vault.forced.noise, step.events.filterIsInstance<RaidEvent.NoiseMade>().sumOf { it.noise })
    }

    @Test
    fun `in the hotel nobody hears what is done in the next room`() {
        fun state(x: Int) = rooms(Place(20, 28), dead(1, x, 28, EnemyKind.SLEEPER, Mood.ASLEEP), loot = emptyList())
        val loud = content.rules.noise.wakeSleepers.at
        fun GameState.wakes() = copy(raid = raid.copy(noise = loud - 1)).with { crowd -> crowd.copy(people = crowd.people.mapValues { (_, it) -> it.copy(noise = 10) }) }.passes().events.any { it is IndoorEvent.DeadHeard }
        assertTrue(state(44).wakes())
        assertFalse(state(44).of<ThickWalls>(0).wakes())
        assertTrue(state(6).of<ThickWalls>(0).wakes(), "It is in the same room")
    }

    @Test
    fun `one clothes rack takes the next ones down with it`() {
        val rack = content.furniture.values.first { it.topples && it.rows != null }
        val (wide, deep) = rack.width.coerceAtMost(16) to rack.depth
        // Three of them behind each other, with a dead one in front of the last.
        val racks = (0..2).map { Furniture(rack.id, Box(8, 4 + it * (deep + rack.rows!!.gap), wide, deep), Side.TOP) }
        fun GameState.racks() = copy(raid = raid.copy(building = raid.building.copy(rooms = raid.building.rooms.map { if (it.id == RoomId(0)) it.copy(furniture = racks) else it })))
        val last = racks.last().box
        val dead = dead(1, 14, last.y + last.height + 3)
        val start = rooms(Place(6, 4), dead).racks()
        val pull = IndoorAction.PullOver(YOU, RoomId(0), 0)
        assertFalse(start.can(pull), "Anywhere else only one falls, and nobody is under it")
        val store = start.of<Dominoes>(0, rule<Dominoes>().room)
        assertTrue(store.can(pull))
        val step = store.does(pull)
        assertEquals(listOf(0, 1, 2), step.events.filterIsInstance<IndoorEvent.PulledOver>().map { it.index })
        assertTrue(step.state.room().furniture.all { it.fallen })
        assertTrue(step.state.crowd().dead.isEmpty())
        // The one behind it stays where it is.
        val other = store.does(IndoorAction.PullOver(YOU, RoomId(0), 1))
        assertEquals(listOf(false, true, true), other.state.room().furniture.map { it.fallen })
    }

    @Test
    fun `the load of the crane comes down on the middle of the freight floor, once`() {
        val crane = rule<Crane>()
        fun state(vararg dead: Dead, mara: Place? = null) = rooms(Place(4, 28), *dead, mara = mara).of<Crane>(0, crane.room, crane.over)
        val before = state(dead(1, 48, 16, mood = Mood.IDLE), dead(2, 54, 18, mood = Mood.IDLE), dead(3, 60, 30, mood = Mood.IDLE))
        assertTrue(before.can(use))
        val step = before.does(use)
        assertEquals(listOf(EnemyId(3)), step.state.crowd().dead.map { it.id }, "The one in the corner is too far away")
        assertEquals(crane.crash, step.state.raid.lures.single().noise)
        assertFalse(step.state.can(use))
        assertFalse(state(mara = Place(48, 16)).can(use), "Mara is under it")
        val unseen = before.raid.building.let { it.copy(rooms = it.rooms.map { room -> if (room.type == crane.over) room.copy(seen = false) else room }) }
        assertFalse(before.copy(raid = before.raid.copy(building = unseen)).can(use), "Nobody has seen where it hangs")
    }

    @Test
    fun `from the hayloft they can jump out, which hurts and never kills`() {
        val loft = rule<Loft>()
        val state = rooms(Place(12, 12), dead(1, 20, 12)).of<Loft>(0)
        for (health in listOf(state.survivor.health, 1)) {
            val step = state.copy(people = state.people.withPerson(state.survivor.copy(health = health))).does(use)
            assertEquals(RaidStatus.LEFT, step.state.raid.status)
            assertEquals((health - loft.hurts).coerceAtLeast(1), step.state.survivor.health)
            assertEquals(listOf(health - step.state.survivor.health), step.events.filterIsInstance<IndoorEvent.PersonJumped>().map { it.damage })
            assertTrue(step.events.none { it is FightEvent.PersonFell })
        }
        assertFalse(rooms(Place(12, 12)).of<Loft>(1).can(use), "Not from downstairs")
    }
}
