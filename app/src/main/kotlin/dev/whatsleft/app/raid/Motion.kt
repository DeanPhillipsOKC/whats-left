package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.content.FeatureType
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.gear.GearEvent
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.Area
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.Sound
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.WallSpot

/** How long everything takes, in milliseconds. */
internal object Ms {
    /** One square on foot: in a fight, where every step matters, and over many turns, which goes quickly. */
    const val SQUARE = 230
    const val SQUARE_FAR = 115
    const val SETS_OFF = 60

    const val SOAK = 420
    const val PRINT = 900

    /** One turn of work, and one turn of nothing. */
    const val WORK = 420

    /** All of one turn of a search, with the way from one thing to the next. At each of them it is no less than the second one. */
    const val ROUND = 700
    const val GLANCE = 120
    const val WAIT = 130

    /** Something small, such as taking an item in hand. */
    const val HANDY = 260

    /** The swing at a door, and what follows. */
    const val SWING = 180
    const val SLAM = 260

    /** The last part of a lunge is the blow, and then everybody comes back. */
    const val LUNGE = 110
    const val HIT = 220
    const val FALL = 200
    const val DIE = 420

    /** From one hand to the other end of a room. */
    const val THROW = 300

    /** Noise passes a mark, or something stops what was going on. */
    const val CROSS = 260
    const val RING = 520
    const val SLASH = 280
    const val FLASH = 320
    const val FLOAT = 700
    const val DREAD = 250
    const val DIM = 400
    const val BURN = 700

    /** Loot shows itself, and then it goes into the pack. */
    const val FIND = 420
    const val STOW = 300

    /** From one find to the next. */
    const val NEXT = 140

    /** Out of the door, with the lamp. The last part of it is outside. */
    const val LEAVE = 600
    const val OUTSIDE = 420
    const val LAMP_OUT = 900

    /** At the end of a walk, everybody turns to where they look while they stand. */
    const val TURN = 90
}

/** A point on the floor plan, in squares, or in the cellar under it. */
data class Spot(val at: Offset, val below: Boolean = false)

private fun Place.spot() = Spot(squares(), below)

/** One stretch of walking, along [path] from the first place to the last. */
data class Leg(val start: Int, val length: Int, val path: List<Spot>, val eased: Boolean = true) {
    val end get() = start + length
}

/** [event] happens at the moment [at]. [turn] counts from 0, and is null for what came before the first one ended. [far] is in another room than the survivor. */
data class Beat(val at: Int, val event: GameEvent, val turn: Int?, val far: Boolean)

/** One turn on the button and around the survivor, from [start] until [end]. */
data class Stroke(val start: Int, val end: Int)

/** Sound that spreads from [from], or from the survivor when that is null. */
data class Ripple(val at: Int, val noise: Int, val from: Offset?)

/** [name] says how many, too. It shows up at [from], or at whoever found it when that is null. When several are on their way, each has its own [row]. */
data class Loot(val at: Int, val item: ItemTypeId, val name: String, val from: Offset? = null, val row: Int = 0)

/** Busy with their hands, at the point [at] if that is not where they stand. */
data class Dig(val start: Int, val length: Int, val at: Offset? = null) {
    val end get() = start + length
}

/** A blow by [who]. [others] are hit by it too. */
data class Attack(val who: SurvivorId, val at: Int, val target: EnemyId, val lands: Boolean, /** It hurts nobody. */ val shove: Boolean, val shot: Boolean, val thrown: Boolean = false, val others: List<EnemyId> = emptyList())

/** Something in the air. It [breaks] where it lands. */
data class Flight(val start: Int, val length: Int, val item: ItemTypeId, val from: Spot, val to: Spot, val breaks: Boolean) {
    val end get() = start + length
}

/** One of the dead on the move. One that wasn't in view before [appears], and one that isn't any more [leaves]. */
data class Walker(val legs: List<Leg>, val appears: Int?, val leaves: Int?)

/** A door that moves at [at]. */
data class Swing(val at: Int, val spot: WallSpot, val shuts: Boolean)

/**
 * What one action looked like, from the events the engine gave. It is a picture of what is already decided, so
 * skipping it changes nothing. Whatever nobody sees is left out.
 */
