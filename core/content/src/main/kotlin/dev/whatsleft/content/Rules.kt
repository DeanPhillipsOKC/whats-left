package dev.whatsleft.content

import dev.whatsleft.model.BookId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RecipeId
import dev.whatsleft.model.Stats
import kotlinx.serialization.Serializable

/** The numbers from "Core rules" in docs/architecture.md, as loaded from rules.json. */
@Serializable
data class Rules(
    val hour: HourRules,
    val day: DayRules,
    val danger: DangerRules,
    val home: HomeRules,
    /** A prize teaches one of so many skills. */
    val lessonsOffered: Int,
    val noise: NoiseRules,
    val actions: ActionRules,
    val survivor: SurvivorRules,
    val stats: StatRules,
    val energyCosts: EnergyCosts,
    val supplies: SupplyRules,
    val pack: PackRules,
    val bite: BiteRules,
    val combat: CombatRules,
    val enemies: EnemyRules,
    val horde: HordeRules,
    val fight: FightRules,
)

/**
 * The only clock. An hour has this many [turns], counted from the door of the building. Each time it strikes it costs
 * [energy], and from hour [deadFrom] on, [dead] of them walk in. The survivor notices them [noticedTurnsAhead] turns before.
 * Whoever lies low until then is not found, as long as the noise is less than [hidesUnder] by that time.
 */
@Serializable
data class HourRules(val turns: Int, val energy: Int, val deadFrom: Int, val dead: Int, val noticedTurnsAhead: Int, val hidesUnder: Int)

/**
 * A day has this many hours of [light], and the [road] to a place takes some of them, each way. In the morning there are [places] to
 * choose from, out of [ofEachType] of every kind of building, of which one is risky. One that was searched doesn't come back for [searchedFor] days.
 * After dark, [deadAfterDark] walk in with each hour.
 */
@Serializable
data class DayRules(val light: Int, val road: Int, val places: Int, val ofEachType: Int, val searchedFor: Int, val deadAfterDark: Int)

/** What makes later days harder. One more of the dead is in every building after [moreDeadEvery] days, up to [mostMoreDead]. */
@Serializable
data class DangerRules(val moreDeadEvery: Int, val mostMoreDead: Int, val strangers: StrangerRules, val risky: RiskyRules) {
    /** The dead inside on this [day], besides the usual ones for the type. */
    fun moreDead(day: Int, isRisky: Boolean): Int =
        ((day - 1) / moreDeadEvery).coerceAtMost(mostMoreDead) + if (isRisky) risky.moreDead else 0
}

/**
 * From day [fromDay] on, one of the dead in a building is of a new kind, and one more after every [moreEvery]
 * days. Each day has one new kind only. The first four show all of them once.
 */
@Serializable
data class StrangerRules(val fromDay: Int, val moreEvery: Int) {
    fun count(day: Int): Int = if (day < fromDay) 0 else 1 + (day - fromDay) / moreEvery
}

/** One of the places to choose from has [moreDead] inside, and [moreFinds] in each room that holds anything. */
@Serializable
data class RiskyRules(val moreDead: Int, val moreFinds: Int)

/** What is in the [stash] on the first day, and the numbers of the home. What can be done there is in [Job]. */
@Serializable
data class HomeRules(
    val stash: List<ItemCount>,
    val sleep: SleepRules,
    val books: List<Book>,
    val garden: Garden,
    val scrap: Scrap,
    val bench: HomeBench,
    val fence: Fence,
    val noise: HomeNoise,
    /** What the dead cost where no boards are left. */
    val openSide: OpenSide,
    /** Something for the home can be the prize of a building. The first that comes true is, and nothing is found twice. */
    val finds: List<Find>,
    /** Who lives here, one after the other. The first is always the same. */
    val names: List<String>,
)

/** What everything is built from. In [percent] of the rooms behind the entry of a building there is some. */
@Serializable
data class Scrap(val item: ItemTypeId, val percent: Int)

/** It is an [item] like everything else for the home. The same weapon can be improved on it [mostTimes] at most. */
@Serializable
data class HomeBench(val item: ItemTypeId, val mostTimes: Int)

/** Read after so many [sittings]. Then sleep heals [sleep] more, and each board counts [boards] more, for as long as the reader lives. */
@Serializable
data class Book(val id: BookId, val name: String, val sittings: Int, val sleep: Int = 0, val boards: Int = 0)

