package dev.whatsleft.engine

import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.*
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PeopleTest : RaidTest() {
    private val mara = SurvivorId(1)
    private val jonas = SurvivorId(2)

    private fun two(health: Int = 10, energy: Int = 10): GameState = home(stash = listOf(ItemStack(beans, 5)), pack = bat).let {
        it.copy(people = it.people.withPerson(Survivor(jonas, "Jonas", health, energy, rules.survivor.stats, listOf(ItemStack(jug, 1)), inHand = null, worn = emptySet(), movedIn = 3)))
    }

    private val goOut = TownAction.GoOut(BuildingId(2))

    /** Done when, W-93. */
    @Test
    fun `one goes out, and the other is at home and has nothing to do with it`() {
        for (seed in 1L..100L) {
            val dice = Random(seed)
            val random = RandomStreams.fromSeed(seed)
            var state = two(health = 4, energy = 5)
            val other = state.people.getValue(jonas)
            state = engine.reduce(state, goOut, random).state
            assertEquals(listOf(mara), state.raid.team)
            repeat(60) {
                if (!state.isOver && !state.isAtHome) state = engine.reduce(state, engine.legalActions(state).random(dice), random).state
                assertEquals(other, state.people.getValue(jonas))
                assertEquals(setOf(mara, jonas), state.people.keys)
                assertEquals(if (state.raid.status == RaidStatus.LEFT) emptyList() else listOf(mara), state.raid.team)
                // Jonas stays at home and alive, whatever happens to Mara.
                assertTrue(state.copy(you = jonas).let { it.isAtHome && !it.isOver })
            }
        }
    }

    @Test
    fun `whoever is at home while somebody is out can work there, and leaves the raid alone`() {
        val out = two(energy = 5).after(goOut).state
        val home = out.copy(you = jonas)
        val legal = engine.legalActions(home)
        assertTrue(HomeAction.Tend(Way.QUIET) in legal && legal.none { it is RaidAction.Move || it is TownAction.GoOut }, "$legal")
        val after = home.after(HomeAction.Cook(beans)).state
        assertEquals(out.raid, after.raid)
        assertEquals(out.people.getValue(mara), after.people.getValue(mara))
        assertEquals(jonas to 10, after.survivor.run { id to energy })
    }

    @Test
    fun `what one of them does at home changes nobody else`() {
        for (you in listOf(mara, jonas)) {
            val state = two(health = 5, energy = 5).copy(you = you)
            for (action in engine.legalActions(state)) {
                val after = state.after(action).state
                assertEquals(state.people - you, after.people - you, "$action")
                assertEquals(you, after.you)
            }
        }
    }

    @Test
    fun `after a death the stranger gets an id of their own, and whoever lives here stays`() {
        val dead = two().let { it.copy(people = it.people.withPerson(it.survivor.copy(health = 0)), home = it.home.copy(things = listOf(rules.home.bench.item))) }
        val next = dead.after(HomeAction.MoveIn).state
        assertEquals(setOf(jonas, SurvivorId(3)), next.people.keys)
        assertEquals(SurvivorId(3) to 2, next.you to next.survivor.movedIn)
        assertEquals(dead.people.getValue(jonas), next.people.getValue(jonas))
        assertEquals(listOf(Life("Mara", 1)), next.home.former)
    }
}
