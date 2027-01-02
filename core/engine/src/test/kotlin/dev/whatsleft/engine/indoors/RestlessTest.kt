package dev.whatsleft.engine.indoors

import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.fight.DeadMove
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.fight.fidget
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.thudAt
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.DoorState
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.Facing
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Place
import dev.whatsleft.model.RandomStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Done when, W-135: a room full of the dead is no row of free kills. */
class RestlessTest : TwoRooms() {
    private val away = Facing(1, 0)
    private val strike = FightAction.Strike(YOU, EnemyId(1))

    /** One right in front of you with its back to you, and nobody else has seen you. */
    private fun victim(mood: Mood = Mood.IDLE) = dead(1, 8, 4, mood = mood, facing = away).copy(health = 1)

    /** A body falls at your feet, and the turn passes. */
    private fun GameState.thud() = Draft(this).apply { thudAt(Place(4, 4)) }.state.passes()

    @Test
    fun `however quiet the blow, everybody awake in the room turns to the body, and is after you in its next turn if it sees you`() {
        val before = rooms(Place(4, 4), victim(), dead(2, 24, 6, mood = Mood.IDLE, facing = away), dead(3, 26, 24, mood = Mood.IDLE, facing = away))
        assertEquals(rules.quietNoise, engine.cost(before, strike).noise)
        val step = before.does(strike)
        assertEquals(setOf(2, 3), step.events.filterIsInstance<IndoorEvent.DeadHeard>().map { it.target.value }.toSet())
        for (id in 2..3) step.state.dead(id).run { assertTrue(mood == Mood.IDLE && goes != null && facing.dx < 0, "$this") }
        // For a whole turn it can be seen, and nobody is bitten.
        assertEquals(emptyList(), step.bites())
        assertEquals(emptyMap(), engine.deadMoves(step.state).filterValues { it is DeadMove.Bite })
        val next = step.state.passes()
        assertEquals(emptyList(), next.bites())
        assertEquals(Mood.HUNTING, next.state.dead(2).mood)
    }

    @Test
    fun `sleepers stir the first time, and are up and after you the second time`() {
        val before = rooms(Place(4, 4), dead(2, 24, 20, EnemyKind.SLEEPER, Mood.ASLEEP))
        val once = before.thud()
        assertEquals(listOf(IndoorEvent.DeadStirred(EnemyId(2))), once.events.filterIsInstance<IndoorEvent.DeadStirred>())
        assertEquals(Mood.ASLEEP to 1, once.state.dead(2).run { mood to stirred })
        val twice = once.state.passes().state.thud()
        assertEquals(Mood.HUNTING to YOU, twice.state.dead(2).run { mood to after })
        assertEquals(Interruption.WOKE, twice.stop()?.why)
        assertEquals(emptyList(), twice.bites())
    }

    @Test
    fun `two bodies in one turn are heard once`() {
        val two = Draft(rooms(Place(4, 4), dead(2, 24, 20, EnemyKind.SLEEPER, Mood.ASLEEP))).apply { repeat(2) { thudAt(Place(4, 4)) } }.state.passes()
        assertEquals(1, two.state.dead(2).stirred)
        assertEquals(emptyList(), two.state.crowd().thuds)
    }

    @Test
    fun `somebody alone in a room dies in silence, and next door nobody knows`() {
        val open = way.copy(state = DoorState.BROKEN)
        val step = rooms(Place(4, 4), victim(Mood.ASLEEP), dead(2, 40, 20, mood = Mood.IDLE, facing = away), dead(3, 50, 8, EnemyKind.SLEEPER, Mood.ASLEEP), door = open).does(strike)
        assertEquals(emptyList(), step.events.filter { it is IndoorEvent.DeadHeard || it is IndoorEvent.DeadStirred || it is FightEvent.DeadNoticed })
        assertEquals(0, step.state.dead(3).stirred)
    }

    @Test
    fun `a door that gives way is heard on both sides of it`() {
        val locked = way.copy(state = DoorState.LOCKED)
        val state = rooms(Place(20, 14), dead(2, 4, 28, EnemyKind.SLEEPER, Mood.ASLEEP), dead(3, 60, 28, EnemyKind.SLEEPER, Mood.ASLEEP), door = locked)
        val force = IndoorAction.Force(YOU, way.id)
        val open = (1L..60L).firstNotNullOf { seed -> state.does(force, seed).takeIf { step -> step.events.any { it is RaidEvent.DoorChanged } } }.state
        assertEquals(listOf(1, 1), listOf(2, 3).map { open.dead(it).stirred })
    }

    @Test
    fun `right behind one that stands around you are noticed, and two steps back you are not`() {
        fun notices(x: Int) = rooms(Place(x, 16), dead(1, 20, 16, mood = Mood.IDLE, facing = away)).passes().events.any { it is FightEvent.DeadNoticed }
        assertTrue(notices(15))
        assertTrue(!notices(12))
    }

    @Test
    fun `now and then they look to one side, and some go to the room next door and stay there`() {
        val open = way.copy(state = DoorState.BROKEN)
        val state = rooms(Place(4, 28), dead(1, 20, 4, mood = Mood.IDLE, facing = away), door = open)
        val after = (1L..1_000L).map { seed -> Draft(state).apply { fidget(content, RandomStream(seed)) }.state.dead(1) }
        val (gone, here) = after.partition { it.goes != null }
        assertTrue(here.count { it.facing != away } in 150..250, "${here.count { it.facing != away }}")
        assertTrue(here.all { it.facing == away || it.facing.dx == 0 }, "Never right around")
        assertTrue(gone.size in 20..65, "${gone.size}")
        val ground = content.groundOf(state.raid)
        assertTrue(gone.all { it.roams && ground.roomAt(it.goes!!)?.id == state.room(1).id })
        var walks = state.with { it.copy(dead = listOf(gone.first())) }
        for (turn in 1..30) if (walks.dead(1).roams) walks = walks.passes().state
        assertEquals(state.room(1).id to false, walks.dead(1).run { ground.roomAt(at)?.id to roams })
    }

    @Test
    fun `behind a shut door nobody wanders off`() {
        val state = rooms(Place(4, 28), dead(1, 20, 4, mood = Mood.IDLE, facing = away), door = way.copy(state = DoorState.LOCKED))
        assertTrue((1L..300L).all { Draft(state).apply { fidget(content, RandomStream(it)) }.state.dead(1).goes == null })
    }
}
