package dev.whatsleft.simulator

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.Engine
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.indoors.Interruption
import dev.whatsleft.engine.home.HomeEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Mood
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStreams
import dev.whatsleft.worldgen.RaidGenerator

internal val GameAction.title: String get() = this::class.simpleName!!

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

/** Who got out of a building. */
enum class Out(val title: String) {
    ALONE("Alone, out"),
    ALONE_DEAD("Alone, dead"),
    BOTH("Two, both out"),
    YOU("Two, only you"),
    NOBODY("Two, nobody"),
}

/** What the fights and the interruptions of one raid were like. */
data class Tally(
    val out: Out = Out.ALONE,
    /** The health of everybody that each thing took. */
    val hurt: Map<String, Int> = emptyMap(),
    /** How often each action was done. */
    val moves: Map<String, Int> = emptyMap(),
    /** How often each thing broke something off. */
    val stops: Map<Interruption, Int> = emptyMap(),
    /** Searches that went on after they were broken off. */
    val finished: Int = 0,
    /** Bites that weren't shown before the choice that let them happen. Always a bug in the rules. */
    val unseenBites: Int = 0,
    /** The turns on which a group that was drawn by noise came in. */
    val groups: List<Int> = emptyList(),
    /** Of the dead that were ever in view: how many there were, how many came after somebody, and how many were killed without knowing. */
    val met: Int = 0,
    val came: Int = 0,
    val unknowing: Int = 0,
    /** The health of the survivor alone that the dead took. */
    val lost: Int = 0,
)

/** What happened in one building of a run. */
data class RaidResult(
    val building: BuildingTypeId,
    /** From 1 to 3. */
    val danger: Int,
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
    val tally: Tally = Tally(),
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
    /** Of the dead that came to the fence at night. */
    val visitors: Int = 0,
)

class Simulator(private val content: GameContent) {
    private val engine = Engine(content, RaidGenerator(content))
    private val generator = RaidGenerator(content)

    /** One run for each seed. */
    fun play(style: Style, seeds: LongRange, usesFeatures: Boolean = true, days: Int = MOST_DAYS, goesOut: Boolean = true, takesAlong: Boolean = true, fights: Fights = style.fights, wasSomebody: Boolean = true): List<RunResult> =
        seeds.toList().parallelStream().map { play(it, Bot(style, content, usesFeatures, goesOut, takesAlong, fights, wasSomebody = wasSomebody), days) }.toList()

    /** One life, from the first morning to the death or the end of the last of [days]. With [strangers] it goes on until the home is lost. */
    fun play(seed: Long, player: Player, days: Int = MOST_DAYS, strangers: Boolean = false): RunResult = play(seed, player, generator.startHome(seed), days, strangers)

    /**
     * One raid in a place of this [danger], alone, rested, and with a bat in hand. Places and days are another for each seed, so the numbers for two
     * dangers only differ by the danger.
     */
    fun raid(style: Style, danger: Int, seed: Long): RaidResult {
        val places = content.town.places.filter { it.building != null && content.town.dangerOf(it) == danger }
        val home = generator.startHome(seed).home.copy(danger = 1 + (seed % DAYS).toInt())
        val survivor = generator.startHome(seed).survivor.copy(pack = listOf(ItemStack(BAT, 1)), inHand = BAT)
        val start = generator.atHome(home, survivor, turn = 0).let { it.copy(raid = generator.open(home, places[(seed % places.size).toInt()].number).copy(team = listOf(it.you), meeting = null)) }
        return play(seed, Bot(style, content, takesAlong = false), engine.withPlaces(start, RandomStreams.fromSeed(seed)), once = true).raids.single()
    }

