package dev.whatsleft.content

import dev.whatsleft.model.BookId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Plight
import dev.whatsleft.model.RecipeId
import dev.whatsleft.model.Stats
import kotlinx.serialization.SerialName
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
    val meetings: MeetingRules,
    val company: CompanyRules,
    val falls: FallRules,
    val noise: NoiseRules,
    val actions: ActionRules,
    val survivor: SurvivorRules,
    val stats: StatRules,
    val energyCosts: EnergyCosts,
    val supplies: SupplyRules,
    val pack: PackRules,
    val bite: BiteRules,
    val horde: HordeRules,
    val fight: FightRules,
)

/** A name that somebody can have. The face goes with it. */
@Serializable
data class Name(val name: String, val looks: Looks, val manner: Manner? = null)

/** What shows who somebody is while they are with you: they run from two of the dead that are nearer than [alarmedAt], and go no farther ahead of you than [goesAhead], in points. */
@Serializable
data class Manner(val alarmedAt: Int, val goesAhead: Int)

/**
 * Those who are with you. With [hurtAt] health or less they only stay close to you. When it gets too much they run for [afraidTurns], and they come back
 * with [bringsBack] things. Whoever is down needs somebody beside them for [helpTurns] and stands up with [helpedHealth]. When you leave, everybody comes
 * along who is nearer to the door than [comesFrom] points. Most people have the same [manner].
 */
@Serializable
data class CompanyRules(val hurtAt: Int, val afraidTurns: Int, val bringsBack: Int, val helpTurns: Int, val helpedHealth: Int, val comesFrom: Int, val manner: Manner)

/**
 * Whoever falls in a building isn't dead yet. They get through so many falls that [survives] says, and are wounded for so many [nights] after
 * each. Once those are over it counts from the start again. With 0 every fall is a death. The player can choose something else out of [choices].
 */
@Serializable
data class FallRules(val survives: Int, val nights: Int, val choices: List<FallChoice>)

@Serializable
data class FallChoice(val name: String, val line: String, val survives: Int)

@Serializable
enum class Looks {
    @SerialName("woman") WOMAN,
    @SerialName("man") MAN,
}

/** In [percent] of the buildings there is somebody alive, with one of these [names]. */
@Serializable
data class MeetingRules(
    val percent: Int,
    /** How often they are in a room next to the first one, when there is one without any of the dead. */
    val nearPercent: Int,
    val names: List<Name>,
    val plights: Map<Plight, PlightRules>,
)

/** How somebody in this plight is when they are found, and what they could say. */
@Serializable
data class PlightRules(val health: Int, val energy: Int, val pack: List<ItemCount>, val inHand: ItemTypeId, val lines: List<String>)

/**
 * The only clock. An hour has this many [turns], counted from the door of the building. Each time it strikes it costs [energy].
 */
@Serializable
data class HourRules(val turns: Int, val energy: Int)

/**
 * A day has this many hours of [light], and the [road] to a place takes some of them, each way. In the morning there are [places] to
 * choose from, out of [ofEachType] of every kind of building, of which one is risky. One that was searched doesn't come back for [searchedFor] days.
 */
@Serializable
data class DayRules(val light: Int, val road: Int, val places: Int, val ofEachType: Int, val searchedFor: Int)

/** What makes later days harder. One more of the dead is in every building after [moreDeadEvery] days, up to [mostMoreDead]. */
@Serializable
data class DangerRules(val moreDeadEvery: Int, val mostMoreDead: Int, val groups: GroupRules, val strangers: StrangerRules, val risky: RiskyRules) {
    /** The dead inside on this [day], besides the usual ones for the type. */
    fun moreDead(day: Int, isRisky: Boolean): Int =
        ((day - 1) / moreDeadEvery).coerceAtMost(mostMoreDead) + if (isRisky) risky.moreDead else 0
}

/**
 * How the dead stand around. So many percent of the rooms that hold the prize or something of these [tags] have a group of [size]. In [firstPercent] of the
 * buildings there are some in the first room, and never more than [mostInFirst]. Of those who are up, [runnerPercent] are fast.
 */
@Serializable
data class GroupRules(val percent: Int, val size: Span, val tags: List<ItemTag>, val firstPercent: Int, val mostInFirst: Int, val runnerPercent: Int)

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
    val names: List<Name>,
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

