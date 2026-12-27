package dev.whatsleft.simulator

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.Engine
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.worldgen.RaidGenerator

enum class Ending {
    /** Got out of the last building. */
    FINISHED,

    /** Got out of an earlier one and did not go on. */
    STOPPED,
    DIED,

    /** The run was still going, but nothing was legal. Always a bug in the rules. */
    STUCK,

    /** Cut off after [Simulator.MOST_ACTIONS]. Always a bug in the bot or the rules. */
    NEVER_ENDED,
}

/** What happened in one building of a run. */
data class RaidResult(
    val building: BuildingTypeId,
    val died: Boolean,
    val turns: Int,
    val peakNoise: Int,
    /** Items picked up, not counting keys. */
    val found: Int,
    /** Those of [found] that give back stamina. */
    val foundForStamina: Int,
    /** Those of [found] that do nothing in a raid yet. */
    val foundWithNoUse: Int,
)

data class RunResult(
    val seed: Long,
    val ending: Ending,
    /** One for each building entered, in order. */
    val raids: List<RaidResult>,
    /** Items in the pack at the end, not counting keys. 0 for the dead. */
    val carriedOut: Int,
    /** Names of the recipes that could be made at some moment, whether or not they were. */
    val couldMake: Set<String>,
)

class Simulator(private val content: GameContent) {
    private val engine = Engine(content)
    private val generator = RaidGenerator(content)

    /** One run for each seed. */
    fun play(style: Style, seeds: LongRange): List<RunResult> = seeds.map { play(it, Bot(style, content)) }

    fun play(seed: Long, player: Player): RunResult {
        val start = generator.startRun(seed)
        val random = RandomStreams(start.random)
        var state = start.state
        val raids = mutableListOf<RaidResult>()
        var peakNoise = 0
        val found = mutableListOf<ItemStack>()
        fun finishRaid() {
            raids += resultOf(state, peakNoise, found)
            peakNoise = 0
            found.clear()
        }
        val couldMake = mutableSetOf<String>()
        var actions = 0
        var ending: Ending? = null
        while (ending == null) {
            val view = View(state, engine)
            couldMake += view.legal.filterIsInstance<GameAction.Craft>().map { content.recipes.getValue(it.recipe).name }
            ending = when {
                state.raid.status == RaidStatus.DIED -> Ending.DIED
                state.run.stopped -> Ending.STOPPED
                state.isOver -> Ending.FINISHED
                view.legal.isEmpty() -> Ending.STUCK
                actions == MOST_ACTIONS -> Ending.NEVER_ENDED
                else -> null
            }
            if (ending == null) {
                val action = player.choose(view)
                if (action == GameAction.GoOn) finishRaid()
                val step = engine.reduce(state, action, random)
                state = step.state
                actions++
                peakNoise = maxOf(peakNoise, state.raid.noise)
                found += step.events.filterIsInstance<GameEvent.ItemFound>().map { it.found }
            }
        }
        finishRaid()
        val gotOut = ending == Ending.FINISHED || ending == Ending.STOPPED
        return RunResult(seed, ending, raids, carriedOut = if (gotOut) countLoot(state.survivor.pack) else 0, couldMake)
    }

    private fun resultOf(state: GameState, peakNoise: Int, found: List<ItemStack>) = RaidResult(
        state.raid.building.type,
        died = state.raid.status == RaidStatus.DIED,
        turns = state.turn - state.raid.startedAt,
        peakNoise,
        countLoot(found),
        foundForStamina = countLoot(found.filter { (content.items.getValue(it.item).use?.stamina ?: 0) > 0 }),
        foundWithNoUse = countLoot(found.filter { !content.worksInARaid(it.item) }),
    )

    private fun countLoot(items: List<ItemStack>): Int =
        items.filter { ItemTag.KEY !in content.items.getValue(it.item).tags }.sumOf { it.count }

    companion object {
        const val MOST_ACTIONS = 2_000
    }
}