data class Motion(
    val action: GameAction,
    val before: PlanView,
    val tracesBefore: Traces,
    /** One for each turn. Each is followed by what happened on that turn. */
    val strokes: List<Stroke>,
    /** Your way. */
    val survivor: List<Leg>,
    val dead: Map<EnemyId, Walker>,
    /** Yours, and those of whoever is with you. */
    val attacks: List<Attack>,
    /** The way through which a room was seen for the first time. */
    val opened: WallSpot?,
    /** When the plan changes to how it is after the action. */
    val changes: Int,
    /** What the player notices, in order. */
    val beats: List<Beat>,
    val ripples: List<Ripple>,
    /** Until then a tap finishes the motion. What goes on after it, such as footprints that fade, never holds up a tap. */
    val busy: Int,
    /** When health gets low, which it was not before. */
    val weakens: Int?,
    val loot: List<Loot>,
    val digs: List<Dig>,
    val swings: List<Swing>,
    val kinds: Map<EnemyId, EnemyKind>,
    val flights: List<Flight> = emptyList(),
    /** The rule of the building it is in. */
    val building: FeatureType? = null,
    /** The ways of whoever is with you. */
    val others: Map<SurvivorId, List<Leg>> = emptyMap(),
) {
    /** How many turns are over. */
    fun turnsOver(now: Int): Int = strokes.count { it.end <= now }

    /** How many strokes are drawn, with the one being drawn as a part. */
    fun drawn(now: Int): Float = strokes.sumOf { share(now, it.start, it.end - it.start).toDouble() }.toFloat()

    /** How red the edge of the screen is after a hit. */
    fun flash(now: Int): Float = beats.filter { it.event.wounds() > 0 && it.at <= now }.maxOfOrNull { 1 - share(now, it.at, Ms.FLASH) } ?: 0f

    /** By you, as everything on top of the map is about you. */
    fun damageTaken(now: Int): Int = beats.filter { it.at <= now && it.event.victim() == before.you.id }.sumOf { it.event.wounds() }

    /** How loud the building was, and what this turn adds to that, when it was [level] and [fresh] before. */
    fun noise(now: Int, level: Int, fresh: Int): Pair<Int, Int> {
        var (heard, new) = level to fresh
        var turn: Int? = null
        for (beat in beats.filter { it.at <= now }) {
            // When nothing came of it in all, there is no event that says so.
            if (beat.turn != turn && beats.none { it.turn == beat.turn && it.event is RaidEvent.NoiseChanged }) new = 0
            turn = beat.turn
            when (val event = beat.event) {
                is RaidEvent.NoiseMade -> new += event.noise
                is RaidEvent.NoiseChanged -> {
                    heard = event.to
                    new = 0
                }
                else -> Unit
            }
        }
        // The last turns can be over without anything to see in them.
        val over = strokes.indexOfLast { it.end <= now }
        if ((over > (turn ?: -1) || now >= busy) && beats.none { it.turn == over && it.event is RaidEvent.NoiseChanged }) new = 0
        return heard to new
    }

    fun energySpent(now: Int): Int = beats.filter { it.at <= now && it.event.victim() == before.you.id }.sumOf { (it.event as? SharedEvent.EnergySpent)?.energy ?: 0 }
}

/** The health it takes, whoever did it. */
internal fun GameEvent.wounds(): Int = when (this) {
    is FightEvent.PersonBitten -> damage
    is FightEvent.PersonHurt -> damage
    is IndoorEvent.PersonJumped -> damage
    is SharedEvent.EnergySpent -> health
    else -> 0
}

/** Whom it hurts, helps or tires. */
internal fun GameEvent.victim(): SurvivorId? = when (this) {
    is FightEvent.PersonBitten -> who
    is FightEvent.PersonHurt -> who
    is IndoorEvent.PersonJumped -> who
    is FightEvent.BiteStopped -> who
    is SharedEvent.EnergySpent -> who
    is SharedEvent.SurvivorRestored -> who
    else -> null
}

/** How much of [length] is over, from 0 to 1. */
internal fun share(now: Int, start: Int, length: Int) = if (length <= 0) (if (now >= start) 1f else 0f) else ((now.toLong() - start).toFloat() / length).coerceIn(0f, 1f)

