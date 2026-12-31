package dev.whatsleft.engine

import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EnergyTest : RaidTest() {
    private val hour = rules.hour

    /** The hour has its own price, which nobody pays on tapping. */
    private fun GameAction.lastsUntilTheHour() = this is IndoorAction.Wait || this is IndoorAction.LieLow

    private fun Step.tolls() = all<SharedEvent.EnergySpent>().filter { it.toll == Toll.CLOCK }

    @Test
    fun `every hour in a building takes a point, and each building counts from its own door`() {
        var state = start().let { it.copy(turn = 7, raid = it.raid.copy(startedAt = 7)) }
        for (turn in 8..60) {
            assertEquals(7 + (turn - 8) / hour.turns * hour.turns + hour.turns, engine.nextHour(state))
            val step = state.copy(raid = state.raid.copy(noise = 0, arrivals = emptyList())).changed { it.copy(dead = emptyList()) }.passes()
            assertEquals(if ((turn - 7) % hour.turns == 0) 1 else 0, step.tolls().size, "turn $turn")
            state = step.state
        }
        assertEquals(10 - 53 / hour.turns, state.survivor.energy)
    }

    @Test
    fun `lying low takes as much as anything else that takes as long`() {
        val quiet = start(turn = 8, noise = 40).let { state ->
            state.copy(raid = state.raid.copy(building = state.raid.building.copy(rooms = state.raid.building.rooms.map { it.copy(search = SearchState.SEARCHED_CAREFULLY) })))
        }
        val step = quiet.after(IndoorAction.LieLow)
        assertEquals(listOf(SharedEvent.EnergySpent(1, 0, Toll.CLOCK, SurvivorId(1))), step.tolls())
        assertEquals(9, step.state.survivor.energy)
    }

    @Test
    fun `without energy the clock takes health, also the last of it`() {
        val worn = start(turn = 9, energy = 0, health = 2).passes()
        assertEquals(listOf(SharedEvent.EnergySpent(0, 1, Toll.CLOCK, SurvivorId(1))), worn.tolls())
        assertEquals(1 to RaidStatus.ACTIVE, worn.state.survivor.health to worn.state.raid.status)
        val dead = start(turn = 9, energy = 0, health = 1).mortal().passes()
        assertEquals(0 to RaidStatus.DIED, dead.state.survivor.health to dead.state.raid.status)
        assertEquals(RaidEvent.SurvivorDied(SurvivorId(1), RoomId(0)), dead.events.last())
        // Whoever gets out in that turn is out.
        assertEquals(RaidStatus.LEFT, start(turn = 9, energy = 0, health = 1).at(frontDoor).after(IndoorAction.Leave(you, frontDoor)).state.raid.status)
    }

    @Test
    fun `one without energy can do all that others can, and pays with health`() {
        val fight = listOf(dead(1, room = 1))
        for (state in listOf(start(room = 1, dead = fight), start(room = 2), start(room = 1))) {
            val empty = state.copy(people = state.people.withPerson(state.survivor.copy(energy = 0)))
            assertEquals(engine.legalActions(state), engine.legalActions(empty))
            for (action in engine.legalActions(state).filter { !it.lastsUntilTheHour() }) {
                val price = engine.price(state, action)
                assertEquals(Price(0, price.energy), engine.price(empty, action))
                val step = empty.after(action)
                // They didn't get to it.
                if (step.all<IndoorEvent.Stopped>().any { it.turnsLeft > 0 }) continue
                assertEquals(price.energy, step.all<SharedEvent.EnergySpent>().sumOf { it.health }, "$action")
            }
        }
    }

    @Test
    fun `no choice takes the last health`() {
        val fight = listOf(dead(1, room = 1, kind = EnemyKind.BLOATER))
        for (health in 1..6) for (energy in 0..6) for (state in listOf(start(room = 1, dead = fight, health = health, energy = energy), start(room = 2, health = health, energy = energy), home(health, energy))) {
            for (action in engine.legalActions(state).filter { !it.lastsUntilTheHour() }) assertTrue(state.after(action).state.survivor.health > 0, "$action with $health health and $energy energy")
        }
    }

    @Test
    fun `food and drink give energy only`() {
        val food = content.items.values.filter { ItemTag.FOOD in it.tags || ItemTag.WATER in it.tags }
        assertTrue(food.size >= 7)
        for (item in food) {
            val fed = start(health = 5, energy = 2, pack = listOf(ItemStack(item.id, 1))).after(IndoorAction.Use(you, item.id)).state.survivor
            assertEquals(5 to 2 + item.use!!.energy, fed.health to fed.energy)
        }
    }
}
