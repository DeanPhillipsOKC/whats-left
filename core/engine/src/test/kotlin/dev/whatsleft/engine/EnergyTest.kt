package dev.whatsleft.engine

import dev.whatsleft.content.ItemTag
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EnergyTest : RaidTest() {
    private val costs = rules.energyCosts
    private val walk = GameAction.Move(hallDoor, Pace.WALK)
    private val goOn = GameAction.GoOn(BuildingId(2))

    private fun Step.tolls() = all<GameEvent.EnergySpent>().filter { it.toll == Toll.CLOCK }

    /** Out in the street, with two buildings ahead. */
    private fun out(health: Int = 4, energy: Int = 10, pack: List<ItemStack> = emptyList()): GameState {
        val inside = start(turn = 40, health = health, energy = energy, pack = pack, ahead = listOf(building(2, "pharmacy"), building(3, "clinic", risky = true)))
        return inside.copy(raid = inside.raid.copy(startedAt = 35)).after(GameAction.Leave(frontDoor)).state
    }

    @Test
    fun `every ten turns in a building take a point, and each building counts from its own door`() {
        var state = start().let { it.copy(turn = 7, raid = it.raid.copy(startedAt = 7)) }
        for (turn in 8..60) {
            assertEquals(7 + (turn - 8) / costs.clockTurns * costs.clockTurns + costs.clockTurns, engine.nextToll(state))
            val step = state.copy(raid = state.raid.copy(noise = 0, enemies = emptyList(), arrivals = emptyList())).after(walk)
            assertEquals(if ((turn - 7) % costs.clockTurns == 0) 1 else 0, step.tolls().size, "turn $turn")
            state = step.state
        }
        assertEquals(10 - 53 / costs.clockTurns, state.survivor.energy)
    }

    @Test
    fun `lying low takes as much as anything else that takes as long`() {
        val quiet = start(turn = 8, noise = 40).let { state ->
            state.copy(raid = state.raid.copy(building = state.raid.building.copy(rooms = state.raid.building.rooms.map { it.copy(search = SearchState.SEARCHED_CAREFULLY) })))
        }
        val step = quiet.after(GameAction.LieLow)
        assertEquals(listOf(GameEvent.EnergySpent(1, 0, Toll.CLOCK)), step.tolls())
        assertEquals(9, step.state.survivor.energy)
    }

    @Test
    fun `without energy the clock takes health, also the last of it`() {
        val worn = start(turn = 9, energy = 0, health = 2).after(walk)
        assertEquals(listOf(GameEvent.EnergySpent(0, 1, Toll.CLOCK)), worn.tolls())
        assertEquals(1 to RaidStatus.ACTIVE, worn.state.survivor.health to worn.state.raid.status)
        val dead = start(turn = 9, energy = 0, health = 1).after(walk)
        assertEquals(0 to RaidStatus.DIED, dead.state.survivor.health to dead.state.raid.status)
        assertEquals(GameEvent.SurvivorDied(SurvivorId(1), RoomId(1)), dead.events.last())
        // Whoever gets out on that turn is out.
        assertEquals(RaidStatus.LEFT, start(turn = 9, energy = 0, health = 1).after(GameAction.Leave(frontDoor)).state.raid.status)
    }

    @Test
    fun `one without energy can do all that others can, and pays with health`() {
        val fight = listOf(awake(1, room = 1))
        for (state in listOf(start(room = 1, enemies = fight), start(room = 2), start(room = 1))) {
            val empty = state.copy(survivor = state.survivor.copy(energy = 0))
            assertEquals(engine.legalActions(state), engine.legalActions(empty))
            for (action in engine.legalActions(state)) {
                val price = engine.price(state, action)
                assertEquals(Price(0, price.energy), engine.price(empty, action))
                assertEquals(price.energy, empty.after(action).all<GameEvent.EnergySpent>().sumOf { it.health }, "$action")
            }
        }
    }

    @Test
    fun `no choice takes the last health`() {
        val fight = listOf(awake(1, room = 1, waits = 9))
        for (health in 1..6) for (energy in 0..6) for (state in listOf(start(room = 1, enemies = fight, health = health, energy = energy), start(room = 2, health = health, energy = energy), out(health, energy))) {
            for (action in engine.legalActions(state)) assertTrue(state.after(action).state.survivor.health > 0, "$action with $health health and $energy energy")
        }
    }

    @Test
    fun `food and drink give energy only`() {
        val food = content.items.values.filter { ItemTag.FOOD in it.tags || ItemTag.WATER in it.tags }
        assertTrue(food.size >= 7)
        for (item in food) {
            val fed = start(health = 5, energy = 2, pack = listOf(ItemStack(item.id, 1))).after(GameAction.UseItem(item.id)).state.survivor
            assertEquals(5 to 2 + item.use!!.energy, fed.health to fed.energy)
        }
    }

    @Test
    fun `the road takes its price, and leaves the last health alone`() {
        val fine = out().after(goOn)
        assertEquals(listOf(GameEvent.EnergySpent(costs.road, 0, Toll.ROAD)), fine.all<GameEvent.EnergySpent>())
        assertEquals(3, out(energy = 0).after(goOn).state.survivor.health)
        val last = out(health = 1, energy = 0)
        assertEquals(Price(0, 0), engine.price(last, goOn))
        assertEquals(1 to BuildingId(2), last.after(goOn).state.let { it.survivor.health to it.raid.building.id })
    }

    @Test
    fun `sleep trades energy for health, once before each building`() {
        val out = out()
        val slept = out.after(GameAction.Sleep)
        assertEquals(4 + rules.run.sleepHealth to 10 - costs.sleep, slept.state.survivor.let { it.health to it.energy })
        assertEquals(out.turn, slept.state.turn)
        assertTrue(GameAction.Sleep !in engine.legalActions(slept.state))
        val next = slept.state.after(goOn).state
        assertEquals(false, next.run.slept)
        assertTrue(GameAction.Sleep !in engine.legalActions(next))
        assertTrue(GameAction.Sleep in engine.legalActions(next.copy(raid = next.raid.copy(status = RaidStatus.LEFT))))
    }

    @Test
    fun `sleep is only there for one it would help`() {
        fun canSleep(health: Int, energy: Int) = GameAction.Sleep in engine.legalActions(out(health, energy))
        assertEquals(listOf(false, true, true, false), listOf(canSleep(10, 10), canSleep(9, 10), canSleep(5, 2), canSleep(5, 0)))
    }

    @Test
    fun `there is time to eat and to see to wounds before the road, and nothing comes of it`() {
        val pack = listOf(ItemStack(beans, 1), ItemStack(ItemTypeId("item.bandage"), 1), ItemStack(ItemTypeId("item.crowbar"), 1))
        val out = out(energy = 3, pack = pack)
        assertEquals(setOf(GameAction.UseItem(beans), GameAction.UseItem(ItemTypeId("item.bandage"))), engine.legalActions(out).filterIsInstance<GameAction.UseItem>().toSet())
        val fed = out.after(GameAction.UseItem(beans)).state
        assertEquals(out.turn to true, fed.turn to fed.isBetweenBuildings)
        assertEquals(9, fed.survivor.energy)
    }
}
