package dev.whatsleft.engine.indoors

import dev.whatsleft.content.ActionCost
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.engine.walking.squaredTo
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Done when, W-120: you shout, and whoever is with you does it. */
class ShoutTest : TwoRooms() {
    private val company = content.rules.company
    private val shut = way.copy(state = DoorState.LOCKED)

    private fun GameState.told(order: Order, to: SurvivorId? = null): Step = does(IndoorAction.Shout(order, to))
    private fun GameState.at(who: SurvivorId) = crowd().people.getValue(who).at
    private fun GameState.job(who: SurvivorId = MARA) = crowd().people.getValue(who).job
    private fun GameState.hurt(who: SurvivorId, health: Int) = copy(people = people.withPerson(people.getValue(who).copy(health = health)))
    private fun Step.says() = events.filterIsInstance<IndoorEvent.Said>().map { it.line }
    private fun GameState.apart() = at(YOU).squaredTo(at(MARA))
    private fun GameState.turns(count: Int, each: (Step) -> Unit = {}): GameState = (1..count).fold(this) { state, turn -> state.passes(turn.toLong()).also(each).state }

    @Test
    fun `an order takes no time, and is for everybody or for one of them`() {
        val state = rooms(Place(4, 4), mara = Place(8, 4))
        val step = state.told(Order.STAY)
        assertEquals(ActionCost(0, 0), engine.cost(state, IndoorAction.Shout(Order.STAY)))
        assertEquals(0 to Order.STAY, step.turns() to step.state.job().order)
        assertEquals(listOf(Line.RIGHT_HERE), step.says())
        assertFalse(IndoorAction.Shout(Order.STAY) in engine.legalActions(rooms(Place(4, 4))), "Nobody hears it")
        // With two of them.
        val nora = SurvivorId(7)
        val three = state.copy(people = state.people + (nora to state.people.getValue(MARA).copy(id = nora)), raid = state.raid.copy(team = state.raid.team + nora)).with { it.copy(people = it.people + (nora to Stand(Place(4, 12), Facing(1, 0)))) }
        val all = three.told(Order.SEARCH).state
        assertEquals(listOf(Order.SEARCH, Order.SEARCH), listOf(MARA, nora).map { all.job(it).order })
        val one = three.told(Order.OUT, nora)
        assertEquals(listOf(Order.PROTECT, Order.OUT), listOf(MARA, nora).map { one.state.job(it).order })
        assertEquals(listOf(nora), one.events.filterIsInstance<IndoorEvent.Said>().map { it.who })
    }

    @Test
    fun `whoever searches ahead looks through the rooms, and brings you what is in them`() {
        val state = rooms(Place(4, 28), mara = Place(8, 28)).told(Order.SEARCH).state
        val given = mutableListOf<ItemStack>()
        val lines = mutableListOf<Line>()
        val after = state.turns(16) { step ->
            lines += step.says()
            given += step.events.filterIsInstance<IndoorEvent.PersonGave>().flatMap { it.given }
        }
        assertEquals(listOf(SearchState.SEARCHED_CAREFULLY, SearchState.SEARCHED_CAREFULLY), after.raid.building.rooms.map { it.search })
        assertEquals(setOf(BEANS to 2, PEACHES to 1), given.map { it.item to it.count }.toSet())
        assertEquals(setOf(BEANS to 2, PEACHES to 1), after.survivor.pack.filter { it.item == BEANS || it.item == PEACHES }.map { it.item to it.count }.toSet())
        assertTrue(Line.ALL_DONE in lines)
        // Then they stay with you.
        assertEquals(Order.PROTECT, after.job().order)
        assertTrue(after.apart() <= 64)
    }

    @Test
    fun `they leave the room to you that you are searching`() {
        val state = rooms(Place(4, 28), mara = Place(8, 28)).told(Order.SEARCH).state
        val step = state.does(careful)
        assertEquals(setOf(YOU), step.events.filterIsInstance<IndoorEvent.SearchedAt>().map { it.who }.toSet())
        assertEquals(RoomId(1), engine.ground(step.state).roomAt(step.state.at(MARA))?.id)
    }

