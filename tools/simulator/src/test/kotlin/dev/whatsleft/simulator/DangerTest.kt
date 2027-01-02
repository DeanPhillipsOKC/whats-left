package dev.whatsleft.simulator

import dev.whatsleft.content.loadContent
import dev.whatsleft.testing.onlyWhenDeep
import kotlin.test.Test
import kotlin.test.assertTrue

/** Done when, W-135: a bot that kills the sleeping ones first has most of a room after it, and a dangerous place can be the end of it. */
class DangerTest {
    private val simulator = Simulator(loadContent())

    @Test
    fun `the more dangerous a place, the more of the dead come, and the more often somebody goes down`() {
        onlyWhenDeep()
        val (came, fell) = (1..3).map { danger ->
            val raids = (1L..RAIDS).toList().parallelStream().map { simulator.raid(Style.FIGHTER, danger, it) }.toList()
            raids.sumOf { it.tally.came } * 100 / raids.sumOf { it.tally.met } to raids.count { it.died } * 100 / raids.size
        }.unzip()
        val all = "Came: $came. Went down: $fell."
        assertTrue(came[0] >= 40 && came[1] >= 55 && came[2] >= 63, all)
        assertTrue(fell[0] <= 5 && fell[1] <= 10 && fell[2] in 13..30, all)
    }

    private companion object {
        const val RAIDS = 400L
    }
}
