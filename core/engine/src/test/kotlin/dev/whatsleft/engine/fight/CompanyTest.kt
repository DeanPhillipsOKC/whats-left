package dev.whatsleft.engine.fight

import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.order.doneBy
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.MARA
import dev.whatsleft.engine.indoors.TwoRooms
import dev.whatsleft.engine.indoors.YOU
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.*
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Somebody who is found in a building, and what two can do together. */
class CompanyTest : TwoRooms() {
    private val whole = Engine(content, generator)
    private val nora = built.survivor.copy(id = SurvivorId(0), name = "Nora", pack = listOf(ItemStack(HAMMER, 1)), inHand = HAMMER)
    private val front = Door(PassageId(0), RoomId(0), to = null, DoorState.UNLOCKED, key = null, WallSpot(0, 1, Side.LEFT))

    /** Nora waits in your room. */
    private fun waiting(at: Place, vararg dead: Dead): GameState = rooms(Place(16, 12), *dead).let {
        it.copy(raid = it.raid.copy(meeting = Meeting(nora, Plight.HURT, RoomId(0), "Hello."), crowd = it.crowd().copy(waiting = at)))
    }

    @Test
    fun `whoever is found comes along, or stays and is gone`() {
        val state = waiting(Place(28, 28))
        assertEquals(Place(28, 28), engine.waitingInView(state))
        val step = state.does(IndoorAction.BringAlong(YOU))
        val new = step.state.raid.team.last()
        assertEquals(SurvivorId(2), new)
        assertEquals("Nora", step.state.people.getValue(new).name)
        assertEquals(engine.cost(state, IndoorAction.BringAlong(YOU)).turns, step.turns())
        assertEquals(listOf(null, null), listOf(step.state.raid.meeting, step.state.crowd().waiting))
        // Dean plays one person, and whoever is with him acts by the rules.
        assertTrue(engine.legalActions(step.state).none { it.doneBy == new })
        assertFalse(engine.legalActions(step.state).any { it is IndoorAction.BringAlong })

        val alone = state.does(IndoorAction.LeaveBehind(YOU))
        assertEquals(listOf(YOU), alone.state.raid.team)
        assertNull(alone.state.crowd().waiting)
        assertTrue(alone.events.any { it is IndoorEvent.PersonLeftBehind })
        // Nobody talks to somebody that they can't see.
        assertTrue(waiting(Place(40, 28)).let { engine.waitingInView(it) == null && !engine.isLegal(it, IndoorAction.BringAlong(YOU)) })
    }

    @Test
    fun `nobody walks through whoever waits, and the dead leave them alone`() {
        val state = waiting(Place(20, 12), dead(1, 24, 12))
        assertFalse(engine.isLegal(state, FightAction.Walk(YOU, Place(20, 12))))
        val after = state.passes()
        assertEquals(emptyList(), after.bites())
        assertEquals(YOU, after.state.dead(1).after)
        // In a fight they can still be taken along.
        assertTrue(engine.isFight(state))
        assertEquals(2, state.does(IndoorAction.BringAlong(YOU)).state.crowd().people.size)
    }

    // What somebody does who is with you

    private fun GameState.at(who: SurvivorId) = crowd().people.getValue(who).at

    private fun Step.odds() = events.filterIsInstance<SharedEvent.OddsRolled>().map { it.action }

    @Test
    fun `whoever is with you hits what has hold of you, and does it after you`() {
        val state = rooms(Place(12, 12), dead(1, 16, 12), mara = Place(20, 12))
        val step = state.does(IndoorAction.Wait)
        assertEquals(listOf<GameAction>(FightAction.Strike(MARA, EnemyId(1))), step.odds())
        // They walk up to it if they have to, in the same turn.
        val far = rooms(Place(12, 12), dead(1, 16, 12), mara = Place(26, 12)).does(IndoorAction.Wait)
        assertEquals(MARA, far.events.filterIsInstance<FightEvent.PersonWalked>().single().who)
        assertEquals(listOf<GameAction>(FightAction.Strike(MARA, EnemyId(1))), far.odds())
    }

    @Test
    fun `with more than one on you they shove, and with too many on themselves they guard`() {
        val state = rooms(Place(12, 12), dead(1, 16, 12), dead(2, 12, 16), mara = Place(18, 16))
        assertIs<FightAction.Shove>(state.does(IndoorAction.Wait).odds().first())
        val hers = listOf(dead(1, 24, 12), dead(2, 16, 12), dead(3, 20, 16)).map { it.copy(after = MARA) }
        val held = rooms(Place(4, 28), *hers.toTypedArray(), mara = Place(20, 12)).does(IndoorAction.Wait)
        assertTrue(FightEvent.PersonGuards(MARA) in held.events)
        assertEquals(emptyList(), held.bites())
    }

    @Test
    fun `they stay close to you, and never walk off alone`() {
        var state = rooms(Place(4, 4), mara = Place(28, 28))
        repeat(4) { state = state.passes().state }
        fun apart() = hypot((state.at(YOU).x - state.at(MARA).x).toDouble(), (state.at(YOU).y - state.at(MARA).y).toDouble())
        assertTrue(apart() <= 7.0)
        // Also through the door.
        state = state.does(FightAction.Walk(YOU, Place(60, 28))).state
        repeat(4) { state = state.passes().state }
        assertTrue(apart() <= 7.0)
        // One that hasn't noticed anybody is left alone.
        val calm = rooms(Place(4, 4), dead(1, 28, 28, mood = Mood.IDLE, facing = Facing(1, 0)), mara = Place(8, 4)).passes()
        assertEquals(emptyList(), calm.odds())
    }

