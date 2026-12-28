package dev.whatsleft.engine

import dev.whatsleft.model.BookId
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Hold
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Life
import dev.whatsleft.model.Way
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HerdTest : RaidTest() {
    private val house = rules.home
    private val herd = house.herd
    private val scrap = house.scrap.item
    private val bench = house.bench.item
    private val grill = ItemTypeId("item.propane_grill")

    private fun day(day: Int = 7, noise: Int = 0, herds: Int = 0, health: Int = 10, energy: Int = 10, boards: Int = 3, things: List<ItemTypeId> = emptyList(), stash: List<ItemStack> = emptyList(), seed: Long = 1): GameState =
        home(health, energy, stash = stash).let { it.copy(home = it.home.copy(seed = seed, day = day, danger = day, herdDay = 7, noise = noise, herds = herds, things = things, boards = FenceSide.entries.associateWith { boards })) }

    private fun legal(state: GameState) = engine.legalActions(state)

    private fun GameState.hold(side: FenceSide, how: Hold) = after(GameAction.HoldFence(side, how))

    /** Plays the night out by doing whatever [choose] says. */
    private fun GameState.until(choose: (GameState) -> GameAction): GameState {
        var state = this
        var turns = 0
        while (state.home.herd != null && !state.isOver) {
            state = state.after(choose(state)).state
            assertTrue(++turns <= herd.turns)
        }
        return state
    }

    /** Done when, W-79. */
    @Test
    fun `the number shown in the day is the number that comes, and it comes every seventh night`() {
        for (noise in 0..house.noise.max step 7) for (herds in 0..4) {
            val evening = day(noise = noise, herds = herds)
            val said = engine.herdSize(evening)
            assertEquals(herd.dead + noise / herd.perNoise + herds * herd.perHerd, said)
            assertEquals(emptyList(), engine.visitors(evening))
            assertTrue(GameAction.FaceHerd in legal(evening) && GameAction.Sleep !in legal(evening))
            val step = evening.after(GameAction.FaceHerd)
            assertEquals(said, step.all<GameEvent.HerdCame>().single().dead)
            assertEquals(said, step.state.home.herd!!.run { here.size + coming.size })
        }
        for (day in 1..6) assertTrue(day(day).let { engine.nightsToHerd(it) == 7 - day && GameAction.FaceHerd !in legal(it) && GameAction.Sleep in legal(it) })
        val dawn = day(boards = 6).after(GameAction.FaceHerd).state.until { it.home.herd!!.here.firstOrNull()?.let { dead -> GameAction.HoldFence(dead.side, Hold.STRIKE) }?.takeIf { hit -> hit in legal(it) } ?: GameAction.HoldFence(FenceSide.BACK, Hold.BREATHE) }
        assertEquals(listOf(8, 14, 1), dawn.home.run { listOf(day, herdDay, herds) })
    }

    /** Done when, W-79. */
    @Test
    fun `those who are shown for the next turn are those who come, and everybody is there before dawn`() {
        for (seed in 1L..50L) {
            var state = day(health = 10, boards = 6, noise = 60, seed = seed).after(GameAction.FaceHerd).state
            // Long enough to see all of them come.
            state = state.copy(home = state.home.copy(boards = FenceSide.entries.associateWith { 500 }))
            repeat(herd.turns - 1) {
                val night = state.home.herd!!
                val next = night.coming.filter { it.turn == night.turn + 1 }.map { it.side }
                val after = state.hold(FenceSide.BACK, Hold.BREATHE).state
                assertEquals(night.here.map { it.side } + next, after.home.herd!!.here.map { it.side })
                state = after
            }
            assertEquals(emptyList(), state.home.herd!!.coming)
            // No side is spared.
            assertEquals(FenceSide.entries.toSet(), state.home.herd!!.here.map { it.side }.toSet())
        }
    }

    @Test
    fun `each breaks one board a turn, and where there are none it hurts for one`() {
        val night = day(boards = 2).after(GameAction.FaceHerd).state
        val here = night.home.herd!!.here
        val side = here.first().side
        val away = FenceSide.entries.first { other -> here.none { it.side == other } }
        val broken = night.hold(away, Hold.BREATHE).state
        assertEquals(2 - here.count { it.side == side }, broken.home.boards.getValue(side))
        assertEquals(10, broken.survivor.health)
        val open = night.copy(home = night.home.copy(boards = FenceSide.entries.associateWith { 0 })).hold(away, Hold.BREATHE).state
        assertEquals(10 - here.size, open.survivor.health)
    }

    @Test
    fun `everything at a side costs what it says`() {
        val stash = listOf(ItemStack(scrap, 1), ItemStack(herd.boards.item, 1), ItemStack(herd.tank, 1), ItemStack(ItemTypeId("item.duct_tape"), 1), ItemStack(ItemTypeId("item.nails"), 1))
        val night = day(stash = stash, boards = 1, energy = 5).after(GameAction.FaceHerd).state
        val side = night.home.herd!!.here.first().side
        val clear = night.copy(home = night.home.copy(herd = night.home.herd!!.copy(here = emptyList())))
        fun GameState.left(item: ItemTypeId) = home.stash.any { it.item == item }

        val nailed = clear.hold(side, Hold.NAIL).state
        assertEquals(Triple(3, 4, false), Triple(nailed.home.boards.getValue(side), nailed.survivor.energy, nailed.left(scrap)))
        val boarded = clear.hold(side, Hold.BOARDS).state
        assertEquals(5 to false, boarded.home.boards.getValue(side) to boarded.left(herd.boards.item))
        assertEquals(7, clear.hold(side, Hold.BREATHE).state.survivor.energy)
        val blown = night.hold(side, Hold.TANK)
        assertEquals(1 to false, blown.state.home.boards.getValue(side) to blown.state.left(herd.tank))
        assertEquals(side, blown.all<GameEvent.SideCleared>().single().side)

        val lured = night.hold(side, Hold.LURE).state
        assertTrue(GameAction.HoldFence(side, Hold.LURE) !in legal(lured))
        assertEquals(1, lured.home.boards.getValue(side))
        val struck = night.hold(side, Hold.STRIKE)
        assertEquals(4, struck.state.survivor.energy)
        assertEquals(engine.homeStrike(night), struck.all<GameEvent.IntruderStruck>().single().damage)
    }

    @Test
    fun `whoever knows carpentry gets twice the boards out of every nail`() {
        val book = house.books.first { it.boards > 0 }
        val night = day(stash = listOf(ItemStack(scrap, 1)), boards = 0).after(GameAction.FaceHerd).state
        val learned = night.copy(survivor = night.survivor.copy(read = mapOf<BookId, Int>(book.id to book.sittings)))
        assertEquals(listOf(2, 4), listOf(night, learned).map { engine.boardsFrom(it, Hold.NAIL) })
    }

    /** Done when, W-79. */
    @Test
    fun `leaving by the back door works on every turn, and costs the home what a death would`() {
        for (health in listOf(1, 10)) for (energy in listOf(0, 10)) {
            var state = day(health = health, energy = energy, boards = 6, things = listOf(grill, bench)).after(GameAction.FaceHerd).state
            while (state.home.herd != null && !state.isOver) {
                assertTrue(GameAction.Flee in legal(state))
                val gone = state.after(GameAction.Flee).state
                assertEquals(false to null, gone.isOver to gone.home.herd)
                assertEquals(state.survivor.health, gone.survivor.health)
                assertEquals(listOf(grill) to setOf(0), gone.home.things to gone.home.boards.values.toSet())
                assertEquals(8 to 14, gone.home.day to gone.home.herdDay)
                state = state.hold(FenceSide.BACK, Hold.BREATHE).state
            }
        }
    }

    /** Done when, W-79. */
    @Test
    fun `what the dead leave behind is not in any building, and something new comes first`() {
        val inBuildings = content.rooms.values.flatMap { room -> room.loot.map { it.item } } + content.buildings.values.flatMap { type -> type.prize.holds.map { it.item } + type.earlyWeapon.map { it.item } } + house.finds.map { it.item }
        assertEquals(emptySet(), herd.leaves.toSet() intersect inBuildings.toSet())
        var state = day()
        val left = List(herd.leaves.size + 1) {
            val night = state.copy(survivor = state.survivor.copy(health = 10), home = state.home.copy(day = state.home.herdDay, herds = 0, boards = FenceSide.entries.associateWith { 6 })).after(GameAction.FaceHerd).state
            val quiet = night.copy(home = night.home.copy(herd = night.home.herd!!.copy(turn = herd.turns - 1, here = emptyList(), coming = emptyList())))
            val dawn = quiet.hold(FenceSide.BACK, Hold.BREATHE)
            state = dawn.state
            dawn.all<GameEvent.HerdLeft>().single().left
        }
        assertEquals(herd.leaves + herd.leaves.last(), left)
    }

    private fun GameState.die() = copy(raid = raid.copy(status = dev.whatsleft.model.RaidStatus.DIED), survivor = survivor.copy(health = 0))

    @Test
    fun `a stranger moves in with nothing but the home as it was left`() {
        val knife = ItemTypeId("item.kitchen_knife")
        val dead = day(day = 6, noise = 50, things = listOf(grill, bench), stash = listOf(ItemStack(beans, 3), ItemStack(knife, 1)))
            .let { it.copy(survivor = it.survivor.copy(pack = listOf(ItemStack(jug, 1)), honed = mapOf(knife to 1, ItemTypeId("item.crowbar") to 2), read = mapOf(house.books.first().id to 2))) }.die()
        assertEquals(listOf<GameAction>(GameAction.MoveIn), legal(dead))
        val next = dead.after(GameAction.MoveIn).state
        assertTrue(next.isAtHome && !next.isOver)
        assertNotEquals(dead.survivor.name, next.survivor.name)
        assertEquals(listOf(10, 10), next.survivor.run { listOf(health, energy) })
        assertEquals(true, next.survivor.run { pack.isEmpty() && read.isEmpty() && skills.isEmpty() })
        assertEquals(mapOf(knife to 1), next.survivor.honed)
        assertEquals(dead.home.stash, next.home.stash)
        assertEquals(listOf(grill), next.home.things)
        assertEquals(listOf(7, 7, 11, 4), next.home.run { listOf(day, movedIn, herdDay, danger) })
        assertEquals(listOf(Life(dead.survivor.name, 6)), next.home.former)
    }

    @Test
    fun `whoever dies at the fence leaves the pack at home`() {
        val night = day(health = 1, boards = 0, things = listOf(bench)).let { it.copy(survivor = it.survivor.copy(pack = listOf(ItemStack(jug, 1)))) }.after(GameAction.FaceHerd).state
        val dead = night.hold(FenceSide.BACK, Hold.BREATHE).state
        assertEquals(0 to true, dead.survivor.health to dead.isOver)
        val next = dead.after(GameAction.MoveIn).state
        assertEquals(listOf(ItemStack(jug, 1)), next.home.stash)
        assertNull(next.home.herd)
        assertEquals(1, next.home.herds)
    }

    /** Done when, W-80. */
    @Test
    fun `a home goes through survivors until there is nothing left to lose, and nobody comes back`() {
        var state = day(day = 3, things = listOf(grill, bench))
        val names = mutableListOf(state.survivor.name)
        while (GameAction.MoveIn in legal(state.die())) {
            state = state.die().after(GameAction.MoveIn).state
            names += state.survivor.name
            state = state.copy(home = state.home.copy(day = state.home.day + 4))
        }
        assertEquals(3, names.size)
        assertEquals(names.size, names.toSet().size)
        assertTrue(engine.isLost(state.die()))
        assertEquals(listOf(3, 5), state.home.former.map { it.days })
    }

    @Test
    fun `a home that is rebuilt can go on for as long as there are people`() {
        var state = day(things = listOf(bench))
        val names = mutableSetOf(state.survivor.name)
        repeat(60) {
            state = state.die().after(GameAction.MoveIn).state
            assertTrue(names.add(state.survivor.name))
            assertTrue(engine.nightsToHerd(state) >= herd.awayAfterDeath)
            state = state.copy(home = state.home.copy(stash = listOf(ItemStack(scrap, 1)))).after(GameAction.Fortify(Way.LOUD)).state
        }
    }

    @Test
    fun `running from a home with nothing left ends it`() {
        val gone = day(boards = 0).after(GameAction.FaceHerd).state.after(GameAction.Flee).state
        assertTrue(gone.isOver && gone.home.isLost && engine.isLost(gone))
        assertEquals(emptyList(), legal(gone))
    }
}