    private fun play(seed: Long, player: Player, start: GameState, days: Int = MOST_DAYS, strangers: Boolean = false, once: Boolean = false): RunResult {
        val random = RandomStreams.fromSeed(seed)
        var state = start
        val raids = mutableListOf<RaidResult>()
        var peakNoise = 0
        var spent = 0
        var restored = 0
        var dry = false
        val found = mutableListOf<ItemStack>()
        val hurt = mutableMapOf<String, Int>()
        val moves = mutableMapOf<String, Int>()
        val stops = mutableMapOf<Interruption, Int>()
        val groups = mutableListOf<Int>()
        var finished = 0
        var unseen = 0
        var two = false
        var otherOut = false
        val met = mutableSetOf<EnemyId>()
        val came = mutableSetOf<EnemyId>()
        val killed = mutableSetOf<EnemyId>()
        var lost = 0
        fun finishRaid() {
            val lives = state.survivor.health > 0
            val out = if (!two) (if (lives) Out.ALONE else Out.ALONE_DEAD) else if (!lives) Out.NOBODY else if (otherOut) Out.BOTH else Out.YOU
            raids += resultOf(state, peakNoise, found, spent, restored, dry, Tally(out, hurt.toMap(), moves.toMap(), stops.toMap(), finished, unseen, groups.toList(), met.size, (came intersect met).size, ((killed - came) intersect met).size, lost))
            groups.clear()
            met.clear()
            came.clear()
            killed.clear()
            lost = 0
            hurt.clear()
            moves.clear()
            stops.clear()
            finished = 0
            unseen = 0
            two = false
            otherOut = false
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
        var visitors = 0
        var starved = false
        var bled = 0
        var ending: Ending? = null
        while (ending == null) {
            val view = View(state, engine)
            couldMake += view.legal.filterIsInstance<IndoorAction.Make>().map { content.recipes.getValue(it.recipe).name }
            ending = when {
                once && raids.isNotEmpty() -> Ending.ALIVE
                state.isOver && (!strangers || view.legal.isEmpty()) -> Ending.DIED
                state.home.day > days -> Ending.ALIVE
                view.legal.isEmpty() -> Ending.STUCK
                actions == MOST_ACTIONS -> Ending.NEVER_ENDED
                else -> null
            }
            if (ending == null) {
                val action = player.choose(view)
                val step = engine.reduce(state, action, random)
                val paid = step.events.filterIsInstance<SharedEvent.EnergySpent>()
                spent += paid.sumOf { it.energy }
                bled += paid.sumOf { it.health }
                starved = step.events.indexOfFirst { it is RaidEvent.SurvivorDied }.let { it > 0 && step.events.take(it).last { event -> event !is FightEvent.PersonFell }.let { last -> last is SharedEvent.EnergySpent && last.toll == Toll.CLOCK } }
                restored += step.events.sumOf { (it as? SharedEvent.SurvivorRestored)?.energy ?: 0 }
                for (event in step.events) when (event) {
                    is FightEvent.PersonBitten -> { damage += event.damage; blocked += event.blocked }
                    is FightEvent.PersonHurt -> { damage += event.damage; blocked += event.blocked }
                    is IndoorEvent.PersonJumped -> damage += event.damage
                    else -> Unit
                }
                visitors += step.events.sumOf { (it as? HomeEvent.NightVisit)?.sides?.sumOf { side -> side.dead } ?: 0 }
                val wasInside = state.isInside && !state.isOver && !state.hasFallen
                if (wasInside) {
                    moves.merge(action.title, 1, Int::plus)
                    if (action is IndoorAction.Search && state.raid.building.rooms.any { it.id == view.here && it.searching != null }) finished++
                    val shown by lazy { engine.bitesAfter(state, action) }
                    for (crowd in listOfNotNull(state.raid.crowd, step.state.raid.crowd)) {
                        met += crowd.met
                        came += crowd.dead.filter { it.mood == Mood.HUNTING }.map { it.id }
                    }
                    lost += step.events.sumOf { event -> if (event is FightEvent.PersonBitten && event.who == state.you) event.damage else if (event is FightEvent.PersonHurt && event.who == state.you) event.damage else 0 }
                    for (event in step.events) when (event) {
                        is FightEvent.DeadNoticed -> came += event.target
                        is FightEvent.DeadHurt -> if (event.dies) killed += event.target
                        is FightEvent.PersonBitten -> {
                            hurt.merge(kindOf(event.by, state, step.state), event.damage, Int::plus)
                            if (shown[event.by]?.who != event.who) unseen++
                        }
                        is FightEvent.PersonHurt -> hurt.merge("Burst or fire", event.damage, Int::plus)
                        is IndoorEvent.PersonJumped -> hurt.merge("The jump", event.damage, Int::plus)
                        is SharedEvent.EnergySpent -> if (event.health > 0) hurt.merge(if (event.toll == Toll.CLOCK) "The hour" else "No energy", event.health, Int::plus)
                        is IndoorEvent.Stopped -> stops.merge(event.why, 1, Int::plus)
                        is IndoorEvent.PersonJoined -> two = true
                        is RaidEvent.ArrivalReached -> groups += event.arrival.turn
                        // Whoever is with you comes out with you, unless they have fallen.
                        is IndoorEvent.SaidGoodbye -> otherOut = true
                        else -> Unit
                    }
                }
                state = step.state
                val isInside = state.isInside
                dry = dry || state.survivor.energy == 0 && isInside
                woreArmor = woreArmor || engine.armor(state) > 0
                actions++
                if (isInside || wasInside) peakNoise = maxOf(peakNoise, state.raid.noise)
                found += step.events.filterIsInstance<RaidEvent.ItemFound>().map { it.found }
                // What was eaten at home before it counts for the next building.
                if (wasInside && (!isInside || state.isOver || state.hasFallen)) finishRaid()
            }
        }
        return RunResult(seed, ending, raids, minOf(state.home.day, days), starved, bled, couldMake, damage, blocked, woreArmor, visitors)
    }

    /** By the kind of what bit. One that dies of the same moment is only in one of the two. */
    private fun kindOf(id: EnemyId, vararg states: GameState): String =
        states.firstNotNullOf { state -> state.raid.crowd?.dead?.firstOrNull { it.id == id } }.kind.name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)

    private fun resultOf(state: GameState, peakNoise: Int, found: List<ItemStack>, spent: Int, restored: Int, dry: Boolean, tally: Tally) = RaidResult(
        state.raid.building.type,
        danger = state.raid.danger,
        died = state.raid.status == RaidStatus.DIED || state.raid.status == RaidStatus.FELL,
        turns = state.turn - state.raid.startedAt,
        peakNoise,
        countLoot(found),
        foundForEnergy = countLoot(found.filter { (content.items.getValue(it.item).use?.energy ?: 0) > 0 }),
        foundWithNoUse = countLoot(found.filter { !content.worksInARaid(it.item) }),
        energySpent = spent,
        energyRestored = restored,
        ranDry = dry,
        tally = tally,
    )

    private fun countLoot(items: List<ItemStack>): Int =
        items.filter { ItemTag.KEY !in content.items.getValue(it.item).tags }.sumOf { it.count }

    companion object {
        const val MOST_ACTIONS = 100_000

        /** The days of [raid], from the first on. The dead get more by the day, and the new kinds begin to come. */
        const val DAYS = 8

        val BAT = ItemTypeId("item.baseball_bat")

        /** Nobody should live this long. */
        const val MOST_DAYS = 60
    }
}
