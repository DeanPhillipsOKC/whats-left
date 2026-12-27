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
    /** Killed by the dead. */
    DIED,

    /** Got out of a building, and had nothing to eat on the way to the next. */
    STARVED,

    /** The run was still going, but nothing was legal. Always a bug in the rules. */
    STUCK,

    /** Cut off after [Simulator.MOST_ACTIONS]. Always a bug in the bot or the rules. */
    NEVER_ENDED,
}

/** What happened in one building of a run. */
data class RaidResult(
    val building: BuildingTypeId,
    /** Whether it was the risky one of the two to choose from. */
    val risky: Boolean,
    val died: Boolean,
    val turns: Int,
    val peakNoise: Int,
    /** Items picked up, not counting keys. */
    val found: Int,
    /** Those of [found] that give back stamina. */
    val foundForStamina: Int,
    /** Those of [found] that do nothing in a raid yet. */
    val foundWithNoUse: Int,
    val staminaSpent: Int,
    /** During the raid and by the meal after it. */
    val staminaRestored: Int,
)

data class RunResult(
    val seed: Long,
    val ending: Ending,
    /** One for each building entered, in order. */
    val raids: List<RaidResult>,
    /** The buildings that counted. */
    val score: Int,
    /** How many buildings the survivor went on from without a meal, whether or not that killed. */
    val wentHungry: Int,
    /** Names of the recipes that could be made at some moment, whether or not they were. */
    val couldMake: Set<String>,
    val damageTaken: Int,
    /** What armor took off the hits. */
    val damageBlocked: Int,
    val woreArmor: Boolean,
)

class Simulator(private val content: GameContent) {
    private val engine = Engine(content, RaidGenerator(content))
    private val generator = RaidGenerator(content)

    /** One run for each seed. */
    fun play(style: Style, seeds: LongRange): List<RunResult> = seeds.map { play(it, Bot(style, content)) }

    fun play(seed: Long, player: Player): RunResult {
        val start = generator.startRun(seed)
        val random = RandomStreams(start.random)
        var state = start.state
        val raids = mutableListOf<RaidResult>()
        var peakNoise = 0
        var spent = 0
        var restored = 0
        val found = mutableListOf<ItemStack>()
        fun finishRaid() {
            raids += resultOf(state, peakNoise, found, spent, restored)
            peakNoise = 0
            spent = 0
            restored = 0
            found.clear()
        }
        val couldMake = mutableSetOf<String>()
        var damage = 0
        var blocked = 0
        var woreArmor = false
        var actions = 0
        var wentHungry = 0
        var ending: Ending? = null
        while (ending == null) {
            val view = View(state, engine)
            couldMake += view.legal.filterIsInstance<GameAction.Craft>().map { content.recipes.getValue(it.recipe).name }
            ending = when {
                state.raid.status == RaidStatus.DIED -> Ending.DIED
                state.raid.status == RaidStatus.STARVED -> Ending.STARVED
                view.legal.isEmpty() -> Ending.STUCK
                actions == MOST_ACTIONS -> Ending.NEVER_ENDED
                else -> null
            }
            if (ending == null) {
                val action = player.choose(view)
                val step = engine.reduce(state, action, random)
                spent += engine.staminaCost(state, action)
                restored += step.events.sumOf { (it as? GameEvent.SurvivorRestored)?.stamina ?: 0 }
                if (step.events.any { it is GameEvent.BuildingEntered }) finishRaid()
                wentHungry += step.events.count { it is GameEvent.SurvivorWentHungry }
                for (hit in step.events.filterIsInstance<GameEvent.SurvivorHurt>()) {
                    damage += hit.damage
                    blocked += hit.blocked
                }
                state = step.state
                woreArmor = woreArmor || engine.armor(state) > 0
                actions++
                peakNoise = maxOf(peakNoise, state.raid.noise)
                found += step.events.filterIsInstance<GameEvent.ItemFound>().map { it.found }
            }
        }
        finishRaid()
        return RunResult(seed, ending, raids, state.run.score, wentHungry, couldMake, damage, blocked, woreArmor)
    }

    private fun resultOf(state: GameState, peakNoise: Int, found: List<ItemStack>, spent: Int, restored: Int) = RaidResult(
        state.raid.building.type,
        risky = state.raid.risky,
        died = state.raid.status == RaidStatus.DIED,
        turns = state.turn - state.raid.startedAt,
        peakNoise,
        countLoot(found),
        foundForStamina = countLoot(found.filter { (content.items.getValue(it.item).use?.stamina ?: 0) > 0 }),
        foundWithNoUse = countLoot(found.filter { !content.worksInARaid(it.item) }),
        staminaSpent = spent,
        staminaRestored = restored,
    )

    private fun countLoot(items: List<ItemStack>): Int =
        items.filter { ItemTag.KEY !in content.items.getValue(it.item).tags }.sumOf { it.count }

    companion object {
        const val MOST_ACTIONS = 10_000
    }
}