    @Test
    fun `they run back when there are too many, and never into a new room while anything is after them`() {
        val state = rooms(Place(4, 28), dead(1, 48, 12), dead(2, 48, 18), mara = Place(36, 12)).told(Order.SEARCH).state
        val step = state.passes()
        assertEquals(listOf(Line.TOO_MANY), step.says())
        assertTrue(step.state.apart() < state.apart())
        assertTrue(step.state.job().afraid > 0)
        // One is no reason to run.
        val one = rooms(Place(4, 28), dead(1, 40, 12), mara = Place(36, 12)).told(Order.SEARCH).state.passes()
        assertEquals(emptyList(), one.says())
        assertTrue(one.events.any { it is FightEvent.PersonStruck })
        // The room behind the door is new to them.
        val hunted = rooms(Place(4, 28), dead(1, 4, 4), mara = Place(28, 12), search = SearchState.SEARCHED_CAREFULLY).told(Order.SEARCH).state.passes()
        assertEquals(RoomId(0), engine.ground(hunted.state).roomAt(hunted.state.at(MARA))?.id)
    }

    @Test
    fun `they never open a door that is shut`() {
        val state = rooms(Place(4, 28), mara = Place(8, 28), door = shut).told(Order.SEARCH).state
        val after = state.turns(12) { step -> assertTrue(step.events.none { it is RaidEvent.DoorChanged }) }
        assertEquals(shut, after.raid.building.passages.single())
        assertEquals(SearchState.UNTOUCHED, after.room(1).search)
    }

    @Test
    fun `whoever is hurt comes back, and doesn't go off again`() {
        val state = rooms(Place(4, 28), mara = Place(28, 4)).told(Order.SEARCH).state.hurt(MARA, company.hurtAt)
        val step = state.passes()
        assertEquals(listOf(Line.HURT), step.says())
        assertEquals(Order.PROTECT, step.state.job().order)
        assertTrue(step.state.apart() < state.apart())
        for (order in listOf(Order.SEARCH, Order.STAY)) step.state.told(order).let { told ->
            assertEquals(listOf(Line.TOO_HURT) to Order.PROTECT, told.says() to told.state.job().order)
        }
        assertEquals(Order.OUT, step.state.told(Order.OUT).state.job().order)
    }

    @Test
    fun `whoever stays there stays there, and hits what comes within reach`() {
        val state = rooms(Place(4, 28), dead(1, 24, 4).copy(after = MARA), mara = Place(28, 4)).told(Order.STAY).state
        val step = state.passes()
        assertTrue(step.events.any { it is FightEvent.PersonStruck && it.action.who == MARA })
        assertEquals(state.at(MARA), step.state.turns(3).at(MARA))
    }

    @Test
    fun `whoever is to get out waits at the way out`() {
        val front = Door(PassageId(5), RoomId(0), null, DoorState.UNLOCKED, key = null, WallSpot(0, 0, Side.LEFT))
        val state = rooms(Place(28, 28), mara = Place(24, 28), door = front).told(Order.OUT).state
        val after = state.turns(5)
        val step = engine.ground(after).doorsteps(front).first()
        assertTrue(after.at(MARA).squaredTo(step) <= 49)
        assertEquals(after.at(MARA), after.turns(1).at(MARA))
        // They are still in there until you go.
        assertTrue(MARA in after.crowd().people)
    }

    @Test
    fun `you walk past each other, also in a doorway`() {
        val state = rooms(Place(24, 12), mara = Place(32, 12)).told(Order.STAY).state
        val step = state.does(FightAction.Walk(YOU, Place(44, 12)))
        assertEquals(Place(44, 12), step.state.at(YOU))
        assertEquals(engine.cost(rooms(Place(24, 12)), FightAction.Walk(YOU, Place(44, 12))), engine.cost(state, FightAction.Walk(YOU, Place(44, 12))))
        assertFalse(engine.isLegal(state, FightAction.Walk(YOU, Place(32, 12))), "Nobody stands inside of somebody")
    }