/** What stays visible of earlier actions, although the game itself has no use for it. */
data class Traces(
    /** Everything spilled in this building, oldest first. */
    val stains: List<Stain> = emptyList(),
    /** Where the survivor has been. A light shows other rooms too. */
    val visited: Set<RoomId> = emptySet(),
)

/** [size] is in squares. Each looks different by [seed]. */
data class Stain(val spot: Spot, val size: Float, val seed: Int)

/** What leaves a stain. They are in the same order as [Traces.stains]. */
internal fun GameEvent.stains() = this is FightEvent.DeadHurt && damage > 0 || this is FightEvent.PersonBitten && damage > 0

/** What an action leaves on the floor plan. Nothing of the last building comes along to the next. */
internal fun Traces.after(before: GameState, step: Step, inView: Set<EnemyId>, last: PlanPerson): Traces {
    val raid = step.state.raid
    if (raid.building.id != before.raid.building.id) return Traces()
    val crowd = before.raid.crowd ?: return this
    val you = raid.crowd?.people?.get(before.you)?.at ?: last.at
    val from = crowd.people[before.you]?.at ?: you
    val new = step.events.filter { it.stains() && (it !is FightEvent.DeadHurt || it.target in inView) }.mapIndexedNotNull { index, event ->
        val seed = stains.size + index
        if (event is FightEvent.DeadHurt) {
            val dead = crowd.dead.firstOrNull { it.id == event.target } ?: return@mapIndexedNotNull null
            // On the far side of whoever was hit.
            val at = dead.at.squares() + (dead.at.squares() - from.squares()).unit() * 0.2f
            Stain(Spot(at, dead.at.below), if (!event.dies) 0.12f else if (dead.kind == EnemyKind.BLOATER) 0.6f else 0.3f, seed)
        } else {
            val at = crowd.people[event.victim()]?.at?.takeIf { event.victim() != before.you } ?: you
            Stain(Spot(at.squares() + Offset(0.12f, 0.2f), at.below), 0.13f, seed)
        }
    }
    return Traces(stains + new, visited + raid.room)
}

/** Null when there is nothing to see. [noise] is what the action itself makes. */
internal fun motionOf(before: GameState, plan: PlanView, after: PlanView, traces: Traces, action: GameAction, noise: Int, shoots: (SurvivorId) -> Boolean, step: Step, building: FeatureType, name: (ItemStack) -> String): Motion? {
    if (step.state.raid.building.id != before.raid.building.id || before.raid.crowd == null) return null
    val made = MotionMaker(before, plan, after, action, noise, shoots, step, name).make(traces).copy(building = building)
    return made.takeIf { it.busy > 0 }
}

/**
 * Puts every event at a moment. They are in the order in which they happened, and each turn on the clock parts what was done in it
 * from what the dead did then. Bites come one after another, and everybody who walks does so at the same time.
 */
private class MotionMaker(before: GameState, private val plan: PlanView, afterPlan: PlanView, private val action: GameAction, private val noise: Int, private val shoots: (SurvivorId) -> Boolean, step: Step, private val name: (ItemStack) -> String) {
    private val raid = step.state.raid
    private val you = before.you
    private val healthBefore = before.survivor.health
    private val events = step.events
    private val rooms = raid.building.rooms.associateBy { it.id }
    private val ways = raid.building.passages.associateBy { it.id }
    private val kinds = kindsIn(before, step)
    private val old = plan.enemies.map { it.id }.toSet()
    private val new = afterPlan.enemies.map { it.id }.toSet()
    private val inView = old + new
    private val turns = events.count { it is RaidEvent.TurnPassed }
    private val square = if (turns > 1) Ms.SQUARE_FAR else Ms.SQUARE

    private val strokes = mutableListOf<Stroke>()
    private val survivor = mutableListOf<Leg>()
    private val dead = mutableMapOf<EnemyId, MutableList<Leg>>()
    private val beats = mutableListOf<Beat>()
    private val ripples = mutableListOf<Ripple>()
    private val loot = mutableListOf<Loot>()
    private val digs = mutableListOf<Dig>()
    private val swings = mutableListOf<Swing>()
    private val flights = mutableListOf<Flight>()
    private val attacks = mutableListOf<Attack>()
    private val others = mutableMapOf<SurvivorId, MutableList<Leg>>()

