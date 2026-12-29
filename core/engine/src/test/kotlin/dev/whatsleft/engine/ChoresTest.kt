package dev.whatsleft.engine

import dev.whatsleft.model.BookId
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Way
import dev.whatsleft.model.withPerson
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
            // A short loud trip first, and then a late one on the same day.
            run {
                val early = home.after(GameAction.GoOut(home.home.places.first().building.id)).state
                home = early.copy(raid = early.raid.copy(loudest = 100)).after(GameAction.Leave(frontDoor)).state
            }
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
            assertEquals(sides.size, step.all<GameEvent.NightVisit>().sumOf { visit -> visit.sides.sumOf { it.dead } })
            assertEquals(FenceSide.entries.associateWith { side -> (3 - sides.count { it == side }).coerceAtLeast(0) }, step.state.home.boards)
            assertEquals((noise - house.noise.fallsPerNight).coerceAtLeast(0), step.state.home.noise)
            assertEquals(6 + 4, step.state.survivor.health)
        }
    }

    /** Done when, W-92. */
    @Test
    fun `nobody is ever hurt at night, and nothing keeps the survivor from the day after it`() {
        for (health in 1..10) for (boards in 0..2) for (food in listOf(0, 1, 5)) {
            var state = yard(noise = 100, health = health, boards = boards, food = food)
            repeat(10) {
                val step = state.after(GameAction.Sleep)
                assertTrue(step.state.survivor.health >= state.survivor.health - house.sleep.energy)
                assertTrue(!step.state.isOver && GameAction.Sleep in legal(step.state) && legal(step.state).any { it is GameAction.GoOut })
                state = step.state.copy(home = step.state.home.copy(noise = 100))
            }
        }
    }

    /** Done when, W-92. */
    @Test
    fun `a side without boards costs one step of the garden, or one thing from the biggest pile, and only where somebody came`() {
        val knife = ItemStack(ItemTypeId("item.kitchen_knife"), 1)
        for (seed in 1L..100L) {
            fun evening(garden: Int, boards: Int) = yard(noise = 100, garden = garden, boards = boards).let { it.copy(home = it.home.copy(seed = seed, stash = it.home.stash + knife)) }
            val sides = engine.visitors(evening(3, 0)).toSet().size
            val trampled = evening(3, 0).after(GameAction.Sleep)
            assertEquals((4 - sides * house.openSide.growth).coerceAtLeast(0), trampled.state.home.garden)
            assertEquals(GameEvent.NightVisit::class, trampled.all<GameEvent.NightVisit>().single()::class)
            assertEquals(sides.coerceAtMost(4), trampled.all<GameEvent.NightVisit>().single().growth)
            // What grew in this night is there to be trampled, and after it the stash pays.
            val robbed = evening(0, 0).after(GameAction.Sleep)
            val visit = robbed.all<GameEvent.NightVisit>().single()
            assertEquals(1 to sides - 1, visit.growth to visit.took.sumOf { it.count })
            assertTrue(knife in robbed.state.home.stash)
            assertEquals(5 - (sides - 1), robbed.state.home.stash.first { it.item == beans }.count)
            // A whole fence costs boards and nothing else.
            val held = evening(3, 4).after(GameAction.Sleep)
            assertEquals(listOf(4, 5), held.state.home.run { listOf(garden, stash.first { it.item == beans }.count) })
            assertEquals(4, held.all<GameEvent.NightVisit>().single().sides.sumOf { it.boards })
        }
    }

    @Test
    fun `a home with nothing in it loses nothing`() {
        val bare = yard(noise = 100, garden = 0, boards = 0, food = 0)
        val step = bare.copy(home = bare.home.copy(stash = emptyList())).after(GameAction.Sleep)
        assertEquals(0 to emptyList<ItemStack>(), step.state.home.garden to step.state.home.stash)
        assertTrue(!step.state.isOver)
    }

    @Test
    fun `what was carried home for the home gets its place`() {
        val out = start(pack = listOf(ItemStack(grill, 1), ItemStack(beans, 1))).after(GameAction.Leave(frontDoor))
        assertEquals(listOf(grill), out.state.home.things)
        assertEquals(listOf(beans), out.state.survivor.pack.map { it.item })
        assertEquals(listOf(grill), out.all<GameEvent.ThingAdded>().map { it.item })
    }

    private val scrap = house.scrap.item
    private val bench = house.bench.item

    private fun shed(scraps: Int, things: List<ItemTypeId> = emptyList(), boards: Int = 3, pack: List<ItemStack> = emptyList(), read: Map<BookId, Int> = emptyMap(), hour: Int = 0): GameState =
        yard(things = things, boards = boards, hour = hour).let {
            it.copy(home = it.home.copy(stash = it.home.stash + if (scraps == 0) emptyList() else listOf(ItemStack(scrap, scraps))), people = it.people.withPerson(it.survivor.copy(pack = pack, read = read)))
        }

    private fun GameState.scraps() = (home.stash + survivor.pack).filter { it.item == scrap }.sumOf { it.count }

    @Test
    fun `everything that is built takes its hours and its scrap, and only the fast way is heard`() {
        val knife = ItemTypeId("item.kitchen_knife")
        val armor = ItemTypeId("item.board_armor")
        for (way in Way.entries) for (action in listOf(GameAction.BuildBench(way), GameAction.Improve(knife, way), GameAction.Make(armor, way), GameAction.Fortify(way))) {
            val home = shed(5, things = if (action is GameAction.BuildBench) emptyList() else listOf(bench), pack = listOf(ItemStack(knife, 1)))
            assertTrue(action in legal(home), "$action")
            val after = home.after(action).state
            assertEquals(5 - engine.scrap(home, action), after.scraps(), "$action")
            assertEquals(engine.hours(home, action) to engine.cost(home, action).noise, after.home.hour to after.home.noise, "$action")
            assertTrue(engine.scrap(home, action) > 0 && engine.hours(home, action) > 0)
            assertEquals(way == Way.QUIET, engine.cost(home, action).noise == 0, "$action")
            // One less than it takes, and it can't be done.
            val poor = shed(engine.scrap(home, action) - 1, things = home.home.things, pack = listOf(ItemStack(knife, 1)))
            assertTrue(action !in legal(poor), "$action")
        }
    }

    @Test
    fun `scrap is taken from the pack and the stash alike`() {
        val home = shed(1, pack = listOf(ItemStack(scrap, 2)))
        val after = home.after(GameAction.BuildBench(Way.QUIET)).state
        assertEquals(listOf(bench) to 0, after.home.things to after.scraps())
        assertTrue(legal(after).none { it is GameAction.BuildBench })
    }

    @Test
    fun `a weapon gets better twice, wherever it was worked on`() {
        val knife = ItemTypeId("item.kitchen_knife")
        val file = GameAction.Improve(knife, Way.LOUD)
        val home = shed(5, things = listOf(bench), pack = listOf(ItemStack(knife, 1)))
        val first = home.after(file).state
        val second = first.after(file).state
        assertEquals(listOf(0, 1, 2), listOf(home, first, second).map { engine.attackWith(it, knife).damage.min - engine.attackWith(home, knife).damage.min })
        assertTrue(file !in legal(second))
        assertTrue(legal(second).none { it is GameAction.Improve })
    }

    @Test
    fun `one piece of work strengthens every side, the book counts double, and nothing gets past the most`() {
        fun after(boards: Int, read: Map<BookId, Int> = emptyMap()) = shed(1, boards = boards, read = read).after(GameAction.Fortify(Way.QUIET)).state.home.boards.values.toSet()
        val carpentry = house.books.first { it.boards > 0 }.let { mapOf(it.id to it.sittings) }
        assertEquals(setOf(4), after(3))
        assertEquals(setOf(5), after(3, carpentry))
        assertEquals(setOf(house.fence.most), after(house.fence.most - 1, carpentry))
        assertTrue(legal(shed(1, boards = house.fence.most)).none { it is GameAction.Fortify })
    }

    @Test
    fun `the hand drill makes the quiet way as quick as the hammer`() {
        val quiet = GameAction.Fortify(Way.QUIET)
        val drilled = shed(1, things = listOf(house.fence.drill.item))
        assertEquals(listOf(3, 1), listOf(shed(1), drilled).map { engine.hours(it, quiet) })
        assertEquals(0, engine.cost(drilled, quiet).noise)
    }

    @Test
    fun `boards and nails break up into scrap, and a weapon doesn't`() {
        val boards = ItemTypeId("item.boards")
        val home = shed(0, pack = listOf(ItemStack(boards, 1), ItemStack(ItemTypeId("item.kitchen_knife"), 1)))
        assertEquals(listOf(GameAction.BreakUp(boards)), legal(home).filterIsInstance<GameAction.BreakUp>())
        val after = home.after(GameAction.BreakUp(boards)).state
        assertEquals(2 to 0, after.scraps() to after.home.hour)
        assertTrue(after.survivor.pack.none { it.item == boards })
    }

    @Test
    fun `five pieces of scrap share a slot, and a full slot starts the next`() {
        for (count in 1..12) assertEquals((count + 4) / 5, engine.slotsUsed(ItemStack(scrap, count)))
        val full = List(11) { ItemStack(ItemTypeId("item.${listOf("bandage", "jerky", "nails", "rope", "duct_tape")[it % 5]}"), 1) }.groupBy { it.item }.map { (item, all) -> ItemStack(item, all.size) }
        val home = shed(3, pack = full + ItemStack(scrap, 4))
        assertEquals(12, engine.slotsUsed(home))
        val one = home.after(GameAction.TakeAlong(scrap)).state
        assertEquals(12, engine.slotsUsed(one))
        assertTrue(GameAction.TakeAlong(scrap) !in legal(one))
    }

    @Test
    fun `scrap that was carried home goes to the stash`() {
        val out = start(pack = listOf(ItemStack(scrap, 4), ItemStack(beans, 1))).after(GameAction.Leave(frontDoor)).state
        assertEquals(listOf(beans), out.survivor.pack.map { it.item })
        assertEquals(4, out.home.stash.first { it.item == scrap }.count)
    }
}
