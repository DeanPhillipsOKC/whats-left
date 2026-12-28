package dev.whatsleft.content

import dev.whatsleft.model.BookId
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RecipeId
import dev.whatsleft.model.Stats
import dev.whatsleft.model.Way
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

/** What is in the [stash] on the first day, and what can be done at home. */
@Serializable
data class HomeRules(
    val stash: List<ItemCount>,
    val sleep: SleepRules,
    val nap: Nap,
    val books: List<Book>,
    val garden: Garden,
    val stove: Stove,
    val scrap: Scrap,
    val bench: HomeBench,
    val fence: Fence,
    val noise: HomeNoise,
    val intruders: IntruderRules,
    /** Something for the home can be the prize of a building. The first that comes true is, and nothing is found twice. */
    val finds: List<Find>,
    val herd: HerdRules,
    /** Who lives here, one after the other. The first is always the same. */
    val names: List<String>,
)

/**
 * The herd comes [every] so many days. It brings [dead], and 1 more for every [perNoise] noise at home, and [perHerd] more for
 * each herd that was here before. The night has [turns]. After a death the next one is [awayAfterDeath] days away at least.
 */
@Serializable
data class HerdRules(
    val every: Int, val dead: Int, val perNoise: Int, val perHerd: Int, val turns: Int, val awayAfterDeath: Int,
    val nail: Mending, val boards: Mending,
    /** It clears a side. */
    val tank: ItemTypeId,
    val lure: FenceLure,
    /** One of them has something from this list, which nobody can find anywhere else. */
    val leaves: List<ItemTypeId>,
)

/** One [item] puts so many [boards] on one side. */
@Serializable
data class Mending(val item: ItemTypeId, val boards: Int, val energy: Int)

/** Made from the same as the one in a [recipe] for a raid. It keeps a side busy for so many [turns]. */
@Serializable
data class FenceLure(val recipe: RecipeId, val turns: Int)

/** Work at home takes [hours] of light and some [scrap], and is heard as [noise]. */
@Serializable
data class Job(val hours: Int, val noise: Int = 0, val scrap: Int = 0)

/** The same work, slow and silent or fast and heard. */
@Serializable
data class Ways(val quiet: Job, val loud: Job) {
    fun by(way: Way): Job = if (way == Way.QUIET) quiet else loud
}

/** What everything is built from. In [percent] of the rooms behind the entry of a building there is some. */
@Serializable
data class Scrap(val item: ItemTypeId, val percent: Int)

/** It is an [item] like everything else for the home. At most [mostTimes] it can [improve] the same weapon. */
@Serializable
data class HomeBench(val item: ItemTypeId, val build: Ways, val improve: Ways, val mostTimes: Int, val makes: List<MadeAtHome>)

@Serializable
data class MadeAtHome(val item: ItemTypeId, val work: Ways)

@Serializable
data class Nap(val health: Int, val job: Job)

/** Read after so many [sittings]. Then sleep heals [sleep] more, and each board counts [boards] more, for as long as the reader lives. */
@Serializable
data class Book(val id: BookId, val name: String, val job: Job, val sittings: Int, val sleep: Int = 0, val boards: Int = 0)

/** It grows by [perNight], and by more when somebody works in it. Once it is [ready] it [gives] a harvest and starts over at 0. */
@Serializable
data class Garden(val start: Int, val perNight: Int, val ready: Int, val gives: ItemCount, val harvest: Job, val tend: Tending, val pump: Tending)

@Serializable
data class Tending(val growth: Int, val job: Job)

/** A hot meal gives back [energy] more than a cold one, and [health]. The noise is that of the fire, until something better was found. */
@Serializable
data class Stove(val energy: Int, val health: Int, val job: Job)

/** Each of the four sides has [boards] at first, and [most] at most. Work on it [adds] some to every side at once. The [drill] makes the quiet way quicker. */
@Serializable
data class Fence(val boards: Int, val most: Int, val adds: Int, val work: Ways, val drill: Drill)

@Serializable
data class Drill(val item: ItemTypeId, val job: Job)

/** It falls by [fallsPerNight]. Coming home adds [afterLoudRaid] when the raid was as loud as [loudFrom], and [afterDark] when the light was gone. */
@Serializable
data class HomeNoise(val max: Int, val fallsPerNight: Int, val loudFrom: Int, val afterLoudRaid: Int, val afterDark: Int, val visits: List<Visit>)

/** So many of the [dead] come at night once the noise is [from]. */
@Serializable
data class Visit(val from: Int, val dead: Int)

/** The dead who are at home, whether at the fence or behind it. Each hurts for [hurts] every turn, and catching their breath gives the survivor [breath] energy. */
@Serializable
data class IntruderRules(val health: Int, val hurts: Int, val strikeEnergy: Int, val breath: Int)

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
    /** What each strike takes, hit or miss. One who is too tired strikes with bare hands. */
    val energy: Int = 0,
)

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