/** It grows by [perNight], and by more when somebody works in it. Once it is [ready] it can be harvested, and starts over at 0. */
@Serializable
data class Garden(val start: Int, val perNight: Int, val ready: Int)

/** Each of the four sides has [boards] at first, and [most] at most. */
@Serializable
data class Fence(val boards: Int, val most: Int)

/** It falls by [fallsPerNight]. Coming home adds [afterLoudRaid] when the raid was as loud as [loudFrom], and [afterDark] when the light was gone. */
@Serializable
data class HomeNoise(val max: Int, val fallsPerNight: Int, val loudFrom: Int, val afterLoudRaid: Int, val afterDark: Int, val visits: List<Visit>)

/** So many of the [dead] come at night once the noise is [from]. */
@Serializable
data class Visit(val from: Int, val dead: Int)

/** A side without boards costs so much [growth] of the garden each night that somebody comes there, or so many [items] from the stash when nothing grows. */
@Serializable
data class OpenSide(val growth: Int, val items: Int)

/** In [percent] of the buildings, and either only in risky ones or only in the others. */
@Serializable
data class Find(val item: ItemTypeId, val percent: Int, val risky: Boolean)

/** A night gives back [health] and takes [energy]. */
@Serializable
data class SleepRules(val health: Int, val energy: Int)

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
    val openDoor: ActionCost,
    val takeDownBoards: ActionCost,
)

@Serializable
data class ActionCost(val turns: Int, val noise: Int)

/** Each item in the room is found with a chance of [findsPercent]. */
@Serializable
data class SearchCost(val turns: Int, val noise: Int, val findsPercent: Int)

@Serializable
data class SurvivorRules(val health: Int, val energy: Int, val traits: Int, val stats: Stats)

/**
 * What each point of a stat above `survivor.stats` changes. A point below does the opposite.
 * Every other number in the content is for a survivor with exactly those starting stats.
 */
@Serializable
data class StatRules(val damagePerStrength: Int, val chancePerAim: Int, val quieterPercentPerStealth: Int)

@Serializable
data class EnergyCosts(val shove: Int, val sureStrike: Int, val sprintPast: Int, val forceDoor: Int)

@Serializable
data class SupplyRules(val foodPerDawn: Int, val waterPerDawn: Int, val missingCutsMaxEnergyBy: Int)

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
    /** The health it takes, always the same, where there are places. */
    val hits: Int,
    /** What each strike takes, hit or miss. One who is too tired strikes with bare hands. */
    val energy: Int = 0,
)

/**
 * A fight with places. Everybody has so many [actions] a turn, and one of them takes a person [walkSteps] or [sneakSteps] far.
 * One of the dead that can't see it coming takes at least [hitsOpen]. To be on guard takes [guardEnergy].
 * A turn in which somebody walks makes [walkNoise], and each point of noise carries [hearsSteps] far to one of the dead that stands around.
 */
@Serializable
data class FightRules(
    val actions: Int,
    val walkSteps: Int,
    val sneakSteps: Int,
    val hitsOpen: Int,
    val shoveChance: Int,
    val guardEnergy: Int,
    val walkNoise: Int,
    val hearsSteps: Int,
    val topple: ToppleRules,
    val kinds: Map<EnemyKind, DeadRules>,
)

/** In its turn it walks so many [steps], or its [bite] lands for that much. Nobody shoves a [isHeavy] one. [blocks] comes off every hit it gets. */
@Serializable
data class DeadRules(
    val health: Int,
    val steps: Int,
    val bite: Int,
    val blocks: Int = 0,
    val isHeavy: Boolean = false,
    /** The noise it makes on every turn that it sees somebody. */
    val screams: Int = 0,
    /** The damage to everybody within reach when a strike kills it. */
    val bursts: Int = 0,
)

/** Something tall that is pulled over lands up to [reach] points in front of its place. */
@Serializable
data class ToppleRules(val damage: Int, val noise: Int, val reach: Int)

/** The enemy recovers after [staggersTurns], which include the turns the shove itself takes. A door shut behind it holds [doorHoldsBlows]. */
@Serializable
data class ShoveRules(val chance: Int, val staggersTurns: Int, val doorHoldsBlows: Int)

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

/** Percentages of a block's level are rounded down. */
@Serializable
data class HordeRules(
    val maxLevel: Int,
    val movesPercent: Int,
    val entersPerDawn: Int,
    val threatsPercentOfLevel: Int,
    val cityLostAtAverage: Int,
)