    @Test
    fun `whoever falls is down, and stands again after two turns with you beside them`() {
        val around = listOf(dead(1, 20, 7), dead(2, 28, 7), dead(3, 24, 11)).map { it.copy(after = MARA) }
        val state = rooms(Place(4, 28), *around.toTypedArray(), mara = Place(24, 7)).hurt(MARA, 1).let { it.copy(people = it.people.withPerson(it.people.getValue(MARA).copy(energy = 0))) }
        val down = (1L..50L).map { state.does(IndoorAction.Wait, it) }.first { step -> step.events.any { it is FightEvent.PersonFell } }.state
        assertEquals(setOf(YOU) to setOf(MARA), down.crowd().people.keys to down.crowd().fallen.keys)
        assertEquals(RaidStatus.ACTIVE, down.raid.status)
        val help = IndoorAction.HelpUp(YOU, MARA)
        val quiet = down.with { it.copy(dead = emptyList(), people = mapOf(YOU to Stand(Place(26, 7), Facing(1, 0)))) }
        assertTrue(help in engine.legalActions(quiet))
        assertEquals(company.helpTurns, engine.cost(quiet, help).turns)
        val up = quiet.does(help).state
        assertEquals(company.helpedHealth, up.people.getValue(MARA).health)
        assertTrue(MARA in up.crowd().people && up.crowd().fallen.isEmpty())
        // Not with one of them on you.
        assertFalse(engine.isLegal(down.with { it.copy(dead = listOf(dead(1, 22, 7)), people = mapOf(YOU to Stand(Place(26, 7), Facing(1, 0)))) }, help))
    }

    @Test
    fun `nobody fights to the end alone while you walk away from it`() {
        val two = arrayOf(dead(1, 24, 4).copy(after = MARA), dead(2, 28, 8).copy(after = MARA))
        val left = rooms(Place(4, 28), *two, mara = Place(24, 8))
        assertTrue(left.passes().state.apart() < left.apart())
        // Next to you they stand their ground.
        assertTrue(rooms(Place(21, 11), *two, mara = Place(24, 8)).passes().events.any { it is FightEvent.PersonStruck })
    }

    @Test
    fun `the hours wear them down, but never put them on the floor`() {
        var state = rooms(Place(4, 4), mara = Place(8, 4)).hurt(MARA, 1).let { it.copy(people = it.people.withPerson(it.people.getValue(MARA).copy(energy = 0))) }
        state = state.turns(content.rules.hour.turns * 2)
        assertEquals(1, state.people.getValue(MARA).health)
    }

    @Test
    fun `whoever is far away or down when you leave is lost`() {
        val front = Door(PassageId(5), RoomId(0), null, DoorState.UNLOCKED, key = null, WallSpot(0, 0, Side.LEFT))
        val leave = IndoorAction.Leave(YOU, front.id)
        val near = rooms(Place(4, 4), mara = Place(8, 4), door = front)
        assertEquals(emptyList(), engine.leftBehind(near, front.id))
        val far = rooms(Place(4, 4), mara = Place(28, 28), door = front)
        assertEquals(emptyList(), engine.leftBehind(far, front.id), "They come after you")
        val stays = far.told(Order.STAY).state
        assertEquals(listOf(MARA), engine.leftBehind(stays, front.id))
        for ((state, lost) in listOf(near to false, far to false, stays to true)) {
            val step = state.does(leave)
            assertEquals(lost, step.events.any { it is IndoorEvent.PersonLost })
            assertEquals(RaidStatus.LEFT, step.state.raid.status)
        }
        val over = near.with { it.copy(people = it.people - MARA, fallen = mapOf(MARA to Fallen(Place(8, 4), Facing(1, 0)))) }.let { it.copy(people = it.people - MARA, raid = it.raid.copy(status = RaidStatus.FELL, team = listOf(YOU))) }
        assertEquals(emptyList(), engine.leftBehind(over, front.id), "Both are down, and it is over")
        val down = near.with { it.copy(people = it.people - MARA, fallen = mapOf(MARA to Fallen(Place(8, 4), Facing(1, 0)))) }
        assertEquals(listOf(true), down.does(leave).events.filterIsInstance<IndoorEvent.PersonLost>().map { it.wasDown })
    }

    @Test
    fun `it shows who they are`() {
        val manners = (content.rules.meetings.names + content.rules.home.names).associate { it.name to engine.mannerOf(it.name) }
        assertTrue(manners.values.map { it.alarmedAt }.distinct().size >= 3 && manners.values.map { it.goesAhead }.distinct().size >= 3)
        val (brave, afraid) = manners.entries.minBy { it.value.alarmedAt }.key to manners.entries.maxBy { it.value.alarmedAt }.key
        fun named(name: String) = rooms(Place(4, 28), dead(1, 56, 12), dead(2, 56, 18), mara = Place(36, 12)).let { it.copy(people = it.people.withPerson(it.people.getValue(MARA).copy(name = name))) }.told(Order.SEARCH).state.passes()
        assertEquals(listOf(Line.TOO_MANY), named(afraid).says())
        assertEquals(emptyList(), named(brave).says())
        assertNull(content.rules.company.manner.takeIf { it.alarmedAt <= 0 })
    }
}
