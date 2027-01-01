package dev.whatsleft.simulator

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.GameState
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.testing.isDeep
import dev.whatsleft.testing.many
import dev.whatsleft.testing.onlyWhenDeep
import dev.whatsleft.worldgen.RaidGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Done when, W-130: the bots play every kind of building, and none is always won or always lost. */
class KindsTest {
    private val content = loadContent()
    private val engine = Engine(content, RaidGenerator(content))
    private val generator = RaidGenerator(content)

    private class End(val fell: Boolean, val prize: Boolean, val used: Boolean, val turns: Int)

    /** Somebody who is fresh, with a bat in their hands, goes into one building alone. */
    private fun play(type: BuildingTypeId, seed: Long, style: Style): End = play(generator.start(seed, type).state, seed, style)

    private fun play(start: GameState, seed: Long, style: Style, usesFeatures: Boolean = true): End {
        var state = engine.withPlaces(start, RandomStreams.fromSeed(seed))
        val random = RandomStreams.fromSeed(seed)
        val bot = Bot(style, content, usesFeatures, takesAlong = false)
        var used = false
        var actions = 0
        while (state.raid.status == RaidStatus.ACTIVE && actions++ < 400) {
            val action = bot.choose(View(state, engine))
            used = used || action is IndoorAction.UseFeature
            state = engine.reduce(state, action, random).state
        }
        return End(state.raid.status == RaidStatus.FELL || state.raid.status == RaidStatus.DIED, state.raid.building.prize.opened, used, state.turn)
    }

    @Test
    fun `no kind of building is always won or always lost`() {
        val each = many(deep = 200, everyday = 20)
        for (type in content.buildings.keys) {
            val ends = Style.entries.flatMap { style -> (1L..each).toList().parallelStream().map { play(type, it, style) }.toList() }
            fun percent(isSo: (End) -> Boolean) = ends.count(isSo) * 100.0 / ends.size
            println("%-28s fell %4.1f%%   prize %4.1f%%   used its rule %4.1f%%   %.0f turns".format(type.value, percent { it.fell }, percent { it.prize }, percent { it.used }, ends.map { it.turns }.average()))
            assertTrue(ends.any { it.prize && !it.fell }, "Nobody gets the prize of ${type.value}")
            assertTrue(percent { it.fell } < 70, "Hardly anybody gets out of ${type.value}")
            if (isDeep) assertTrue(ends.any { it.fell }, "Everybody gets out of ${type.value}")
        }
    }

    /** Dean, 2027-01-01: downtown is the most dangerous part of the city. Nobody rings the bell of the school here, which the bots do too often and seldom survive. */
    @Test
    fun `nowhere do more of them fall than downtown`() {
        onlyWhenDeep()
        val fell = content.town.neighborhoods.associate { part ->
            val places = content.town.places.filter { it.neighborhood == part.id }
            val ends = Style.entries.flatMap { style ->
                (1L..150L).toList().parallelStream().map { seed ->
                    val start = generator.start(seed, content.buildings.keys.first()).state
                    play(start.copy(raid = generator.open(start.home, places[(seed % places.size).toInt()].number).copy(team = start.raid.team)), seed, style, usesFeatures = false)
                }.toList()
            }
            println("%-16s fell %4.1f%%   prize %4.1f%%".format(part.name, ends.count { it.fell } * 100.0 / ends.size, ends.count { it.prize } * 100.0 / ends.size))
            part.name to ends.count { it.fell }
        }
        assertEquals("Copper Square", fell.maxByOrNull { it.value }!!.key, "$fell")
    }
}
