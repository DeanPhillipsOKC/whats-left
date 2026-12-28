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
import dev.whatsleft.model.Toll
import dev.whatsleft.worldgen.RaidGenerator

enum class Ending {
    /** Killed by the dead. */
    DIED,

    /** Still alive on the last day that is played. */
    ALIVE,

    /** The run was still going, but nothing was legal. Always a bug in the rules. */
    STUCK,

    /** Cut off after [Simulator.MOST_ACTIONS]. Always a bug in the bot or the rules. */
    NEVER_ENDED,
}

/** What happened in one building of a run. */
data class RaidResult(
    val building: BuildingTypeId,
    /** Whether it was the risky one of the three to choose from. */
    val risky: Boolean,
    val died: Boolean,
    val turns: Int,
    val peakNoise: Int,
    /** Items picked up, not counting keys. */
    val found: Int,
    /** Those of [found] that give back energy. */
    val foundForEnergy: Int,
    /** Those of [found] that do nothing in a raid yet. */
    val foundWithNoUse: Int,
    val energySpent: Int,
    /** During the raid and on the way to it. */
    val energyRestored: Int,
    /** At some moment in it there was no energy left. */
    val ranDry: Boolean,
)

data class RunResult(
    val seed: Long,
    val ending: Ending,
    /** One for each building entered, in order. */
    val raids: List<RaidResult>,
    /** The day of the death, or the last one. */
    val days: Int,
    /** The last health went to the clock, and not to one of the dead. */
    val starved: Boolean,
    /** Health that paid for missing energy. */
    val bled: Int,
    /** Names of the recipes that could be made at some moment, whether or not they were. */
    val couldMake: Set<String>,
    val damageTaken: Int,
    /** What armor took off the hits. */
    val damageBlocked: Int,
    val woreArmor: Boolean,
    /** Herds that were held off until dawn. Leaving by the back door is not one of them. */
    val herdsHeld: Int = 0,
    /** Of the dead that came to the fence on other nights. */
    val visitors: Int = 0,
    /** Somebody lived here when a herd came. */
    val herdsMet: Int = 0,
)

class Simulator(private val content: GameContent) {
    private val engine = Engine(content, RaidGenerator(content))
    private val generator = RaidGenerator(content)

    /** One run for each seed. */
    fun play(style: Style, seeds: LongRange, usesFeatures: Boolean = true, days: Int = MOST_DAYS, goesOut: Boolean = true): List<RunResult> = seeds.map { play(it, Bot(style, content, usesFeatures, goesOut), days) }

    /** One life, from the first morning to the death or the end of the last of [days]. With [strangers] it goes on until the home is lost. */
    fun play(seed: Long, player: Player, days: Int = MOST_DAYS, strangers: Boolean = false): RunResult {
        val random = RandomStreams.fromSeed(seed)
        var state = generator.startHome(seed)
        val raids = mutableListOf<RaidResult>()
        var peakNoise = 0
        var spent = 0
        var restored = 0
        var dry = false
        val found = mutableListOf<ItemStack>()
        fun finishRaid() {
            raids += resultOf(state, peakNoise, found, spent, restored, dry)
            peakNoise = 0
            spent = 0
            restored = 0
            dry = false
            found.clear()
        }
        val couldMake = mutableSetOf<String>()
        var damage = 0
        var blocked = 0
        var woreArmor = false
        var actions = 0
        var held = 0
        var met = 0
        var visitors = 0
        var starved = false
        var bled = 0
        var ending: Ending? = null
        while (ending == null) {
            val view = View(state, engine)
            couldMake += view.legal.filterIsInstance<GameAction.Craft>().map { content.recipes.getValue(it.recipe).name }
            ending = when {
                state.isOver && (!strangers || view.legal.isEmpty()) -> Ending.DIED
                state.home.day > days -> Ending.ALIVE
                view.legal.isEmpty() -> Ending.STUCK
                actions == MOST_ACTIONS -> Ending.NEVER_ENDED
                else -> null
            }
            if (ending == null) {
                val action = player.choose(view)
                val step = engine.reduce(state, action, random)
                val paid = step.events.filterIsInstance<GameEvent.EnergySpent>()
                spent += paid.sumOf { it.energy }
                bled += paid.sumOf { it.health }
                starved = step.events.lastOrNull() is GameEvent.SurvivorDied && step.events.getOrNull(step.events.size - 2).let { it is GameEvent.EnergySpent && it.toll == Toll.CLOCK }
                restored += step.events.sumOf { (it as? GameEvent.SurvivorRestored)?.energy ?: 0 }
                for (hit in step.events.filterIsInstance<GameEvent.SurvivorHurt>()) {
                    damage += hit.damage
                    blocked += hit.blocked
                }
                held += step.events.count { it is GameEvent.HerdLeft }
                met += step.events.count { it is GameEvent.HerdCame }
                visitors += step.events.sumOf { (it as? GameEvent.NightVisit)?.run { boards + gotIn } ?: 0 }
                val wasInside = !state.isAtHome && !state.isOver
                state = step.state
                val isInside = !state.isAtHome
                dry = dry || state.survivor.energy == 0 && isInside
                woreArmor = woreArmor || engine.armor(state) > 0
                actions++
                if (isInside || wasInside) peakNoise = maxOf(peakNoise, state.raid.noise)
                found += step.events.filterIsInstance<GameEvent.ItemFound>().map { it.found }
                // What was eaten at home before it counts for the next building.
                if (wasInside && (!isInside || state.isOver)) finishRaid()
            }
        }
        return RunResult(seed, ending, raids, minOf(state.home.day, days), starved, bled, couldMake, damage, blocked, woreArmor, held, visitors, met)
    }

    private fun resultOf(state: GameState, peakNoise: Int, found: List<ItemStack>, spent: Int, restored: Int, dry: Boolean) = RaidResult(
        state.raid.building.type,
        risky = state.raid.risky,
        died = state.raid.status == RaidStatus.DIED,
        turns = state.turn - state.raid.startedAt,
        peakNoise,
        countLoot(found),
        foundForEnergy = countLoot(found.filter { (content.items.getValue(it.item).use?.energy ?: 0) > 0 }),
        foundWithNoUse = countLoot(found.filter { !content.worksInARaid(it.item) }),
        energySpent = spent,
        energyRestored = restored,
        ranDry = dry,
    )

    private fun countLoot(items: List<ItemStack>): Int =
        items.filter { ItemTag.KEY !in content.items.getValue(it.item).tags }.sumOf { it.count }

    companion object {
        const val MOST_ACTIONS = 100_000

        /** Nobody should live this long. */
        const val MOST_DAYS = 60
    }
}
