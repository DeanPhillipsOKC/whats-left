package dev.whatsleft.app.raid

import dev.whatsleft.content.FeatureType
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.inSight
import dev.whatsleft.model.Area
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Passage
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.WallSpot

/** How long everything takes, in milliseconds. */
internal object Ms {
    const val WALK = 380
    const val SNEAK = 300
    const val DEAD_WALK = 320
    const val LAMP = 260
    const val SOAK = 420
    const val PRINT = 900

    /** One turn of searching, making or mending. A fast search takes a little longer, because it is all there is to see. */
    const val WORK = 420
    const val FAST = 460

    /** One turn of a search: across the room to the next thing, and through it. */
    const val STROLL = 420
    const val DIG = 560

    /** One turn of something small, such as taking an item in hand. */
    const val HANDY = 300

    /** To the next place in a room, or back from it. */
    const val STEP = 190

    /** To a door, the swing at it, and what follows. */
    const val TO_DOOR = 160
    const val SWING = 180
    const val SLAM = 320

    /** The last part of a lunge is the blow, and then everybody comes back. */
    const val LUNGE = 90
    const val HIT = 200
    const val DIE = 500

    /** Noise passes a mark, and what that does. */
    const val CROSS = 260
    const val RING = 520
    const val SLASH = 280
    const val RECOVER = 400
    const val FLASH = 320
    const val FLOAT = 650
    const val DREAD = 250
    const val DIM = 400
    const val BURN = 700

    /** Loot shows itself, and then it goes into the pack. */
    const val FIND = 420
    const val STOW = 300

    /** Out of the door, with the lamp. The last part of it is outside. */
    const val LEAVE = 600
    const val OUTSIDE = 420
    const val LAMP_OUT = 900

    /** At the end of a walk, everybody turns to where they look while they stand. */
    const val TURN = 90
}

/** A point on the floor plan, whatever its size. [Stage] turns it into a place on the screen. */
sealed interface Point {
    /** Where whoever moves stood before the action. */
    data object Start : Point

    /** Where they stand after it. */
    data object End : Point

    /** In a doorway, a step to one side of the wall. With [inside], that is the side its spot belongs to. */
    data class Door(val spot: WallSpot, val inside: Boolean) : Point

    data class Middle(val room: Area) : Point

    /** At one of the places in the room that a search goes to. */
    data class Near(val number: Int) : Point

    data class Part(val from: Point, val to: Point, val share: Float) : Point
}

/** One stretch of walking, along [path] from the first place to the last. */
data class Leg(val start: Int, val length: Int, val path: List<Point>, val eased: Boolean = true) {
    val end get() = start + length
}

/** [event] happens at the moment [at]. [turn] counts from 0, and is null for what the action itself did. [far] is in another room than the survivor. */
data class Beat(val at: Int, val event: GameEvent, val turn: Int?, val far: Boolean)

/** One turn on the button and around the survivor, from [start] until [end]. */
data class Stroke(val start: Int, val end: Int)

/** Sound that spreads from [room], or from the survivor when that is null. */
data class Ripple(val at: Int, val noise: Int, val room: Area?)

/** [name] says how many, too. */
data class Loot(val at: Int, val item: ItemTypeId, val name: String, /** The place it was found at, or null for where the survivor is. */ val stop: Int? = null)

/** Somebody goes through the thing at this [stop]. */
data class Dig(val start: Int, val stop: Int)

/**
 * What one action looked like, from the events the engine gave. It is a picture of what is already decided, so
 * skipping it changes nothing. Whatever happens in unseen rooms is left out.
 */