    private var stands: Spot = plan.you.at.spot()
    private val stand = before.raid.crowd!!.people.mapValues { it.value.at.spot() }.toMutableMap()
    private val places = before.raid.crowd!!.dead.associate { it.id to it.at.spot() }.toMutableMap()

    private var now = 0

    /** Until then something still moves that the next thing has to wait for. */
    private var tail = 0

    /** When the last find is in the pack. */
    private var stowed = 0

    /** How long one square of a search takes, and each thing on the way. */
    private var hurry = 0f
    private var glance = Ms.WORK

    /** Where the last find was. */
    private var searched: Offset? = null

    /** The turn that is over last. */
    private var turn: Int? = null

    /** The first room that nobody had seen, and when its door was passed. */
    private var opened: Pair<Int, WallSpot?>? = null

    private fun settle() {
        now = maxOf(now, tail)
    }

    /** Anything that takes a while in one place. */
    private val works = when (action) {
        is IndoorAction.Search, is IndoorAction.Use, is IndoorAction.Make, is IndoorAction.OpenPrize, is IndoorAction.UseFeature, is IndoorAction.Wear, is IndoorAction.TakeOff,
        is IndoorAction.PickLock, is IndoorAction.Force, is IndoorAction.SmashWindow, is IndoorAction.BoardUp, is IndoorAction.TakeDownBoards,
        -> true
        else -> false
    }

