package dev.whatsleft.engine.indoors

import dev.whatsleft.engine.Step
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Done when, W-113: there is one noise in the building, and it is clear who makes it. */
class NoiseTest : TwoRooms() {
    private val noise = content.rules.noise

    private fun GameState.loud(level: Int) = copy(raid = raid.copy(noise = level))

    private fun Step.made() = events.filterIsInstance<RaidEvent.NoiseMade>()

    private fun Step.crossed() = events.filterIsInstance<RaidEvent.NoiseThresholdCrossed>()

    /** What Dean ran into on 2026-12-30: he lay low, then his companion struck, and the dead came. */
    @Test
    fun `one lies low, then the other strikes, and every step of it can be seen`() {
        val searched = rooms(Place(4, 28), mara = Place(12, 28), search = SearchState.SEARCHED_CAREFULLY).loud(80)
        val low = searched.does(IndoorAction.LieLow)
        assertEquals(emptyList(), low.made())
        val falls = low.state.raid.noise
        assertEquals(falls, low.events.filterIsInstance<RaidEvent.NoiseChanged>().last().to)

        // Loud enough that her blow is what draws the group.
        val state = low.state.with { it.copy(dead = listOf(dead(1, 16, 28)), known = setOf(EnemyId(1))) }.loud(noise.drawGroup.at - 1)
        val blow = state.does(FightAction.Strike(MARA, EnemyId(1)))
        assertEquals(listOf(MARA to Sound.BLOW), blow.made().map { it.who to it.what })
        // The building hasn't heard it yet, and it is hers.
        assertEquals(state.raid.noise, blow.state.raid.noise)
        assertEquals(blow.made().single().noise, blow.state.crowd().people.getValue(MARA).noise)
        assertEquals(0, blow.state.crowd().people.getValue(YOU).noise)

        val over = blow.state.does(FightAction.EndTurn)
        assertEquals(listOf(RaidEvent.NoiseThresholdCrossed(noise.drawGroup.at, Noise(Sound.BLOW, MARA))), over.crossed())
        assertNull(over.state.crowd().lastNoise)
    }

    @Test
    fun `the last one who made a noise is named`() {
        val state = rooms(Place(4, 28), dead(1, 16, 28), mara = Place(12, 28)).loud(noise.drawRunner.at - 1)
        val both = state.does(FightAction.Strike(MARA, EnemyId(1))).state.does(FightAction.Walk(YOU, Place(4, 20))).state
        assertEquals(Noise(Sound.STEPS, YOU), both.crowd().lastNoise)
        assertEquals(Noise(Sound.STEPS, YOU), both.does(FightAction.EndTurn).crossed().single().by)
    }

    @Test
    fun `something louder than anybody is named instead`() {
        val lure = Lure(RoomId(1), noise = 30, from = 1, until = 5, at = null, isSudden = false)
        val state = rooms(Place(4, 28)).loud(noise.drawRunner.at - 1).let { it.copy(raid = it.raid.copy(lures = listOf(lure.copy(from = it.turn + 1, until = it.turn + 5)))) }
        assertEquals(Noise(Sound.LURE), state.does(IndoorAction.Search(YOU, SearchCare.FAST)).crossed().first().by)
    }

    @Test
    fun `everything that anybody does is told when it is done, and adds up to what is heard`() {
        val step = rooms(Place(4, 28)).loud(40).does(careful)
        assertEquals(content.rules.actions.searchCarefully.noise, step.made().sumOf { it.noise })
        assertEquals(setOf(Sound.SEARCH), step.made().map { it.what }.toSet())
    }
}
