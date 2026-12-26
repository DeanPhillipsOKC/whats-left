package dev.whatsleft.content

import kotlinx.serialization.Serializable

/** The numbers from "Core rules" in docs/architecture.md, as loaded from rules.json. */
@Serializable
data class Rules(
    val time: TimeRules,
    val noise: NoiseRules,
    val actions: ActionRules,
    val survivor: SurvivorRules,
    val staminaCosts: StaminaCosts,
    val supplies: SupplyRules,
    val pack: PackRules,
    val bite: BiteRules,
    val enemies: EnemyRules,
    val horde: HordeRules,
)

@Serializable
data class TimeRules(val minutesPerTurn: Int, val daylightTurns: Int, val crossBlockTurns: Int)

/** Noise falls by [fallsBy] once every [fallsEveryTurns] turns. */
@Serializable
data class NoiseRules(
    val max: Int,
    val fallsBy: Int,
    val fallsEveryTurns: Int,
    val wakeSleepers: WakeSleepers,
    val drawGroup: DrawGroup,
    val swarm: Swarm,
)

@Serializable
data class WakeSleepers(val at: Int, val withinRooms: Int)

/** A group reaches the nearest entrance. */
@Serializable
data class DrawGroup(val at: Int, val arrivesInTurns: Int)

/** Every exit is contested, and the building stays swarmed. */
@Serializable
data class Swarm(val at: Int, val arrivesInTurns: Int, val lastsDays: Int)

@Serializable
data class ActionRules(
    val sneak: ActionCost,
    val walk: ActionCost,
    val searchCarefully: SearchCost,
    val searchFast: SearchCost,
    val strike: ActionCost,
    val unlockDoor: ActionCost,
    val forceDoor: ActionCost,
    val breakWindow: ActionCost,
    val shoot: ActionCost,
    val leave: ActionCost,
)

@Serializable
data class ActionCost(val turns: Int, val noise: Int)

/** Each item in the room is found with a chance of [findsPercent]. */
@Serializable
data class SearchCost(val turns: Int, val noise: Int, val findsPercent: Int)

@Serializable
data class SurvivorRules(val health: Int, val stamina: Int, val traits: Int)

@Serializable
data class StaminaCosts(val shove: Int, val sprint: Int, val forceDoor: Int)

@Serializable
data class SupplyRules(val foodPerDawn: Int, val waterPerDawn: Int, val missingCutsMaxStaminaBy: Int)

/** An item takes one slot unless it is heavy. */
@Serializable
data class PackRules(val slots: Int, val heavyItemSlots: Int)

/** The survivor turns when the clock reaches [steps]. */
@Serializable
data class BiteRules(val steps: Int, val stepsPerDawn: Int, val medicineTurnsBack: Int)

@Serializable
data class EnemyRules(
    val shambler: WalkerRules,
    /** Lies still until `noise.wakeSleepers` or a search of its room wakes it. */
    val sleeper: WalkerRules,
    val runner: RunnerRules,
    val former: FormerRules,
)

@Serializable
data class WalkerRules(val health: Int, val hit: Int, val turnsPerMove: Int)

@Serializable
data class RunnerRules(val health: Int, val hit: Int, val turnsPerMove: Int, val appearsAtNoise: Int)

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
