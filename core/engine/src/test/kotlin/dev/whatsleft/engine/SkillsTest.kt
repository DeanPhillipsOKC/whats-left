package dev.whatsleft.engine

import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SkillsTest : RaidTest() {
    private val leave = GameAction.Leave(frontDoor)

    /** Just out of a building, with [prizes] taken so far and [skills] learned. */
    private fun out(prizes: Int, skills: List<String> = emptyList(), seed: Long = 1): GameState {
        val state = start(ahead = listOf(building(2, "pharmacy"), building(3, "clinic", risky = true)))
        return state.copy(run = state.run.copy(seed = seed, prizes = prizes), survivor = state.survivor.copy(skills = ids(skills))).after(leave).state
    }

    private fun ids(names: List<String>) = names.map { SkillId("skill.$it") }

    private fun GameState.offered() = engine.legalActions(this).filterIsInstance<GameAction.Learn>().map { it.skill }

    private fun with(vararg skills: String, state: GameState = start()) = state.copy(survivor = state.survivor.copy(skills = ids(skills.toList())))

    @Test
    fun `a prize is worth one lesson, taken before going on`() {
        assertEquals(emptyList(), out(prizes = 0).offered())
        val out = out(prizes = 1)
        assertEquals(rules.run.lessonsOffered, engine.legalActions(out).size)
        assertEquals(rules.run.lessonsOffered, out.offered().distinct().size)
        for (skill in out.offered()) {
            val step = out.after(GameAction.Learn(skill))
            assertEquals(listOf(skill), step.state.survivor.skills)
            assertEquals(listOf(GameEvent.SkillLearned(skill)), step.all<GameEvent.SkillLearned>())
            assertEquals(out.turn to out.raid.noise, step.state.turn to step.state.raid.noise)
            assertTrue(engine.legalActions(step.state).all { it is GameAction.GoOn })
        }
    }

    @Test
    fun `the same seed offers the same, whatever was done in the building`() {
        val out = out(prizes = 1)
        val worse = out.copy(turn = 99, survivor = out.survivor.copy(health = 1, energy = 0, pack = bat))
        assertEquals(out.offered(), worse.offered())
        assertTrue((1L..50L).map { out(prizes = 1, seed = it).offered().toSet() }.toSet().size > 20)
        // Everything comes up sooner or later.
        assertEquals(content.skills.keys, (1L..50L).flatMap { out(prizes = 1, seed = it).offered() }.toSet())
        // The next lesson is another one.
        assertTrue((1L..20L).any { out(1, seed = it).offered() != out(2, listOf("tough"), it).offered() })
    }

    @Test
    fun `nothing is offered more often than it can be learned, and then the run goes on`() {
        var state = out(prizes = 1_000)
        while (true) state = state.after(engine.legalActions(state).firstOrNull { it is GameAction.Learn } ?: break).state
        assertEquals(content.skills.mapValues { it.value.most }, state.survivor.skills.groupingBy { it }.eachCount())
        assertEquals(2, engine.legalActions(state).count { it is GameAction.GoOn })
    }

    @Test
    fun `every skill does what it says`() {
        val plain = start()
        assertEquals(Stats(4, 5, 4), engine.stats(with("strong_arms", "steady_hands", "steady_hands", "light_feet")))
        assertEquals(Limits(13, 13, 15), engine.limits(with("tough", "good_lungs", "deep_pockets")))
        val tired = with("light_eater", "light_eater", "tough").let { it.copy(survivor = it.survivor.copy(health = 1)) }
        assertEquals(rules.run.sleepHealth + 6, engine.sleepHealth(tired))
        assertEquals(1, engine.sleepHealth(plain.copy(survivor = plain.survivor.copy(health = 9))))

        val careful = GameAction.Search(SearchCare.CAREFUL)
        assertEquals(2, engine.cost(with("keen_eye"), careful).turns)
        assertEquals(1, engine.cost(with("keen_eye"), GameAction.Search(SearchCare.FAST)).turns)

        val slip = GameAction.SlipPast(frontDoor)
        val fight = start(enemies = listOf(awake(1, room = 0)))
        assertEquals(engine.chance(fight, slip)!! + 20, engine.chance(with("slippery", "slippery", state = fight), slip))
    }

    @Test
    fun `more health and energy help at once, and healing goes up to the new limit`() {
        val hurt = out(prizes = 1, seed = (1L..50L).first { SkillId("skill.tough") in out(prizes = 1, seed = it).offered() }).let { it.copy(survivor = it.survivor.copy(health = 4)) }
        val tough = hurt.after(GameAction.Learn(SkillId("skill.tough"))).state
        assertEquals(7, tough.survivor.health)
        val bandage = ItemStack(ItemTypeId("item.bandage"), 1)
        val full = with("tough", state = start(health = 12, pack = listOf(bandage)))
        assertEquals(13, full.after(GameAction.UseItem(bandage.item)).state.survivor.health)
    }

    @Test
    fun `a bigger pack holds more`() {
        val water = ItemStack(jug, 20)
        val found = { state: GameState -> state.after(GameAction.Search(SearchCare.CAREFUL)).state.survivor.pack.sumOf { it.count } }
        assertEquals(found(start(loot = listOf(water))) + 3 / engine.slotsUsed(start(pack = listOf(ItemStack(jug, 1)))), found(with("deep_pockets", state = start(loot = listOf(water)))))
    }
}