data class Motion(
    val action: GameAction,
    val before: PlanView,
    val tracesBefore: Traces,
    /** One for each turn. Each is followed by what happened on that turn. */
    val strokes: List<Stroke>,
    /** The survivor is busy with something in this room, so a ring around them shows the turns. */
    val working: Boolean,
    val survivor: List<Leg>,
    val dead: Map<EnemyId, List<Leg>>,
    /** The door through which a room was seen for the first time. */
    val opened: WallSpot?,
    /** When the plan changes to how it is after the action, or null when that is as the survivor goes through a door. */
    val changes: Int?,
    /** What the player notices, in order. */
    val beats: List<Beat>,
    val ripples: List<Ripple>,
    /** Until then a tap finishes the motion. What goes on after it, such as footprints that fade, never holds up a tap. */
    val busy: Int,
    /** When health gets low, which it was not before. */
    val weakens: Int?,
    val loot: List<Loot>,
    val digs: List<Dig> = emptyList(),
    val kinds: Map<EnemyId, EnemyKind> = emptyMap(),
    /** The rule of the building it is in. */
    val building: FeatureType? = null,
) {
    /** How many turns are over. */
    fun turnsOver(now: Int): Int = strokes.count { it.end <= now }

    /** How many strokes are drawn, with the one being drawn as a part. */
    fun drawn(now: Int): Float = strokes.sumOf { share(now, it.start, it.end - it.start).toDouble() }.toFloat()

    /** How red the edge of the screen is after a hit. */
    fun flash(now: Int): Float = beats.filter { it.event.wounds() > 0 && it.at <= now }.maxOfOrNull { 1 - share(now, it.at, Ms.FLASH) } ?: 0f

    fun damageTaken(now: Int): Int = beats.filter { it.at <= now }.sumOf { it.event.wounds() }

    fun energySpent(now: Int): Int = beats.filter { it.at <= now }.sumOf { (it.event as? GameEvent.EnergySpent)?.energy ?: 0 }
}

/** The health it takes, whoever did it. */
internal fun GameEvent.wounds(): Int = when (this) {
    is GameEvent.SurvivorHurt -> damage
    is GameEvent.EnergySpent -> health
    else -> 0
}

/** How much of [length] is over, from 0 to 1. */
internal fun share(now: Int, start: Int, length: Int) = if (length <= 0) (if (now >= start) 1f else 0f) else ((now.toLong() - start).toFloat() / length).coerceIn(0f, 1f)

/** What stays visible of earlier actions, although the game itself has no use for it. */
data class Traces(
    /** The door the survivor last came through. They stand with their back to it. */
    val cameBy: WallSpot? = null,
    /** Everything spilled in this building, oldest first. */
    val stains: List<Stain> = emptyList(),
    /** Where the survivor has been. A light shows other rooms too. */
    val visited: Set<RoomId> = emptySet(),
)

/** Where [enemy] stood on [plan], or the survivor when that is null. [size] is in squares. Each looks different by [seed]. */
class Stain(val plan: PlanView, val enemy: EnemyId?, val size: Float, val seed: Int)

/** What leaves a stain. They are in the same order as [Traces.stains]. */
internal fun GameEvent.stains() = (this is GameEvent.EnemyHurt && damage > 0) || this is GameEvent.EnemyDied || this is GameEvent.SurvivorHurt

/** What an action leaves on the floor plan. Nothing of the last building comes along to the next. */
internal fun Traces.after(before: GameState, step: Step, from: PlanView, to: PlanView): Traces {
    val raid = step.state.raid
    if (raid.building.id != before.raid.building.id) return Traces(raid.building.passages.first { it.id == raid.building.frontDoor }.spot)
    val new = step.events.filter { it.stains() }.mapIndexed { index, event ->
        val seed = stains.size + index
        when (event) {
            is GameEvent.EnemyHurt -> Stain(from, event.enemy, 0.12f, seed)
            is GameEvent.EnemyDied -> Stain(from, event.enemy, if (before.raid.enemies.any { it.id == event.enemy && it.kind == EnemyKind.BLOATER }) 0.6f else 0.3f, seed)
            else -> Stain(to, null, 0.13f, seed)
        }
    }
    val moved = step.events.filterIsInstance<GameEvent.SurvivorMoved>().lastOrNull()
    return Traces(if (moved == null) cameBy else raid.building.passages.first { it.id == moved.through }.spot, stains + new, visited + raid.room)
}

/** Null when there is nothing to see. [noise] is what the action itself makes. */
internal fun motionOf(before: GameState, plan: PlanView, traces: Traces, action: GameAction, noise: Int, step: Step, building: FeatureType, name: (ItemStack) -> String): Motion? {
    if (step.state.raid.building.id != before.raid.building.id) return null
    val made = MotionMaker(before, action, noise, step, name).make(plan, traces).copy(building = building)
    return made.takeIf { it.busy > 0 }
}