    @Test
    fun `whoever calls has all of them on them, and it is loud`() {
        val state = rooms(Place(28, 12), dead(1, 16, 12), dead(2, 12, 16), mara = Place(12, 12)).with { crowd -> crowd.copy(dead = crowd.dead.map { it.copy(after = MARA) }) }
        val called = state.does(FightAction.Call(YOU))
        assertEquals(emptyList(), called.bites())
        assertEquals(listOf(EnemyId(1), EnemyId(2)), called.events.filterIsInstance<FightEvent.PersonCalled>().single().targets)
        assertEquals(1, called.turns())
        assertTrue(called.state.raid.noise >= rules.callNoise)
        assertTrue(called.state.crowd().dead.all { it.after == YOU && !it.isCalled })
        // Nobody is left to call, and nobody to call them from.
        assertFalse(engine.isLegal(called.state, FightAction.Call(YOU)))
        assertFalse(engine.isLegal(rooms(Place(12, 12), dead(1, 16, 12)), FightAction.Call(YOU)))
    }

    private fun GameState.inside(change: (Raid) -> Raid) = copy(raid = change(raid))

    @Test
    fun `when you fall it is over for both, and a home goes on as after any other death`() {
        val weak = rooms(Place(12, 12), dead(1, 16, 12), mara = Place(28, 28), door = front).let { it.copy(people = it.people.withPerson(it.survivor.copy(health = 1))) }.inside { it.copy(companion = nora.copy(id = MARA)) }.mortal()
        val fallen = weak.does(IndoorAction.Wait)
        assertEquals(RaidStatus.DIED to true, fallen.state.raid.status to fallen.state.isOver)
        assertEquals(setOf(YOU), fallen.state.people.keys)
        assertEquals(1, fallen.events.count { it is RaidEvent.SurvivorDied && it.survivor == YOU })
        val next = whole.reduce(fallen.state.copy(home = fallen.state.home.copy(things = listOf(content.rules.home.bench.item))), HomeAction.MoveIn, RandomStreams.fromSeed(1)).state
        assertEquals(1, next.people.size)
        assertNotNull(next.home.former.single())
    }

    @Test
    fun `outside they go, and what they found is yours`() {
        val scrap = content.rules.home.scrap.item
        val key = content.items.values.first { ItemTag.KEY in it.tags }.id
        val both = rooms(Place(12, 12), mara = Place(28, 28), door = front).inside { it.copy(companion = nora.copy(id = MARA)) }
            .let { it.copy(people = it.people.withPerson(nora.copy(id = MARA, pack = nora.pack + ItemStack(scrap, 2) + ItemStack(PEACHES2, 1) + ItemStack(key, 1)))) }
        // They come out with you.
        val home = whole.reduce(both, IndoorAction.Leave(YOU, front.id), RandomStreams.fromSeed(1))
        assertTrue(home.state.isOutside)
        assertEquals(setOf(YOU), home.state.people.keys)
        assertEquals(listOf(ItemStack(scrap, 2), ItemStack(PEACHES2, 1)), home.events.filterIsInstance<IndoorEvent.SaidGoodbye>().single().given)
        fun GameState.has(item: ItemTypeId) = this.home.stash.filter { it.item == item }.sumOf { it.count }
        assertEquals(both.has(scrap) + 2 to both.has(PEACHES2) + 1, home.state.has(scrap) to home.state.has(PEACHES2))
    }

    /** Easy on purpose: Dean should meet somebody in the first few raids. */
    @Test
    fun `there is somebody in most buildings, in a room with none of the dead, and what they say fits`() {
        var met = 0
        val plights = mutableSetOf<Plight>()
        val raids = (1L..100L).flatMap { seed -> generator.startHome(seed).home.let { home -> listOf(1, 5, 11).map { generator.open(home, BuildingId(it)) } } }
        for (raid in raids) {
            val meeting = raid.meeting ?: continue
            met++
            plights += meeting.plight
            assertTrue(raid.enemies.none { it.room == meeting.room } && meeting.room != raid.room)
            assertTrue(meeting.line in content.rules.meetings.plights.getValue(meeting.plight).lines)
            if (meeting.plight == Plight.LOCKED_IN) assertTrue(raid.building.passages.filter { it.from == meeting.room || it.to == meeting.room }.all { (it as Door).state == DoorState.LOCKED })
        }
        assertEquals(Plight.entries.toSet(), plights)
        assertTrue(met > raids.size / 2, "$met of ${raids.size}")
        // They have a place once you are inside.
        val home = generator.startHome(1)
        for (number in 1..6) {
            val place = generator.open(home.home, BuildingId(number))
            val inside = whole.reduce(home, TownAction.GoOut(place.building.id), RandomStreams.fromSeed(1)).state
            assertEquals(place.meeting != null, inside.crowd().waiting != null)
            inside.crowd().waiting?.let { assertEquals(place.meeting!!.room, whole.ground(inside).roomAt(it)?.id) }
            // And not in a doorway or on a ladder.
            inside.crowd().waiting?.let { at -> whole.ground(inside).run { inside.raid.building.passages.flatMap { doorsteps(it) } }.forEach { assertTrue(it.below != at.below || it.squaredTo(at) >= 36, "$at, a door at $it") } }
        }
    }

    private companion object {
        val HAMMER = ItemTypeId("item.hammer")
        val PEACHES2 = ItemTypeId("item.canned_peaches")
    }
}
