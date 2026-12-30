package dev.whatsleft.engine.indoors

import dev.whatsleft.engine.Step
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Done when, W-113: there is one noise in the building, and it is clear who makes it. */
class NoiseTest : TwoRooms() {
    private val noise = content.rules.noise

    private fun GameState.loud(level: Int) = copy(raid = raid.copy(noise = level))

    private fun Step.made() = events.filterIsInstance<RaidEvent.NoiseMade>()

    private fun Step.crossed() = events.filterIsInstance<RaidEvent.NoiseThresholdCrossed>()

    @Test
    fun `whoever draws a group is named, also when it isn't you`() {
        val state = rooms(Place(4, 28), dead(1, 8, 28), mara = Place(12, 28)).loud(noise.draws.at - 1)
        val both = state.does(FightAction.Strike(YOU, EnemyId(1)))
        val made = both.made()
        assertEquals(YOU to Sound.BLOW, made.first().run { who to what })
        // The last one who made a noise is named.
        assertEquals(RaidEvent.NoiseThresholdCrossed(noise.draws.at, Noise(made.last().what, made.last().who)), both.crossed().single())
        assertNull(both.state.crowd().lastNoise)
        val hers = state.does(IndoorAction.Wait)
        assertEquals(Noise(Sound.BLOW, MARA), hers.crossed().single().by)
    }

    /** Done when, W-119. */
    @Test
    fun `after two are killed with a bat in a quiet building, nobody comes, and it is quiet within 10 turns`() {
        for (seed in 1L..200L) {
            var state = rooms(Place(4, 16), dead(1, 8, 16), dead(2, 8, 20)).let { all -> all.copy(people = all.people.mapValues { (_, person) -> person.copy(pack = listOf(ItemStack(ItemTypeId("item.baseball_bat"), 1)), inHand = ItemTypeId("item.baseball_bat")) }) }
            val random = RandomStreams.fromSeed(seed)
            while (state.raid.status == RaidStatus.ACTIVE && state.crowd().dead.isNotEmpty()) state = engine.reduce(state, FightAction.Strike(YOU, state.crowd().dead.first().id), random).state
            if (state.raid.status != RaidStatus.ACTIVE) continue
            val low = engine.reduce(state, IndoorAction.LieLow, random)
            assertEquals(0, low.state.raid.noise)
            assertTrue(low.state.turn - state.turn <= 10)
            assertTrue(low.state.crowd().dead.isEmpty() && low.state.raid.arrivals.none { it.turn > low.state.turn }, "Seed $seed")
        }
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
        val state = rooms(Place(4, 28)).loud(noise.wakeSleepers.at - 1).let { it.copy(raid = it.raid.copy(lures = listOf(lure.copy(from = it.turn + 1, until = it.turn + 5)))) }
        assertEquals(Noise(Sound.LURE), state.does(IndoorAction.Search(YOU, SearchCare.FAST)).crossed().first().by)
    }

    @Test
    fun `everything that anybody does is told when it is done, and adds up to what is heard`() {
        val step = rooms(Place(4, 28)).loud(20).does(IndoorAction.Search(YOU, SearchCare.FAST))
        assertEquals(content.rules.actions.searchFast.noise, step.made().sumOf { it.noise })
        assertEquals(setOf(Sound.SEARCH), step.made().map { it.what }.toSet())
    }
}