/**
 * Puts every event at a moment. The engine does the action first and then lets the turns pass, but on the screen it takes
 * as long as it does in the game. So its result comes after the last stroke, and what happened on a turn comes after that turn's stroke.
 */
private class MotionMaker(before: GameState, private val action: GameAction, private val noise: Int, step: Step, private val name: (ItemStack) -> String) {
    private val after = step.state.raid
    private val healthBefore = before.survivor.health
    private val events = step.events
    private val rooms = after.building.rooms.associateBy { it.id }
    private val ways = after.building.passages.associateBy { it.id }
    private val inSight = after.inSight()
    private val shownBefore = before.raid.inSight().let { rooms -> before.raid.enemies.filter { it.room in rooms } }.map { it.id }
    private val places = (before.raid.enemies + after.enemies).associate { it.id to it.room }

    private val kinds = (before.raid.enemies + after.enemies).associate { it.id to it.kind }

    /** What the action did at once, and then what happened on each turn. */
    private val atOnce = events.takeWhile { it !is GameEvent.TurnPassed }
    private val turns: List<List<GameEvent>>

    /** What the noise of the action did, after everything else. */
    private val noiseMade: List<GameEvent>

    init {
        val passed = buildList {
            for (event in events.drop(atOnce.size)) {
                if (event is GameEvent.TurnPassed) add(mutableListOf<GameEvent>()) else (last() as MutableList<GameEvent>) += event
            }
        }
        val last = passed.lastOrNull().orEmpty()
        // A lure makes its own noise in the middle of a turn, and so does a screamer.
        val own = last.indices.lastOrNull { last[it] is GameEvent.NoiseChanged && last.getOrNull(it - 1).let { cause -> cause !is GameEvent.LureWentOff && cause !is GameEvent.EnemyScreamed && cause !is GameEvent.AlarmRang } }
        noiseMade = if (own == null) emptyList() else last.drop(own)
        turns = passed.dropLast(1) + listOfNotNull(passed.lastOrNull()?.dropLast(noiseMade.size))
    }

    private val strokes = mutableListOf<Stroke>()
    private val survivor = mutableListOf<Leg>()
    private val dead = mutableMapOf<EnemyId, MutableList<Leg>>()
    private val beats = mutableListOf<Beat>()
    private val ripples = mutableListOf<Ripple>()
    private val loot = mutableListOf<Loot>()
    private val digs = mutableListOf<Dig>()

    /** Nobody turns their back on the dead. So with them in the room, a search happens on the spot. */
    private var alone = before.raid.enemies.none { it.room == before.raid.room }
    private val finds = ArrayDeque(if (action is GameAction.Search || action is GameAction.OpenPrize) events.filterIsInstance<GameEvent.ItemFound>() else emptyList())

    /** The turn that is passing. */
    private var turn: Int? = null

    /** The rooms each of the dead still has to go through. The last one is where it stands in the end. */
    private val stepsLeft = events.mapNotNull { it.walker() }.groupingBy { it }.eachCount().toMutableMap()

    private val moved = atOnce.filterIsInstance<GameEvent.SurvivorMoved>().firstOrNull()
    private val door: PassageId? = when (action) {
        is GameAction.ForceDoor -> action.door
        is GameAction.BreakWindow -> action.window
        is GameAction.UnlockDoor -> action.door
        is GameAction.Craft -> action.door
        is GameAction.TakeDownBoards -> action.door
        is GameAction.SlipPast -> action.through
        is GameAction.SprintPast -> action.through
        is GameAction.Leave -> atOnce.filterIsInstance<GameEvent.SurvivorLeft>().firstOrNull()?.through
        else -> null
    }

    private val leaves = atOnce.any { it is GameEvent.SurvivorLeft }

    /** Where the survivor is after the last leg. */
    private val stands get() = survivor.lastOrNull()?.path?.last() ?: Point.Start

