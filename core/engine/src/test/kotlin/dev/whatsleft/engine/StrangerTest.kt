package dev.whatsleft.engine

import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Life
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.withPerson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class StrangerTest : RaidTest() {
    private val house = rules.home
    private val scrap = house.scrap.item
    private val bench = house.bench.item
    private val grill = ItemTypeId("item.propane_grill")

    private fun day(day: Int = 7, noise: Int = 0, boards: Int = 3, things: List<ItemTypeId> = emptyList(), stash: List<ItemStack> = emptyList()): GameState =
        home(stash = stash).let { it.copy(home = it.home.copy(day = day, danger = day, noise = noise, things = things, boards = FenceSide.entries.associateWith { boards })) }

    private fun legal(state: GameState) = engine.legalActions(state)

    private fun GameState.die() = copy(raid = raid.copy(status = RaidStatus.DIED, team = listOf(you)), people = people.withPerson(survivor.copy(health = 0)))

    @Test
    fun `a stranger moves in to the home as it was left, with what goes with who they were`() {
        val knife = ItemTypeId("item.kitchen_knife")
        val dead = day(day = 6, noise = 50, things = listOf(grill, bench), stash = listOf(ItemStack(beans, 3), ItemStack(knife, 1)))
            .let { it.copy(people = it.people.withPerson(it.survivor.copy(pack = listOf(ItemStack(jug, 1)), honed = mapOf(knife to 1, ItemTypeId("item.crowbar") to 2), read = mapOf(house.books.first().id to 2)))) }.die()
        assertEquals(listOf<GameAction>(HomeAction.MoveIn), legal(dead))
        val next = dead.after(HomeAction.MoveIn).state
        assertTrue(next.isAtHome && !next.isOver)
        assertNotEquals(dead.survivor.name, next.survivor.name)
        assertEquals(listOf(10, 10), next.survivor.run { listOf(health, energy) })
        assertEquals(true, next.survivor.run { read.isEmpty() && skills.isEmpty() })
        val background = content.backgrounds.getValue(next.survivor.background!!)
        assertEquals(background.starts.map { it.item to it.count }, next.survivor.pack.map { it.item to it.count })
        assertEquals(background.inHand to listOfNotNull(background.knows), next.survivor.inHand to next.survivor.techniques)
        assertEquals(mapOf(knife to 1), next.survivor.honed)
        assertEquals(dead.home.stash, next.home.stash)
        assertEquals(listOf(grill), next.home.things)
        assertEquals(listOf(7, 7, 4), listOf(next.home.day, next.survivor.movedIn, next.home.danger))
        assertEquals(listOf(Life(dead.survivor.name, 6)), next.home.former)
    }

    /** Only somebody from a home that was saved while there was still a herd. */
    @Test
    fun `whoever died at home leaves the pack there`() {
        val dead = day(things = listOf(bench)).let { it.copy(people = it.people.withPerson(it.survivor.copy(health = 0, pack = listOf(ItemStack(jug, 1))))) }
        assertTrue(dead.isOver)
        assertEquals(listOf(ItemStack(jug, 1)), dead.after(HomeAction.MoveIn).state.home.stash)
    }

    /** Done when, W-80. */
    @Test
    fun `a home goes through survivors until there is nothing left to lose, and nobody comes back`() {
        var state = day(day = 3, things = listOf(grill, bench))
        val names = mutableListOf(state.survivor.name)
        while (HomeAction.MoveIn in legal(state.die())) {
            state = state.die().after(HomeAction.MoveIn).state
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
            state = state.die().after(HomeAction.MoveIn).state
            assertTrue(names.add(state.survivor.name))
            state = state.copy(home = state.home.copy(stash = listOf(ItemStack(scrap, 1)))).after(work("fence_loud")).state
        }
    }
}
