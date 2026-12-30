package dev.whatsleft.engine.fight

import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.MARA
import dev.whatsleft.engine.indoors.TwoRooms
import dev.whatsleft.engine.indoors.YOU
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.*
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

    private fun GameState.next(id: Int) = engine.deadMoves(this)[EnemyId(id)]

    private fun GameState.actions(who: SurvivorId) = crowd().people.getValue(who).actions

    @Test
    fun `whoever is found comes along, or stays and is gone`() {
        val state = waiting(Place(28, 28))
        assertEquals(Place(28, 28), engine.waitingInView(state))
        val step = state.does(IndoorAction.BringAlong(YOU))
        val new = step.state.raid.team.last()
        assertEquals(SurvivorId(2), new)
        assertEquals("Nora", step.state.people.getValue(new).name)
        assertEquals(Place(28, 28), step.state.crowd().people.getValue(new).at)
        assertEquals(listOf(null, null), listOf(step.state.raid.meeting, step.state.crowd().waiting))
        assertTrue(engine.legalActions(step.state).any { it is IndoorAction.Search && it.who == new })
        assertFalse(engine.legalActions(step.state).any { it is IndoorAction.BringAlong })

        val alone = state.does(IndoorAction.LeaveBehind(YOU))
        assertEquals(listOf(YOU), alone.state.raid.team)
        assertNull(alone.state.crowd().waiting)
        assertTrue(alone.events.any { it is IndoorEvent.PersonLeftBehind })
        // Nobody talks to somebody that they can't see.
        assertFalse(engine.isLegal(waiting(Place(40, 12)), IndoorAction.BringAlong(YOU)).let { it && engine.waitingInView(waiting(Place(40, 12))) == null })
    }

    @Test
    fun `nobody walks through whoever waits, and the dead leave them alone`() {
        val state = waiting(Place(20, 12), dead(1, 24, 12))
        assertFalse(engine.isLegal(state, FightAction.Walk(YOU, Place(20, 12))))
        val after = state.does(FightAction.EndTurn)
        assertEquals(emptyList(), after.bites())
        assertEquals(YOU, after.state.dead(1).after)
        // In a fight they can still be taken along, and then it goes for the nearest.
        val both = state.does(IndoorAction.BringAlong(YOU)).state
        assertEquals(SurvivorId(2), both.does(FightAction.EndTurn).state.dead(1).after)
    }

    @Test
    fun `one that is held does nothing, and is open for the other`() {
        val state = rooms(Place(12, 12), dead(1, 16, 12), mara = Place(20, 12))
        assertIs<DeadMove.Bite>(state.next(1))
        assertTrue(engine.chance(state, FightAction.Strike(MARA, EnemyId(1))) == null || state.dead(1).after == YOU)
        val held = state.does(FightAction.Hold(YOU, EnemyId(1))).state
        assertNull(held.next(1))
        assertEquals(Opening.HELD, assertIs<Blow.Hit>(engine.blow(held.with { crowd -> crowd.copy(dead = crowd.dead.map { it.copy(after = MARA) }) }, FightAction.Strike(MARA, EnemyId(1)))).opening)
        assertNull(engine.chance(held, FightAction.Strike(MARA, EnemyId(1))))
        // Whoever has a hold of it gets nothing out of that, and lets go for anything else.
        assertNotNull(engine.chance(held, FightAction.Strike(YOU, EnemyId(1))))
        assertNull(held.does(FightAction.Guard(YOU)).state.dead(1).heldBy)
        assertEquals(YOU, held.does(FightAction.Guard(MARA)).state.dead(1).heldBy)
        val after = held.does(FightAction.EndTurn)
        assertEquals(emptyList(), after.bites())
        assertNull(after.state.dead(1).heldBy)
        assertIs<DeadMove.Bite>(after.state.next(1))
    }

    @Test
    fun `nobody holds one alone, or a heavy one, or one on the floor`() {
        fun can(dead: Dead, mara: Place? = Place(28, 28)) = engine.isLegal(rooms(Place(12, 12), dead, dead(9, 16, 16), mara = mara), FightAction.Hold(YOU, dead.id))
        assertTrue(can(dead(1, 16, 12)))
        assertFalse(can(dead(1, 16, 12), mara = null))
        assertFalse(can(dead(1, 16, 12, EnemyKind.RIOT_DEAD)))
        assertFalse(can(dead(1, 16, 12).copy(isDown = true)))
    }

    @Test
    fun `whoever calls has all of them on them, and it is loud`() {
        val state = rooms(Place(12, 12), dead(1, 16, 12), dead(2, 12, 16), mara = Place(28, 12))
        assertEquals(2, listOf(1, 2).count { state.next(it) is DeadMove.Bite })
        val called = state.does(FightAction.Call(MARA))
        assertEquals(listOf(MARA, MARA), called.state.crowd().dead.map { it.after })
        assertEquals(rules.callNoise, called.state.crowd().people.getValue(MARA).noise)
        assertTrue(listOf(1, 2).all { called.state.next(it) is DeadMove.Walk })
        val after = called.state.does(FightAction.EndTurn)
        assertEquals(emptyList(), after.bites())
        // They stay with who called for that one turn, however near you are.
        assertEquals(listOf(MARA, MARA), after.state.crowd().dead.map { it.after })
        assertTrue(after.state.crowd().dead.none { it.isCalled })
        // Nobody is left to call, and nobody to call them from.
        assertFalse(engine.isLegal(called.state, FightAction.Call(MARA)))
        assertFalse(engine.isLegal(rooms(Place(12, 12), dead(1, 16, 12)), FightAction.Call(YOU)))
    }

    @Test
    fun `one goes on searching while the other fights, and either finishes it`() {
        val state = rooms(Place(4, 28), dead(1, 28, 12), mara = Place(24, 12))
        assertTrue(engine.isFight(state))
        val first = state.does(careful)
        assertEquals(0, first.turns())
        assertEquals(listOf(0, 2), listOf(first.state.actions(YOU), first.state.actions(MARA)))
        val left = assertNotNull(first.state.room().searching).finds.size
        assertEquals(careful.let { content.rules.actions.searchCarefully.turns } - 1, left)
        // Mara fights on, and the turn ends for both.
        val second = first.state.does(FightAction.Guard(MARA)).state.does(FightAction.EndTurn).state
        assertEquals(listOf(2, 2), listOf(second.actions(YOU), second.actions(MARA)))
        val third = second.does(IndoorAction.Search(MARA, SearchCare.CAREFUL)).state
        assertEquals(left - 1, third.room().searching?.finds?.size ?: 0)
        assertEquals(2, third.actions(YOU))
    }

    @Test
    fun `what comes into view of one stops the other`() {
        val shut = way.copy(shut = true, boards = 1)
        val state = rooms(Place(4, 28), dead(1, 38, 12), mara = Place(28, 20), door = shut)
        val step = state.does(careful)
        val stop = assertNotNull(step.stop())
        assertEquals(EnemyId(1), stop.by)
        assertEquals(emptyList(), step.bites())
    }

    private fun GameState.inside(change: (Raid) -> Raid) = copy(raid = change(raid))

    @Test
    fun `when you fall you go on as whoever is left, until they are out`() {
        val weak = rooms(Place(12, 12), dead(1, 16, 12), mara = Place(28, 28), door = front).let { it.copy(people = it.people.withPerson(it.survivor.copy(health = 1))) }.inside { it.copy(companion = nora.copy(id = MARA)) }
        val fallen = weak.does(FightAction.EndTurn).state
        assertEquals(RaidStatus.ACTIVE, fallen.raid.status)
        assertFalse(fallen.isOver || fallen.isAtHome)
        assertEquals(listOf(MARA), fallen.crowd().people.keys.toList())
        // What you had lies where you fell.
        assertTrue(weak.survivor.pack.all { it in fallen.room().floor } && fallen.survivor.pack.isEmpty())
        assertTrue(whole.legalActions(fallen).any { it is FightAction.Guard && it.who == MARA })
        val calm = fallen.with { it.copy(dead = emptyList()) }
        val out = whole.reduce(calm, IndoorAction.Leave(MARA, front.id), RandomStreams.fromSeed(1))
        assertTrue(out.state.isOver)
        assertEquals(RaidStatus.DIED, out.state.raid.status)
        assertEquals(setOf(YOU), out.state.people.keys)
        assertEquals(1, out.events.count { it is RaidEvent.SurvivorDied && it.survivor == YOU })
        // Then a home goes on as after any other death.
        val next = whole.reduce(out.state.copy(home = out.state.home.copy(things = listOf(content.rules.home.bench.item))), HomeAction.MoveIn, RandomStreams.fromSeed(1)).state
        assertEquals(1, next.people.size)
        assertNotNull(next.home.former.single())
    }

    @Test
    fun `outside they go, and what they found is yours`() {
        val scrap = content.rules.home.scrap.item
        val key = content.items.values.first { ItemTag.KEY in it.tags }.id
        val both = rooms(Place(12, 12), mara = Place(28, 28), door = front).inside { it.copy(companion = nora.copy(id = MARA)) }
            .let { it.copy(people = it.people.withPerson(nora.copy(id = MARA, pack = nora.pack + ItemStack(scrap, 2) + ItemStack(PEACHES2, 1) + ItemStack(key, 1)))) }
        val alone = whole.reduce(both, IndoorAction.Leave(YOU, front.id), RandomStreams.fromSeed(1)).state
        assertFalse(alone.isAtHome)
        assertEquals(setOf(MARA), alone.crowd().people.keys)
        val home = whole.reduce(alone, IndoorAction.Leave(MARA, front.id), RandomStreams.fromSeed(1))
        assertTrue(home.state.isAtHome)
        assertEquals(setOf(YOU), home.state.people.keys)
        assertEquals(listOf(ItemStack(scrap, 2), ItemStack(PEACHES2, 1)), home.events.filterIsInstance<IndoorEvent.SaidGoodbye>().single().given)
        fun GameState.has(item: ItemTypeId) = this.home.stash.filter { it.item == item }.sumOf { it.count }
        assertEquals(both.has(scrap) + 2 to both.has(PEACHES2) + 1, home.state.has(scrap) to home.state.has(PEACHES2))

        // When they fall instead, you are home all the same.
        val hunted = alone.copy(people = alone.people.withPerson(alone.people.getValue(MARA).copy(health = 1))).with { it.copy(dead = listOf(dead(1, 24, 28).copy(after = MARA)), known = setOf(EnemyId(1))) }
        val end = whole.reduce(hunted, FightAction.EndTurn, RandomStreams.fromSeed(1))
        assertTrue(end.state.isAtHome && !end.state.isOver)
        assertEquals(setOf(YOU), end.state.people.keys)
    }

    /** Easy on purpose: Dean should meet somebody in the first few raids. */
    @Test
    fun `there is somebody in most buildings, in a room with none of the dead, and what they say fits`() {
        var met = 0
        val plights = mutableSetOf<Plight>()
        val raids = (1L..100L).flatMap { generator.startHome(it).home.places }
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
        for (place in home.home.places) {
            val inside = whole.reduce(home, TownAction.GoOut(place.building.id), RandomStreams.fromSeed(1)).state
            assertEquals(place.meeting != null, inside.crowd().waiting != null)
            inside.crowd().waiting?.let { assertEquals(place.meeting!!.room, whole.ground(inside).roomAt(it)?.id) }
        }
    }

    private companion object {
        val HAMMER = ItemTypeId("item.hammer")
        val PEACHES2 = ItemTypeId("item.canned_peaches")
    }
}