/** Noise falls by [falls] on every turn in which nobody makes any, and by [fallsLyingLow] while you lie low. At [wakeSleepers] it wakes, and at [draws] it draws. */
@Serializable
data class NoiseRules(val max: Int, val falls: Int, val fallsLyingLow: Int, val wakeSleepers: WakeSleepers, val draws: Draws)

@Serializable
data class WakeSleepers(val at: Int, val withinRooms: Int)

/** At [at] a group of [size] is on its way to where that noise was. It comes in where nobody of you is within [awaySteps]. The noise drops to [dropsTo], so it never draws anybody twice. */
@Serializable
data class Draws(val at: Int, val dropsTo: Int, val arrivesInTurns: Int, val size: Int, val awaySteps: Int)

@Serializable
data class ActionRules(
    val searchCarefully: SearchCost,
    val searchFast: SearchCost,
    val openPrize: ActionCost,
    val unlockDoor: ActionCost,
    /** Without the key, and with something to pick it. */
    val pickLock: ActionCost,
    val forceDoor: ActionCost,
    val breakWindow: ActionCost,
    val shove: ActionCost,
    val leave: ActionCost,
    val wear: ActionCost,
    val takeOff: ActionCost,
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
data class EnergyCosts(val forceDoor: Int)

@Serializable
data class SupplyRules(val foodPerDawn: Int, val waterPerDawn: Int, val missingCutsMaxEnergyBy: Int)

/** An item takes one slot unless it is heavy. */
@Serializable
data class PackRules(val slots: Int, val heavyItemSlots: Int)

/** The survivor turns when the clock reaches [steps]. */
@Serializable
data class BiteRules(val steps: Int, val stepsPerDawn: Int, val medicineTurnsBack: Int)

/** What an attack is like. [chance] is a percentage. */
@Serializable
data class AttackRules(
    val noise: Int,
    val chance: Int,
    /** The health it takes, always the same. */
    val hits: Int,
    /** What each strike takes, hit or miss. One who is too tired strikes with bare hands. */
    val energy: Int = 0,
)

/**
 * How everybody moves and fights. All ways are in points, of which four are a step. Within one turn a person walks up to [walk] points and does one
 * thing. With one of the dead on them it is the first of [held], with two the second, and with more than there are numbers they get nowhere.
 * One of the dead that can't see it coming takes at least [hitsOpen], with no more than [quietNoise].
 * A shove sends it [shoves] points back, and whoever is knocked down gets up with the last of [downTurns]. To be on guard takes [guardEnergy].
 * Each point of noise carries [hearsPoints] far to one of the dead that stands around.
 */
@Serializable
data class FightRules(
    val walk: Int,
    val held: List<Int>,
    val hitsOpen: Int,
    val quietNoise: Int,
    val shoveChance: Int,
    val shoves: Int,
    val downTurns: Int,
    val guardEnergy: Int,
    val hearsPoints: Int,
    val senses: SenseRules,
    /** How far anything can be thrown. */
    val throwSteps: Int,
    /** How loud it is to call the dead over. */
    val callNoise: Int,
    /** With bare hands. */
    val strikeUnarmed: AttackRules,
    /** The blows that a door takes when somebody shut it. */
    val shutDoorHolds: Int,
    /** So many of the dead have to go down by one kind of weapon before somebody knows its technique. */
    val learnsAfter: Int,
    val topple: ToppleRules,
    val kinds: Map<EnemyKind, DeadRules>,
)

/**
 * What the dead notice, in points. One that stands around sees somebody in front of it from as far as [sees], and anybody who comes closer than [feels].
 * Whoever lies low is only seen from [hidden]. One that is after somebody sees them from as far as [hunts], and gives up after so many turns ([forgets]) without that. It takes along whoever stands
 * no farther away from it than [alerts].
 */
@Serializable
data class SenseRules(val sees: Int, val feels: Int, val hidden: Int, val hunts: Int, val forgets: Int, val alerts: Int)

/** In its turn it walks so many [points], or its [bite] lands for that much. Nobody shoves a [isHeavy] one. [blocks] comes off every hit it gets. */
@Serializable
data class DeadRules(
    val health: Int,
    val points: Int,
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

/** Percentages of a block's level are rounded down. */
@Serializable
data class HordeRules(
    val maxLevel: Int,
    val movesPercent: Int,
    val entersPerDawn: Int,
    val threatsPercentOfLevel: Int,
    val cityLostAtAverage: Int,
)
