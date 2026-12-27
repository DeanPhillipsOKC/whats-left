package dev.whatsleft.simulator

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.worldgen.RaidGenerator

enum class Ending {
    LEFT,
    DIED,

    /** The raid was still going, but nothing was legal. Always a bug in the rules. */
    STUCK,

    /** Cut off after [Simulator.MOST_ACTIONS]. Always a bug in the bot or the rules. */
    NEVER_ENDED,
}

data class RaidResult(
    val seed: Long,
    val building: BuildingTypeId,
    val ending: Ending,
    val turns: Int,
    val peakNoise: Int,
    /** Items picked up, not counting keys. */
    val found: Int,
    /** Those of [found] that give back stamina. */
    val foundForStamina: Int,
    /** Those of [found] that do nothing in a raid yet. */
    val foundWithNoUse: Int,
    /** Items in the pack on the way out, not counting keys. 0 for the dead. */
    val carriedOut: Int,
)

class Simulator(private val content: GameContent) {
    private val engine = Engine(content)
    private val generator = RaidGenerator(content)
    private val types = content.buildings.keys.toList()

    /** One raid for each seed, going through the building types in turn. */
    fun play(style: Style, seeds: LongRange): List<RaidResult> = seeds.map { seed ->
        play(seed, types[Math.floorMod(seed, types.size)], Bot(style, content))
    }

    fun play(seed: Long, building: BuildingTypeId, player: Player): RaidResult {
        val start = generator.start(seed, building)
        val random = RandomStreams(start.random)
        var state = start.state
        var peakNoise = state.raid.noise
        val found = mutableListOf<ItemStack>()
        var actions = 0
        var ending: Ending? = null
        while (ending == null) {
            val view = View(state, engine)
            ending = when {
                state.raid.status == RaidStatus.LEFT -> Ending.LEFT
                state.raid.status == RaidStatus.DIED -> Ending.DIED
                view.legal.isEmpty() -> Ending.STUCK
                actions == MOST_ACTIONS -> Ending.NEVER_ENDED
                else -> null
            }
            if (ending == null) {
                val step = engine.reduce(state, player.choose(view), random)
                state = step.state
                actions++
                peakNoise = maxOf(peakNoise, state.raid.noise)
                found += step.events.filterIsInstance<GameEvent.ItemFound>().map { it.found }
            }
        }
        val carriedOut = if (ending == Ending.LEFT) countLoot(state.survivor.pack) else 0
        return RaidResult(
            seed, building, ending, state.turn, peakNoise, countLoot(found),
            foundForStamina = countLoot(found.filter { (content.items.getValue(it.item).use?.stamina ?: 0) > 0 }),
            foundWithNoUse = countLoot(found.filter { !content.items.getValue(it.item).worksInARaid }),
            carriedOut,
        )
    }

    private fun countLoot(items: List<ItemStack>): Int =
        items.filter { ItemTag.KEY !in content.items.getValue(it.item).tags }.sumOf { it.count }

    companion object {
        const val MOST_ACTIONS = 2_000
    }
}
