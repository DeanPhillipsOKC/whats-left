package dev.whatsleft.engine

import dev.whatsleft.model.BookId
import dev.whatsleft.model.Defense
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Intruder
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Way
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChoresTest : RaidTest() {
    private val house = rules.home
    private val firstAid = GameAction.Read(BookId("book.first_aid"))
    private val grill = ItemTypeId("item.propane_grill")
    private val plate = ItemTypeId("item.hot_plate")
    private val vegetables = house.garden.gives.let { ItemStack(it.item, it.count) }

    private fun yard(noise: Int = 0, garden: Int = 1, hour: Int = 0, health: Int = 6, energy: Int = 3, things: List<ItemTypeId> = emptyList(), boards: Int = 3, food: Int = 5): GameState =
        home(health, energy, stash = if (food == 0) emptyList() else listOf(ItemStack(beans, food)), hour = hour)
            .let { it.copy(home = it.home.copy(noise = noise, garden = garden, things = things, boards = FenceSide.entries.associateWith { boards })) }

    private fun legal(state: GameState) = engine.legalActions(state)

    @Test
    fun `every job takes its hours and makes its noise, and the quiet way makes none`() {
        val home = yard()
        for (action in listOf(GameAction.Nap, firstAid, GameAction.Tend(Way.QUIET), GameAction.Tend(Way.LOUD), GameAction.Cook(beans))) {
            val after = home.after(action).state
            assertEquals(engine.hours(home, action) to engine.cost(home, action).noise, after.home.hour to after.home.noise, "$action")
            assertTrue(engine.hours(home, action) > 0)
        }
        for (action in listOf(GameAction.Nap, firstAid, GameAction.Tend(Way.QUIET))) assertEquals(0, engine.cost(home, action).noise)
        assertEquals(house.garden.pump.job.noise, engine.cost(home, GameAction.Tend(Way.LOUD)).noise)
        assertEquals(house.noise.max, yard(noise = house.noise.max - 1).after(GameAction.Tend(Way.LOUD)).state.home.noise)
    }

    @Test
    fun `nothing is started that would last into the night`() {
        val pump = yard(hour = rules.day.light - 1)
        assertTrue(GameAction.Tend(Way.LOUD) in legal(pump))
        assertTrue(GameAction.Tend(Way.QUIET) !in legal(pump) && firstAid !in legal(pump))
        val dark = legal(yard(hour = rules.day.light))
        assertTrue(dark.none { it is GameAction.Tend || it is GameAction.Read || it is GameAction.Cook || it is GameAction.Nap })
        // Cold food needs no light.
        assertTrue(GameAction.UseItem(beans) in dark && GameAction.Sleep in dark)
    }

    @Test
    fun `the garden grows at night and by work, and a harvest fills the stash`() {
        val garden = house.garden
        assertEquals(1 + garden.perNight, yard().after(GameAction.Sleep).state.home.garden)
        assertEquals(1 + garden.tend.growth, yard().after(GameAction.Tend(Way.QUIET)).state.home.garden)
        assertEquals(garden.ready, yard(garden = garden.ready - 1).after(GameAction.Tend(Way.LOUD)).state.home.garden)
        assertTrue(GameAction.Harvest !in legal(yard()))
        val ready = yard(garden = garden.ready)
        assertTrue(legal(ready).none { it is GameAction.Tend })
        assertEquals(garden.ready, ready.after(GameAction.Sleep).state.home.garden)
        val step = ready.after(GameAction.Harvest)
        assertEquals(0 to true, step.state.home.garden to (vegetables in step.state.home.stash))
    }

    @Test
    fun `a hot meal gives more than a cold one, the same on every stove, and each stove is quieter`() {
        val cook = GameAction.Cook(beans)
        val noise = listOf(emptyList(), listOf(grill), listOf(grill, plate), listOf(plate)).map { things ->
            val step = yard(things = things).after(cook)
            assertEquals(6 + house.stove.health to 3 + 3 + house.stove.energy, step.state.survivor.let { it.health to it.energy })
            assertEquals(4, step.state.home.stash.single().count)
            step.state.home.noise
        }
        assertEquals(listOf(house.stove.job.noise, 8, 0, 0), noise)
        assertTrue(legal(yard(food = 0)).none { it is GameAction.Cook })
        assertTrue(legal(yard(health = 10, energy = 10)).none { it is GameAction.Cook })
    }

    @Test
    fun `a book is read in two sittings, and then it helps for good`() {
        val evening = yard(health = 1)
        val half = evening.after(firstAid)
        assertEquals(listOf(false), half.all<GameEvent.BookRead>().map { it.finished })
        assertEquals(engine.sleepHealth(evening), engine.sleepHealth(half.state))
        val done = half.state.after(firstAid)
        assertEquals(listOf(true), done.all<GameEvent.BookRead>().map { it.finished })
        assertEquals(engine.sleepHealth(evening) + 2, engine.sleepHealth(done.state))
        assertTrue(firstAid !in legal(done.state))
    }

    @Test
    fun `whoever is quiet at home is never visited, not even after loud raids that end in the dark`() {
        var home = yard(health = 10, energy = 10, food = 200)
        repeat(60) {
            val out = home.after(GameAction.GoOut(home.home.places.first().building.id)).state
            val late = out.copy(raid = out.raid.copy(loudest = 100), home = out.home.copy(hour = rules.day.light))
            home = late.after(GameAction.Leave(frontDoor)).state
            assertEquals(house.noise.afterLoudRaid + house.noise.afterDark, home.home.noise)
            home = home.copy(home = home.home.copy(hour = 0))
            for (action in legal(home).filter { engine.cost(home, it).noise == 0 && it !is GameAction.GoOut && it !is GameAction.Sleep && it !is GameAction.PutAway }) if (action in legal(home)) home = home.after(action).state
            assertEquals(emptyList(), engine.visitors(home))
            val step = home.after(GameAction.Sleep)
            assertEquals(emptyList(), step.all<GameEvent.NightVisit>())
            home = step.state
        }
    }

    @Test
    fun `those who are said to come are those who come, and each takes one board`() {
        for (noise in 0..house.noise.max) {
            val evening = yard(noise = noise)
            val sides = engine.visitors(evening)
            assertEquals(house.noise.visits.lastOrNull { noise >= it.from }?.dead ?: 0, sides.size)
            // More noise never moves those who are there already.
            assertEquals(sides, engine.visitors(yard(noise = house.noise.max)).take(sides.size))
            val step = evening.after(GameAction.Sleep)
            assertEquals(sides.size, step.all<GameEvent.NightVisit>().sumOf { it.boards + it.gotIn })
            assertEquals(FenceSide.entries.associateWith { side -> (3 - sides.count { it == side }).coerceAtLeast(0) }, step.state.home.boards)
            assertEquals((noise - house.noise.fallsPerNight).coerceAtLeast(0), step.state.home.noise)
            assertEquals(6 + 4, step.state.survivor.health)
        }
    }

    @Test
    fun `where there are no boards they get in, and nothing else can be done until they are gone`() {
        val morning = yard(noise = 100, boards = 0).after(GameAction.Sleep).state
        assertEquals(4, morning.home.inYard.size)
        assertEquals(setOf<GameAction>(GameAction.Defend(Defense.STRIKE), GameAction.Defend(Defense.BREATHE)), legal(morning).toSet())
        var state = morning
        var turns = 0
        while (state.home.inYard.isNotEmpty()) {
            state = state.after(legal(state).first()).state
            assertTrue(++turns < 50)
        }
        assertTrue(GameAction.Sleep in legal(state))
    }

    @Test
    fun `the yard never kills and never leaves the survivor without a choice`() {
        for (health in 1..10) for (energy in 0..10) for (how in Defense.entries) {
            var state = yard(health = health, energy = energy).let { it.copy(home = it.home.copy(inYard = List(4) { Intruder(FenceSide.LEFT, 2) })) }
            repeat(40) {
                val action = GameAction.Defend(how).takeIf { it in legal(state) } ?: legal(state).first()
                state = state.after(action).state
                assertTrue(state.survivor.health >= 1 && legal(state).isNotEmpty())
            }
        }
    }

    @Test
    fun `what was carried home for the home gets its place`() {
        val out = start(pack = listOf(ItemStack(grill, 1), ItemStack(beans, 1))).after(GameAction.Leave(frontDoor))
        assertEquals(listOf(grill), out.state.home.things)
        assertEquals(listOf(beans), out.state.survivor.pack.map { it.item })
        assertEquals(listOf(grill), out.all<GameEvent.ThingAdded>().map { it.item })
    }
}