    fun make(plan: PlanView, traces: Traces): Motion {
        var now = 0
        turns.forEachIndexed { index, events ->
            val start = now
            now = when {
                moved != null -> walk(moved, index, now)
                working -> work(index, now)
                index == 0 -> act()
                else -> now + Ms.HANDY
            }
            strokes += Stroke(start, now)
            if (index == turns.lastIndex && working) {
                if (stands != Point.Start) go(now, if (digs.isEmpty()) Ms.STEP else Ms.STROLL, Point.End)
                atOnce.filter { it !is GameEvent.ItemFound && it !is GameEvent.EnemyWoke }.forEach { beat(now, it) }
            }
            // What was found here, but for the last place, which has all that is left.
            if (digs.lastOrNull()?.stop == index && index < turns.lastIndex && finds.isNotEmpty()) find(maxOf(now, found), finds.removeFirst())
            turn = index
            now = pass(events, now)
            turn = null
            if (events.any { (it as? GameEvent.EnemyAppeared)?.room == after.room || (it as? GameEvent.EnemyMoved)?.to == after.room }) alone = false
        }
        if (noiseMade.isNotEmpty()) {
            noiseMade.forEach { beat(now, it) }
            if (noiseMade.any { it is GameEvent.NoiseThresholdCrossed }) now += Ms.CROSS
        }
        // Loot comes last, one thing at a time.
        now = maxOf(now, found)
        for (find in finds) now = find(now, find)
        now = maxOf(now, survivor.lastOrNull()?.end ?: 0)

        beats.sortBy { it.at }
        val changes = beats.firstOrNull { it.event.redraws() }?.at ?: now
        val opened = if (atOnce.any { it is GameEvent.RoomSeen }) moved?.let { ways.getValue(it.through).spot } else null
        return Motion(action, plan, traces, strokes, working, survivor, dead, opened, if (moved == null && !leaves) changes else null, beats, ripples, busy = now, weakens(), loot, digs, kinds)
    }

    /** When the last find is in the pack. */
    private var found = 0

    private fun find(at: Int, event: GameEvent.ItemFound): Int {
        beats += Beat(at, event, turn = null, far = false)
        loot += Loot(at, event.found.item, name(event.found), digs.lastOrNull()?.stop)
        found = at + Ms.FIND + Ms.STOW
        return found
    }

    private fun weakens(): Int? {
        var health = healthBefore
        for (beat in beats) {
            val event = beat.event
            if (event is GameEvent.SurvivorRestored) health += event.health
            if (event.wounds() > 0) {
                val was = health
                health -= event.wounds()
                if (was > LOW && health in 1..LOW) return beat.at
            }
        }
        return null
    }

    /** Anything that takes a while in one place, and has its result at the end. */
    private val working = when (action) {
        is GameAction.Search, is GameAction.LieLow, is GameAction.OpenPrize, is GameAction.Craft, is GameAction.TakeDownBoards, is GameAction.UseItem,
        is GameAction.HoldItem, is GameAction.WearItem, is GameAction.TakeOffItem, is GameAction.TakeItem,
        -> true
        is GameAction.UseFeature -> atOnce.none { it is GameEvent.RoomBurned }
        else -> false
    }

    private fun work(turn: Int, start: Int): Int {
        if (turn == 0) {
            ripple(start)
            // A search wakes whoever sleeps in the room as soon as it starts.
            atOnce.filterIsInstance<GameEvent.EnemyWoke>().forEach { beat(start, it) }
            if (door != null) go(start, Ms.STEP, atDoor(door, 0.9f))
        }
        if (action is GameAction.Search && alone) {
            go(start, Ms.STROLL, Point.Near(turn))
            digs += Dig(start + Ms.STROLL, turn)
            return start + Ms.STROLL + Ms.DIG
        }
        val length = when {
            action is GameAction.Search && turns.size == 1 -> Ms.FAST
            action is GameAction.Search || turns.size > 1 -> Ms.WORK
            else -> Ms.HANDY
        }
        return start + length
    }

