package dev.whatsleft.content

import dev.whatsleft.model.Stats
import kotlinx.serialization.Serializable

/** The numbers from "Core rules" in docs/architecture.md, as loaded from rules.json. */
@Serializable
data class Rules(
    val time: TimeRules,
    val run: RunRules,
    val noise: NoiseRules,
    val wanderers: WandererRules,
    val actions: ActionRules,
    val survivor: SurvivorRules,
    val stats: StatRules,
    val staminaCosts: StaminaCosts,
    val supplies: SupplyRules,
    val pack: PackRules,
    val bite: BiteRules,
    val combat: CombatRules,
    val enemies: EnemyRules,
    val horde: HordeRules,
)

@Serializable
data class TimeRules(val minutesPerTurn: Int, val daylightTurns: Int, val crossBlockTurns: Int)

/**
 * A building counts for the score once [roomsToCount] of its rooms were searched and the survivor got out alive.
 *
 * What makes later buildings of a run harder, and the way from one to the next. One more of the dead is inside after
 * every [moreDeadEvery] buildings, up to [mostMoreDead]. A meal on the way gives back [mealHealth] and [mealStamina],
 * and going without costs [hungryDamage] health.
 *
 * A building that counted lets the survivor learn one of [lessonsOffered] skills.
 */
@Serializable
data class RunRules(
    val roomsToCount: Int,
    val lessonsOffered: Int,
    val moreDeadEvery: Int,
    val mostMoreDead: Int,
    val strangers: StrangerRules,
    val risky: RiskyRules,
    val mealHealth: Int,
    val mealStamina: Int,
    val hungryDamage: Int,
) {
    /** The dead inside building number [place] of the run, besides the usual ones for its type. */
    fun moreDead(place: Int, isRisky: Boolean): Int =
        ((place - 1) / moreDeadEvery).coerceAtMost(mostMoreDead) + if (isRisky) risky.moreDead else 0
}

/**
 * From building number [fromPlace] on, one of the dead in it is of a new kind, and one more after every [moreEvery]
 * buildings. Each building has one new kind only. The first four show all of them once.
 */
@Serializable
data class StrangerRules(val fromPlace: Int, val moreEvery: Int) {
    fun count(place: Int): Int = if (place < fromPlace) 0 else 1 + (place - fromPlace) / moreEvery
}

/** One of the two buildings to choose from has [moreDead] inside, and [moreFinds] in each room that holds anything. With its prize it counts [prizeCounts] times. */
@Serializable
data class RiskyRules(val moreDead: Int, val moreFinds: Int, val prizeCounts: Int)

/**
 * What staying costs, however quiet the survivor is. One of the dead comes in on [firstAtTurn] and then once every
 * [everyTurns], and the survivor notices each one [noticedTurnsAhead] turns before.
 */
@Serializable
data class WandererRules(val firstAtTurn: Int, val everyTurns: Int, val noticedTurnsAhead: Int)

/** Noise falls by [fallsBy] once every [fallsEveryTurns] turns, and by [fallsLyingLow] more on each turn that the survivor lies low. */
@Serializable
data class NoiseRules(
    val max: Int,
    val fallsBy: Int,
    val fallsEveryTurns: Int,
    val fallsLyingLow: Int,
    val wakeSleepers: WakeSleepers,
    val drawRunner: DrawRunner,
    val drawGroup: DrawGroup,
    val swarm: Swarm,
)

@Serializable
data class WakeSleepers(val at: Int, val withinRooms: Int)

/** One runner reaches the nearest entrance and comes in. */
@Serializable
data class DrawRunner(val at: Int, val arrivesInTurns: Int)

/** A group of [size] reaches the nearest entrance and comes in. */
@Serializable
data class DrawGroup(val at: Int, val arrivesInTurns: Int, val size: Int)

/**
 * [comeInPerExit] enter through every exit. The rest stay outside, and each exit
 * then counts as [holdEachExit] enemies in the way. The building stays swarmed.
 */
@Serializable
data class Swarm(
    val at: Int,
    val arrivesInTurns: Int,
    val comeInPerExit: Int,
    val holdEachExit: Int,
    val lastsDays: Int,
)