    fun make(traces: Traces): Motion {
        val parts = buildList {
            var part = mutableListOf<GameEvent>()
            for (event in events) {
                if (event is RaidEvent.TurnPassed) {
                    add(part)
                    part = mutableListOf()
                }
                part += event
            }
            add(part)
        }
        var began = 0
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                settle()
                strokes += Stroke(began, now)
                turn = index - 1
            }
            // What was done in this turn comes after what happened in the last one.
            val done = if (index == 0) 0 else part.indexOfFirst { it.isDone() }.let { if (it < 0) part.size else it }
            pass(part.take(done))
            settle()
            began = now
            val (loud, rest) = part.drop(done).partition { it is RaidEvent.NoiseMade && (works || action.isRound()) }
            // It is heard from the start, and not only when it is done.
            pass(loud)
            if (index < parts.lastIndex || rest.any { it is IndoorEvent.SearchedAt && it.who == you }) work(rest)
            pass(rest)
        }
        if (action is IndoorAction.Hold || action is IndoorAction.Drop || action is IndoorAction.PickUp || action is IndoorAction.TakePack || action is IndoorAction.BringAlong || action is IndoorAction.LeaveBehind || action is FightAction.Guard) tail = maxOf(tail, now + Ms.HANDY)
        settle()
        now = maxOf(now, stowed)
        beats.sortBy { it.at }
        val levels = survivor.firstNotNullOfOrNull { leg -> leg.path.indexOfFirst { it.below != plan.below }.takeIf { it > 0 }?.let { leg.timeAt(it) } }
        val redraws = beats.firstOrNull { it.event.redraws() }?.at
        return Motion(
            action, plan, traces, strokes, survivor, walkers(), attacks, opened?.second.takeIf { levels == null }, listOfNotNull(levels, opened?.first, redraws).minOrNull() ?: now, beats, ripples, busy = now, weakens(), loot, digs, swings, kinds, flights, others = others,
        )
    }

    /** The first thing that you did in a turn. Whoever is with you acts at the end of it, before the dead. */
    private fun GameEvent.isDone() = when (this) {
        is RaidEvent.NoiseMade -> who == you
        is FightEvent.PersonWalked -> who == you
        is FightEvent.PersonStruck -> action.who == you
        is FightEvent.PersonGuards -> who == you
        is SharedEvent.OddsRolled -> false
        is IndoorEvent.SearchedAt -> who == you
        is RaidEvent.ItemFound -> who == null || who == you
        is RaidEvent.ItemLeftBehind -> who == null || who == you
        is RaidEvent.RoomSearched -> who == null || who == you
        is RaidEvent.PrizeOpened, is GearEvent, is SharedEvent.SurvivorRestored,
        is IndoorEvent.BoardsPutUp, is RaidEvent.BoardsTakenDown, is RaidEvent.DoorShut, is IndoorEvent.PersonLeft, is IndoorEvent.PulledOver, is RaidEvent.FeatureUsed, is RaidEvent.RoomBurned, is FightEvent.Thrown,
        is FightEvent.PersonCalled, is IndoorEvent.PersonJoined, is IndoorEvent.PersonLeftBehind, is IndoorEvent.PersonStands,
        -> true
        // Whoever gets in from the street breaks it too.
        is RaidEvent.DoorChanged, is RaidEvent.WindowBroken -> events.none { it is RaidEvent.ArrivalReached }
        else -> false
    }

    /** One turn of it, before what came of it. */
    private fun work(done: List<GameEvent>) {
        val round = done.filterIsInstance<IndoorEvent.SearchedAt>().filter { it.who == you }
        if (round.isNotEmpty()) {
            val length = round.fold(stands to 0f) { (from, sum), stop -> (listOf(from) + stop.path.map { it.spot() }).let { it.last() to sum + it.length() } }.second
            val walks = minOf(length * Ms.SQUARE, (Ms.ROUND - round.size * Ms.GLANCE).toFloat())
            hurry = if (length > 0f) walks / length else 0f
            glance = minOf(Ms.WORK, (Ms.ROUND - walks.toInt()) / round.size)
            return
        }
        if (done.any { it is FightEvent.PersonWalked && it.who == you }) return
        if (works) {
            digs += Dig(now, Ms.WORK)
            now += Ms.WORK
        } else if (action is IndoorAction.Wait || action is IndoorAction.LieLow) {
            now += Ms.WAIT
        }
    }

    /** Null for whoever it is all about. */
    private fun places(who: SurvivorId): Offset? = if (who == you) null else raid.crowd?.people?.get(who)?.at?.squares()

    private fun GameAction.isRound() = this is IndoorAction.Search

    private fun ripple(noise: Int, from: Offset? = null) {
        if (noise > 1) ripples += Ripple(now, noise, from)
    }

    /** In order, but for those of the dead who walk, who do so together once every bite is over. */
    private fun pass(events: List<GameEvent>) {
        // Whoever only comes along walks when the dead do, and whoever strikes after it goes first.
        val strikes = events.filterIsInstance<FightEvent.PersonStruck>().map { it.action.who }.toSet()
        val (together, single) = events.partition { it is FightEvent.PersonWalked && it.who != you && it.who !in strikes || it is FightEvent.DeadWalked || it is FightEvent.DeadGotUp || it is FightEvent.DeadNoticed || it is FightEvent.DeadLost || it is IndoorEvent.DeadCameIn }
        // It is heard with the thing that makes it, which comes right after it. A blow has to land first, and steps are heard from the first one.
        var loud: RaidEvent.NoiseMade? = null
        fun hear() {
            val made = loud ?: return
            loud = null
            // What flies is heard where it breaks.
            if (made.what != Sound.THROW) ripple(made.noise, places(made.who))
            beat(made)
        }
        for (event in single) {
            if (event is RaidEvent.NoiseMade) {
                hear()
                loud = event
                continue
            }
            if (event is RaidEvent.TurnPassed || event is IndoorEvent.Stopped) continue
            if (event is FightEvent.PersonWalked) {
                settle()
                hear()
            }
            happens(event)
            if (event !is SharedEvent.EnergySpent) hear()
        }
        hear()
        if (together.any { it.dead() in inView }) settle()
        for (event in together) {
            when (event) {
                is FightEvent.DeadWalked -> walk(event.target, event.path.map { it.spot() })
                is FightEvent.PersonWalked -> tail = maxOf(tail, along(event).end)
                is IndoorEvent.DeadCameIn -> {
                    val spot = ways.getValue(event.through).spot
                    val door = spot.opening().let { (it.from + it.to) / 2f }
                    places[event.target] = Spot(door - spot.inward() * 0.5f)
                    walk(event.target, listOf(event.at.spot()))
                }
                else -> tail = maxOf(tail, now + if (event is FightEvent.DeadGotUp && event.target in inView) Ms.FALL else 0)
            }
            beat(event)
        }
        // The picture stops there, on whoever it was.
        events.filterIsInstance<IndoorEvent.Stopped>().forEach {
            settle()
            beat(it)
            tail = now + Ms.CROSS
        }
    }

    private fun walk(id: EnemyId, path: List<Spot>) {
        val from = places[id] ?: path.first()
        places[id] = path.last()
        if (id !in inView) return
        val all = listOf(from) + path
        val leg = Leg(now, Ms.SETS_OFF + (all.length() * square).toInt(), all)
        dead.getOrPut(id) { mutableListOf() } += leg
        tail = maxOf(tail, leg.end)
    }

    private fun happens(event: GameEvent) {
        when (event) {
            is FightEvent.PersonWalked -> if (event.who != you) {
                settle()
                now = along(event).end
            } else {
                settle()
                val all = listOf(stands) + event.path.map { it.spot() }
                val leg = Leg(now, Ms.SETS_OFF.takeIf { turns <= 1 }.let { (it ?: 0) + (all.length() * square).toInt() }, all, eased = turns <= 1)
                survivor += leg
                stands = all.last()
                now = leg.end
            }
            is IndoorEvent.SearchedAt -> if (event.who == you) {
                settle()
                val all = listOf(stands) + event.path.map { it.spot() }
                if (all.size > 1) {
                    val leg = Leg(now, (all.length() * hurry).toInt(), all, eased = hurry > Ms.SQUARE_FAR)
                    survivor += leg
                    stands = all.last()
                    now = leg.end
                }
                searched = event.what.squares()
                digs += Dig(now, glance, searched)
                now += glance
            }
            is FightEvent.PersonStruck -> strike(event.action)
            is SharedEvent.OddsRolled -> if (!event.success) attacks.lastOrNull()?.let { attacks[attacks.lastIndex] = it.copy(lands = false) }
            is FightEvent.DeadHurt -> {
                if (event.dies && event.target in inView) tail = maxOf(tail, now + Ms.HIT)
            }
            is FightEvent.DeadPushed -> {
                val from = places[event.target] ?: event.to.spot()
                places[event.target] = event.to.spot()
                if (event.target in inView) {
                    dead.getOrPut(event.target) { mutableListOf() } += Leg(now, Ms.HIT, listOf(from, event.to.spot()))
                    tail = maxOf(tail, now + Ms.HIT)
                }
            }
            is FightEvent.DeadFell -> {
                tail = maxOf(tail, now + Ms.FALL)
            }
            is FightEvent.Thrown -> if (event.who == you) {
                settle()
                val breaks = event.target == null
                flights += Flight(now, Ms.THROW, event.item, stands, event.to.spot(), breaks)
                beats += Beat(now, event, turn, far = false)
                now += Ms.THROW
                if (breaks) ripple(noise, event.to.squares())
                tail = now + Ms.HIT
                return
            }
            is FightEvent.PersonBitten, is FightEvent.BiteStopped -> {
                settle()
                now += Ms.LUNGE
                tail = now + Ms.HIT
            }
            is RaidEvent.BoardsStruck -> {
                settle()
                tail = now + Ms.HIT
            }
            is FightEvent.PersonCalled -> {
                settle()
                tail = now + Ms.CROSS
            }
            is FightEvent.PersonFell -> {
                settle()
                tail = now + Ms.LAMP_OUT
            }
            is IndoorEvent.PersonLeft -> if (event.who == you) leave(event.through)
            is RaidEvent.ItemFound -> if (event.who == null || event.who == you) {
                val at = maxOf(now, (loot.lastOrNull()?.at ?: -Ms.NEXT) + Ms.NEXT)
                val rows = loot.filter { it.at + Ms.FIND + Ms.STOW > at }.map { it.row }
                loot += Loot(at, event.found.item, name(event.found), searched, row = generateSequence(0) { it + 1 }.first { it !in rows })
                stowed = at + Ms.FIND + Ms.STOW
                beats += Beat(at, event, turn, far = false)
                return
            }
            is RaidEvent.RoomSeen -> if (opened == null) opened = see(event.room)
            is RaidEvent.DoorShut -> door(event.door, shuts = true)
            is RaidEvent.BoardsTakenDown -> door(event.door, shuts = false)
            is RaidEvent.DoorChanged, is RaidEvent.WindowBroken, is IndoorEvent.PulledOver -> {
                settle()
                now += Ms.SWING
                tail = now + Ms.SLAM
            }
            is RaidEvent.RoomBurned -> tail = maxOf(tail, now + Ms.BURN)
            // What somebody did is seen first, and then what the building heard of it.
            is RaidEvent.NoiseChanged -> if (beats.any { it.at == now && it.event is RaidEvent.NoiseMade }) settle()
            is RaidEvent.NoiseThresholdCrossed -> tail = maxOf(tail, now + Ms.CROSS)
            is RaidEvent.LureWentOff -> ripple(LOUD, raid.lures.firstOrNull { it.room == event.room }?.at?.squares() ?: rooms.getValue(event.room).area.middle())
            is RaidEvent.AlarmRang -> ripple(LOUD, rooms.getValue(event.room).area.middle())
            is IndoorEvent.DeadScreamed -> if (event.target in inView) ripple(LOUD, places[event.target]?.at)
            else -> Unit
        }
        beat(event)
    }

    /** A blow, with a lunge before it. It lands until the dice say something else. */
    private fun strike(action: FightAction.Blow) {
        val thrown = flights.isNotEmpty() && action.who == you
        // It was in the air already, and hits as soon as it is there.
        if (!thrown) {
            settle()
            now += Ms.LUNGE
        }
        val others = if (action is FightAction.Special) events.dropWhile { (it as? FightEvent.PersonStruck)?.action !== action }.drop(1).takeWhile { it !is FightEvent.PersonStruck }
            .filterIsInstance<FightEvent.DeadHurt>().map { it.target }.filter { it != action.target && it in inView } else emptyList()
        attacks += Attack(action.who, now, action.target, lands = true, shove = action is FightAction.Shove, shot = !thrown && (action is FightAction.Shoot || action is FightAction.Special) && shoots(action.who), thrown, others)
        tail = now + Ms.HIT
    }

    /** Whoever is with you walks. */
    private fun along(event: FightEvent.PersonWalked): Leg {
        val all = listOf(stand[event.who] ?: event.path.first().spot()) + event.path.map { it.spot() }
        stand[event.who] = all.last()
        return Leg(now, Ms.SETS_OFF + (all.length() * square).toInt(), all).also { others.getOrPut(event.who) { mutableListOf() } += it }
    }

    private fun door(id: PassageId, shuts: Boolean) {
        settle()
        now += Ms.SWING
        val spot = ways.getValue(id).spot
        if (rooms[ways.getValue(id).to]?.under == null) swings += Swing(now, spot, shuts)
        tail = now + Ms.HANDY
    }

    private fun leave(through: PassageId) {
        settle()
        val spot = ways.getValue(through).spot
        val door = spot.opening().let { (it.from + it.to) / 2f }
        survivor += Leg(now, Ms.LEAVE, listOf(stands, Spot(door), Spot(door - spot.inward() * 0.6f)))
        now += Ms.OUTSIDE
        tail = now - Ms.OUTSIDE + Ms.LEAVE
    }

    /** When the survivor was in it for the first time, and by which way. A light shows it from outside. */
    private fun see(id: RoomId): Pair<Int, WallSpot?> {
        val room = rooms.getValue(id)
        val doors = ways.values.filter { it.from == id || it.to == id }.map { it.spot }
        fun nearest(at: Offset) = doors.minByOrNull { spot -> (spot.opening().let { (it.from + it.to) / 2f } - at).getDistanceSquared() }
        for (leg in survivor) for ((index, spot) in leg.path.withIndex()) if (index > 0 && spot.below == (room.under != null) && room.area.holds(spot.at)) return leg.timeAt(index) to nearest(spot.at)
        return now to nearest(stands.at)
    }

    /** Whoever comes into view does so on its last way, and whoever goes out of it on the first. */
    private fun walkers(): Map<EnemyId, Walker> {
        val died = events.filterIsInstance<FightEvent.DeadHurt>().filter { it.dies }.map { it.target }
        return dead.mapValues { (id, legs) ->
            val comes = id !in old
            val goes = id !in new && id !in died
            Walker(if (comes) legs.takeLast(1) else if (goes) legs.take(1) else legs, if (comes) legs.last().start else null, if (goes) legs.first().end else null)
        }
    }

    private fun weakens(): Int? {
        var health = healthBefore
        for (beat in beats) {
            val event = beat.event
            if (event.victim() != you) continue
            if (event is SharedEvent.SurvivorRestored) health += event.health
            if (event.wounds() > 0) {
                val was = health
                health -= event.wounds()
                if (was > LOW && health in 1..LOW) return beat.at
            }
        }
        return null
    }

    private fun beat(event: GameEvent) {
        if (isNoticed(event)) beats += Beat(now, event, turn, far = isFar(event))
    }

    private fun isNoticed(event: GameEvent): Boolean = when (event) {
        is RaidEvent.ArrivalReached -> false
        is IndoorEvent.Stopped, is RaidEvent.BoardsStruck -> true
        is FightEvent.PersonBitten, is FightEvent.PersonHurt -> true
        else -> event.dead().let { it == null || it in inView }
    }

    private fun isFar(event: GameEvent): Boolean {
        val here = rooms.getValue(raid.room).area
        val room = when (event) {
            is RaidEvent.LureWentOff -> event.room
            is RaidEvent.AlarmRang -> event.room
            is RaidEvent.RoomBurned -> event.room
            is RaidEvent.DoorChanged -> nearestSide(event.door)
            is RaidEvent.DoorShut -> nearestSide(event.door)
            is RaidEvent.WindowBroken -> nearestSide(event.window)
            is RaidEvent.BoardsStruck -> nearestSide(event.door)
            else -> return event.dead()?.let(places::get)?.let { !here.holds(it.at) } ?: false
        }
        return room != raid.room
    }

    private fun nearestSide(way: PassageId): RoomId = ways.getValue(way).let { if (it.to == raid.room) raid.room else it.from }

    /** The floor plan looks different after it. */
    private fun GameEvent.redraws() = when (this) {
        is RaidEvent.PrizeOpened, is RaidEvent.FeatureUsed, is RaidEvent.DoorChanged, is RaidEvent.DoorShut, is RaidEvent.WindowBroken, is IndoorEvent.BoardsPutUp, is RaidEvent.BoardsTakenDown, is IndoorEvent.PulledOver, is IndoorEvent.PersonJoined, is IndoorEvent.PersonLeftBehind -> true
        is RaidEvent.BoardsStruck -> left == 0
        else -> false
    }

    private companion object {
        /** As a lure or an alarm is drawn, whatever its noise. */
        const val LOUD = 15
    }
}