    /** Anything that is over in one go: a blow, a door that gives way, or a way that is not free. */
    private fun act(): Int = if (leaves) leave() else when (action) {
        // One that is shoved out stumbles through the door.
        is GameAction.Shove -> happens(Ms.LUNGE).let { at -> maxOf(at + Ms.HIT, atOnce.filter { it.walker() != null }.ifEmpty { null }?.let { pass(it, at) } ?: 0) }
        is GameAction.Strike, is GameAction.Shoot -> happens(Ms.LUNGE) + Ms.HIT + if (atOnce.any { it is GameEvent.SurvivorDied }) Ms.LAMP_OUT else 0
        is GameAction.ForceDoor, is GameAction.BreakWindow -> {
            go(0, Ms.TO_DOOR, atDoor(door!!, 0.9f))
            val slam = happens(Ms.TO_DOOR + Ms.SWING)
            go(slam + Ms.SLAM - Ms.STEP, Ms.STEP, Point.End)
            slam + Ms.SLAM
        }
        is GameAction.UnlockDoor -> {
            go(0, Ms.TO_DOOR, atDoor(door!!, 0.9f))
            val turned = happens(Ms.TO_DOOR + Ms.SWING)
            go(turned, Ms.STEP, Point.End)
            turned + Ms.STEP
        }
        is GameAction.UseFeature -> happens(Ms.LUNGE) + Ms.HIT
        is GameAction.SlipPast -> {
            // There and back, and nothing gained.
            go(0, Ms.HIT / 2, atDoor(door!!, 0.35f))
            go(Ms.HIT / 2, Ms.HIT / 2, Point.End)
            // Whoever comes in by that door does it afterwards.
            pass(atOnce, happens(Ms.HIT / 2) + Ms.HIT / 2)
        }
        else -> 0
    }

    private fun leave(): Int {
        val (near, far) = ways.getValue(door!!).sides(after.room)
        ripple(0)
        atOnce.forEach { beat(if (it is GameEvent.SurvivorLeft) Ms.OUTSIDE else 0, it) }
        survivor += Leg(0, Ms.LEAVE, listOf(Point.Start, near, far))
        return Ms.LEAVE
    }

    /** The result of the action, with its noise. */
    private fun happens(at: Int): Int {
        ripple(at)
        atOnce.filter { it.walker() == null }.forEach { beat(at, it) }
        return at
    }

    private fun atDoor(door: PassageId, share: Float) = Point.Part(Point.Start, ways.getValue(door).sides(after.room).first, share)

    private fun go(start: Int, length: Int, to: Point) {
        survivor += Leg(start, length, listOf(stands, to))
    }

    private fun ripple(at: Int) {
        if (noise > 0) ripples += Ripple(at, noise, room = null)
    }

    /** The turn is over, and now the others move. Blows come one after another, and then everybody walks at the same time. */
    private fun pass(events: List<GameEvent>, start: Int): Int {
        var now = start
        for (event in events) {
            when (event) {
                is GameEvent.SurvivorHurt, is GameEvent.EnemyMissed -> {
                    beat(now + Ms.LUNGE, event)
                    now += Ms.LUNGE + Ms.HIT
                }
                is GameEvent.BoardsStruck -> {
                    beat(now, event)
                    now += Ms.HIT
                }
                is GameEvent.SurvivorDied -> {
                    beat(now, event)
                    now += Ms.LAMP_OUT
                }
                else -> Unit
            }
        }
        val rest = events.filter { it !is GameEvent.SurvivorHurt && it !is GameEvent.EnemyMissed && it !is GameEvent.BoardsStruck && it !is GameEvent.SurvivorDied }
        rest.forEachIndexed { index, event ->
            beat(now, event)
            val lure = rest.getOrNull(index - 1) as? GameEvent.LureWentOff
            val scream = rest.getOrNull(index - 1) is GameEvent.EnemyScreamed
            val alarm = rest.getOrNull(index - 1) as? GameEvent.AlarmRang
            if (event is GameEvent.NoiseChanged && alarm != null) ripples += Ripple(now, event.to - event.from, rooms.getValue(alarm.room).area)
            if (event is GameEvent.NoiseChanged && scream) ripples += Ripple(now, event.to - event.from, rooms.getValue(after.room).area)
            if (event is GameEvent.NoiseChanged && lure != null) ripples += Ripple(now, event.to - event.from, rooms.getValue(lure.room).area)
        }
        // Not any, which stops at the first and would leave the others standing.
        return if (rest.count { walks(it, now) } > 0) now + Ms.DEAD_WALK else now
    }

    private fun beat(at: Int, event: GameEvent) {
        if (isNoticed(event)) beats += Beat(at, event, turn, far = room(event).let { it != null && it != after.room })
    }

    private fun isNoticed(event: GameEvent): Boolean = when (event) {
        is GameEvent.EnemyMoved -> event.from in inSight || event.to in inSight
        is GameEvent.EnemyRecovered, is GameEvent.ArrivalReached -> false
        // Pounding is heard through the whole building, and the survivor put up the boards.
        is GameEvent.BoardsStruck -> true
        else -> room(event)?.let { it in inSight } ?: true
    }

