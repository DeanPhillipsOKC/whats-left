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

    @Test
    fun `whoever draws a group is named, also when it isn't you`() {
        val state = rooms(Place(4, 28), dead(1, 8, 28), mara = Place(12, 28)).loud(noise.drawGroup.at - 1)
        val both = state.does(FightAction.Strike(YOU, EnemyId(1)))
        val made = both.made()
        assertEquals(YOU to Sound.BLOW, made.first().run { who to what })
        // The last one who made a noise is named.
        assertEquals(RaidEvent.NoiseThresholdCrossed(noise.drawGroup.at, Noise(made.last().what, made.last().who)), both.crossed().single())
        assertNull(both.state.crowd().lastNoise)
        val hers = state.does(IndoorAction.Wait)
        assertEquals(Noise(Sound.BLOW, MARA), hers.crossed().single().by)
    }

    @Test
    fun `lying low makes no noise at all`() {
        val low = rooms(Place(4, 28), search = SearchState.SEARCHED_CAREFULLY).loud(80).does(IndoorAction.LieLow)
        assertEquals(emptyList(), low.made())
        assertEquals(low.state.raid.noise, low.events.filterIsInstance<RaidEvent.NoiseChanged>().last().to)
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