/** The one of the dead that it is about, or null. */
internal fun GameEvent.dead(): EnemyId? = when (this) {
    is FightEvent.DeadHurt -> target
    is FightEvent.DeadPushed -> target
    is FightEvent.DeadFell -> target
    is FightEvent.DeadGotUp -> target
    is FightEvent.DeadNoticed -> target
    is FightEvent.DeadLost -> target
    is FightEvent.DeadWalked -> target
    is FightEvent.DeadBurst -> target
    is FightEvent.BiteStopped -> by
    is FightEvent.PersonBitten -> by
    is IndoorEvent.DeadHeard -> target
    is IndoorEvent.DeadStirred -> target
    is IndoorEvent.DeadScreamed -> target
    is IndoorEvent.DeadFreed -> target
    is IndoorEvent.DeadCameIn -> target
    else -> null
}

private fun List<Spot>.length() = zipWithNext { one, other -> (other.at - one.at).getDistance() }.sum()

/** When it gets to the place with this [index]. */
internal fun Leg.timeAt(index: Int): Int {
    val whole = path.length()
    if (whole == 0f) return start
    val wanted = path.take(index + 1).length() / whole
    return (start..end).firstOrNull { now -> share(now, start, length).let { if (eased) ease(it) else it } >= wanted } ?: end
}

internal fun Area.holds(at: Offset) = at.x >= x && at.x <= x + width && at.y >= y && at.y <= y + height

internal fun Area.middle() = Offset(x + width / 2f, y + height / 2f)
