package dev.whatsleft.simulator

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.model.*
import dev.whatsleft.testing.onlyWhenDeep
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.test.Test
import kotlin.test.assertTrue

private val FRIEND = SurvivorId(2)

/** The same raids alone, and with somebody who is told the same thing all the time. */
class TogetherTest {
    private val content = loadContent()
    private val generator = RaidGenerator(content)
    private val engine = Engine(content, generator)
    private val buildings = content.buildings.keys.toList()

    /** [found] is what came out of the building with them. */
    private data class End(val died: Boolean, val lost: Int, val found: Int, val friendFell: Boolean)

    private fun play(seed: Long, order: Order?, style: Style): End {
        val alone = generator.start(seed, buildings[(seed % buildings.size).toInt()]).state.let { it.copy(raid = it.raid.copy(meeting = null)) }
        val name = content.rules.meetings.names.let { it[(seed % it.size).toInt()].name }
        val friend = alone.survivor.copy(id = FRIEND, name = name, health = content.rules.survivor.health)
        val team = if (order == null) alone else alone.copy(people = alone.people + (FRIEND to friend), raid = alone.raid.copy(team = alone.raid.team + FRIEND, companion = friend))
        val start = engine.withPlaces(team, RandomStreams.fromSeed(seed))
        var state = start
        val bot = Bot(style, content, takesAlong = false, order = order ?: Order.PROTECT)
        val random = RandomStreams.fromSeed(seed)
        var fell = false
        var moves = 0
        while (state.raid.status == RaidStatus.ACTIVE && !state.isAtHome && moves++ < 600) {
            val step = engine.reduce(state, bot.choose(View(state, engine)), random)
            fell = fell || step.events.any { it is FightEvent.PersonFell && it.who == FRIEND }
            state = step.state
        }
        val out = state.isAtHome || state.raid.status == RaidStatus.LEFT
        val found = if (out) state.survivor.pack.sumOf { it.count } + (if (state.isAtHome) state.home.stash.sumOf { it.count } else 0) - start.survivor.pack.sumOf { it.count } - start.home.stash.sumOf { it.count } else 0
        return End(!out, start.survivor.health - state.survivor.health, found, fell)
    }

    /** Done when, W-120. */
    @Test
    fun `whoever has somebody along does better than alone, whatever they shout but for getting out`() {
        onlyWhenDeep()
        for (style in listOf(Style.FIGHTER, Style.GREEDY)) {
            val table = (listOf(null) + Order.entries).associateWith { order -> (1L..RAIDS).toList().parallelStream().map { play(it, order, style) }.toList() }
            for ((order, ends) in table) println("%-8s %-8s died %4.1f%%  lost %.2f  found %.1f  fell %4.1f%%".format(style, order ?: "alone", ends.count { it.died } * 100.0 / RAIDS, ends.map { it.lost }.average(), ends.map { it.found }.average(), ends.count { it.friendFell } * 100.0 / RAIDS))
            val alone = table.getValue(null)
            fun List<End>.died() = count { it.died }
            for (order in Order.entries - Order.OUT) assertTrue(table.getValue(order).died() < alone.died(), "$style with $order")
        }
    }

    private companion object {
        const val RAIDS = 600L
    }
}