    /** Where it happened, if that is anywhere in particular. */
    private fun room(event: GameEvent): RoomId? = when (event) {
        is GameEvent.EnemyMoved -> event.to
        is GameEvent.EnemyAppeared -> event.room
        is GameEvent.EnemyWoke -> places.getValue(event.enemy)
        is GameEvent.LureWentOff -> event.room
        is GameEvent.AlarmRang -> event.room
        is GameEvent.RoomBurned -> event.room
        is GameEvent.EnemyFreed -> event.room
        is GameEvent.DoorChanged -> nearestSide(event.door)
        is GameEvent.DoorShut -> nearestSide(event.door)
        is GameEvent.WindowBroken -> nearestSide(event.window)
        is GameEvent.BoardsStruck -> nearestSide(event.door)
        else -> null
    }

    private fun nearestSide(way: PassageId): RoomId = ways.getValue(way).let { if (it.to == after.room) after.room else it.from }

    /** The floor plan looks different after it. */
    private fun GameEvent.redraws() = when (this) {
        is GameEvent.RoomSearched, is GameEvent.PrizeOpened, is GameEvent.FeatureUsed, is GameEvent.DoorChanged, is GameEvent.DoorShut, is GameEvent.WindowBroken, is GameEvent.Crafted, is GameEvent.BoardsTakenDown -> true
        is GameEvent.BoardsStruck -> left == 0
        else -> false
    }

    /** The engine puts the survivor in the next room at once, so they are through the door on the first turn. */
    private fun walk(moved: GameEvent.SurvivorMoved, turn: Int, start: Int): Int {
        val length = if (action is GameAction.Move && action.pace == Pace.SNEAK) Ms.SNEAK else Ms.WALK
        val (near, far) = ways.getValue(moved.through).sides(moved.from)
        if (turn == 0) happens(start)
        fun part(turn: Int) = Point.Part(far, Point.End, turn / (turns.size - 1f))
        survivor += when {
            turns.size == 1 -> Leg(start, length, listOf(Point.Start, near, far, Point.End))
            turn == 0 -> Leg(start, length, listOf(Point.Start, near, far), eased = false)
            else -> Leg(start, length, listOf(part(turn - 1), part(turn)), eased = false)
        }
        return start + length
    }

    /** True when the player gets to see somebody walk. */
    private fun walks(event: GameEvent, start: Int): Boolean = when (event) {
        is GameEvent.EnemyMoved -> deadWalks(event.enemy, event.from, event.to, event.through, start)
        is GameEvent.EnemyAppeared -> deadWalks(event.enemy, null, event.room, event.through, start)
        else -> false
    }

    private fun deadWalks(id: EnemyId, from: RoomId?, to: RoomId, through: PassageId, start: Int): Boolean {
        val left = stepsLeft.getValue(id) - 1
        stepsLeft[id] = left
        val fromSeen = from in inSight
        val toSeen = to in inSight
        if (!fromSeen && !toSeen) return false
        val legs = dead.getOrPut(id) { mutableListOf() }
        val (far, near) = ways.getValue(through).sides(to).let { it.second to it.first }
        val path = buildList {
            if (fromSeen) add(legs.lastOrNull()?.path?.last() ?: if (id in shownBefore) Point.Start else Point.Middle(rooms.getValue(checkNotNull(from)).area))
            add(far)
            add(near)
            if (toSeen) add(if (left == 0) Point.End else Point.Middle(rooms.getValue(to).area))
        }
        legs += Leg(start, Ms.DEAD_WALK, path)
        return true
    }

    /** The doorway on the side of [room], and then on the other side. */
    private fun Passage.sides(room: RoomId) = (from == room).let {
        // A hatch lies in the floor of both rooms, so nobody goes through the wall.
        if (rooms[to]?.under != null) Point.Door(spot, true) to Point.Door(spot, true) else Point.Door(spot, it) to Point.Door(spot, !it)
    }

    private fun GameEvent.walker(): EnemyId? = when (this) {
        is GameEvent.EnemyMoved -> enemy
        is GameEvent.EnemyAppeared -> enemy
        else -> null
    }
}