@Serializable
data class ActionRules(
    val sneak: ActionCost,
    val walk: ActionCost,
    val searchCarefully: SearchCost,
    val searchFast: SearchCost,
    val openPrize: ActionCost,
    val unlockDoor: ActionCost,
    /** Without the key, and with something to pick it. */
    val pickLock: ActionCost,
    val forceDoor: ActionCost,
    val breakWindow: ActionCost,
    val shove: ActionCost,
    val slipPast: ActionCost,
    val sprintPast: ActionCost,
    val leave: ActionCost,
    val hold: ActionCost,
    val wear: ActionCost,
    val takeOff: ActionCost,
    val drop: ActionCost,
    val take: ActionCost,
    val takeDownBoards: ActionCost,
    val lieLow: ActionCost,
)

@Serializable
data class ActionCost(val turns: Int, val noise: Int)

/** Each item in the room is found with a chance of [findsPercent]. */
@Serializable
data class SearchCost(val turns: Int, val noise: Int, val findsPercent: Int)

@Serializable
data class SurvivorRules(val health: Int, val stamina: Int, val traits: Int, val stats: Stats)

/**
 * What each point of a stat above `survivor.stats` changes. A point below does the opposite.
 * Every other number in the content is for a survivor with exactly those starting stats.
 */
@Serializable
data class StatRules(val damagePerStrength: Int, val chancePerAim: Int, val quieterPercentPerStealth: Int)

@Serializable
data class StaminaCosts(val shove: Int, val sprintPast: Int, val forceDoor: Int)

@Serializable
data class SupplyRules(val foodPerDawn: Int, val waterPerDawn: Int, val missingCutsMaxStaminaBy: Int)

/** An item takes one slot unless it is heavy. */
@Serializable
data class PackRules(val slots: Int, val heavyItemSlots: Int)

/** The survivor turns when the clock reaches [steps]. */
@Serializable
data class BiteRules(val steps: Int, val stepsPerDawn: Int, val medicineTurnsBack: Int)

/** What the survivor can do in a fight. Every chance is a percentage. */
@Serializable
data class CombatRules(
    val strikeUnarmed: AttackRules,
    val shove: ShoveRules,
    val slipPast: SlipPastRules,
    val ambush: AmbushRules,
)

/**
 * A strike at one that sleeps or is off guard does [moreDamage]. Sneaking into a room catches those awake in it off
 * guard with [chance], and each point of stealth adds [chancePerStealth].
 */
@Serializable
data class AmbushRules(val moreDamage: Int, val chance: Int, val chancePerStealth: Int)

@Serializable
data class AttackRules(
    val turns: Int,
    val noise: Int,
    val chance: Int,
    val damage: Span,
    /** What each strike takes, hit or miss. One who is too tired strikes with bare hands. */
    val stamina: Int = 0,
)

/** The enemy recovers after [staggersTurns], which include the turns the shove itself takes. */
@Serializable
data class ShoveRules(val chance: Int, val staggersTurns: Int)

/** [chance] is for one enemy in the way. Each further one takes off [lessPerExtraEnemy], down to [lowestChance]. */
@Serializable
data class SlipPastRules(val chance: Int, val lessPerExtraEnemy: Int, val lowestChance: Int)

@Serializable
data class EnemyRules(
    val shambler: WalkerRules,
    /** Lies still until `noise.wakeSleepers` or a search of its room wakes it. */
    val sleeper: WalkerRules,
    val runner: RunnerRules,
    val screamer: WalkerRules,
    val riotDead: WalkerRules,
    val bloater: WalkerRules,
    val crawler: WalkerRules,
    val former: FormerRules,
)

/** A move is walking one room or trying to land one hit, which works [chance] percent of the time. */
@Serializable
data class WalkerRules(
    val health: Int,
    val chance: Int,
    val hit: Span,
    val turnsPerMove: Int,
    /** What it takes off every hit it gets, down to nothing. */
    val blocks: Int = 0,
    /** The noise it makes on each turn that it is awake, steady and in the survivor's room. */
    val screams: Int = 0,
    /** The damage to a survivor who kills it with a strike. */
    val bursts: Int = 0,
)

/** While noise is [appearsAtNoise] or more, [percentOfArrivals] of the dead who come in are runners. */
@Serializable
data class RunnerRules(
    val health: Int,
    val chance: Int,
    val hit: Span,
    val turnsPerMove: Int,
    val appearsAtNoise: Int,
    val percentOfArrivals: Int,
)

/** The design does not give the Former a speed yet. It joins in milestone 3. */
@Serializable
data class FormerRules(val health: Int, val hit: Int)

/** Percentages of a block's level are rounded down. */
@Serializable
data class HordeRules(
    val maxLevel: Int,
    val movesPercent: Int,
    val entersPerDawn: Int,
    val threatsPercentOfLevel: Int,
    val cityLostAtAverage: Int,
)
