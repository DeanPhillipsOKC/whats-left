package dev.whatsleft.app.raid

import dev.whatsleft.engine.Step
import dev.whatsleft.model.Area
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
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

    data class Part(val from: Point, val to: Point, val share: Float) : Point
}

/** One stretch of walking, along [path] from the first place to the last. */
data class Leg(val start: Int, val length: Int, val path: List<Point>, val eased: Boolean = true) {
    val end get() = start + length
}

/**
 * What one action looked like, from the events the engine gave. It is a picture of what is already decided, so
 * skipping it changes nothing. Whatever happens in unseen rooms is left out.
 */
data class Motion(
    val before: PlanView,
    val tracesBefore: Traces,
    val survivor: List<Leg>,
    val dead: Map<EnemyId, List<Leg>>,
    /** The door through which a room was seen for the first time. */
    val opened: WallSpot?,
    /** Until then a tap finishes the motion. What goes on after it, such as footprints that fade, never holds up a tap. */
    val busy: Int,
)

/** What stays visible of earlier actions, although the game itself has no use for it. */
data class Traces(
    /** The door the survivor last came through. They stand with their back to it. */
    val cameBy: WallSpot? = null,
)

/** What an action leaves on the floor plan. Nothing of the last building comes along to the next. */
internal fun Traces.after(before: GameState, step: Step): Traces {
    val raid = step.state.raid
    if (raid.building.id != before.raid.building.id) return Traces(raid.building.passages.first { it.id == raid.building.frontDoor }.spot)
    val moved = step.events.filterIsInstance<GameEvent.SurvivorMoved>().lastOrNull() ?: return this
    return copy(cameBy = raid.building.passages.first { it.id == moved.through }.spot)
}

/** Null when nothing on the plan moves. */
internal fun motionOf(before: GameState, plan: PlanView, traces: Traces, action: GameAction, step: Step): Motion? {
    if (step.state.raid.building.id != before.raid.building.id) return null
    val made = MotionMaker(before, action, step).make(plan, traces)
    return made.takeIf { it.busy > 0 }
}

private class MotionMaker(before: GameState, private val action: GameAction, step: Step) {
    private val after = step.state.raid
    private val rooms = after.building.rooms.associateBy { it.id }
    private val ways = after.building.passages.associateBy { it.id }
    private val shownBefore = before.raid.enemies.filter { enemy -> before.raid.building.rooms.any { it.id == enemy.room && it.seen } }.map { it.id }

    /** What the action did at once, and then what happened on each turn. */
    private val atOnce = step.events.takeWhile { it !is GameEvent.TurnPassed }
    private val turns: List<List<GameEvent>> = buildList {
        for (event in step.events.drop(atOnce.size)) {
            if (event is GameEvent.TurnPassed) add(mutableListOf<GameEvent>()) else (last() as MutableList<GameEvent>) += event
        }
    }

    private val survivor = mutableListOf<Leg>()
    private val dead = mutableMapOf<EnemyId, MutableList<Leg>>()

    /** The rooms each of the dead still has to go through. The last one is where it stands in the end. */
    private val stepsLeft = step.events.mapNotNull { it.walker() }.groupingBy { it }.eachCount().toMutableMap()

    fun make(plan: PlanView, traces: Traces): Motion {
        val moved = atOnce.filterIsInstance<GameEvent.SurvivorMoved>().firstOrNull()
        var now = 0
        turns.forEachIndexed { index, events ->
            if (moved != null) {
                val length = if (sneaks) Ms.SNEAK else Ms.WALK
                survivor += walk(moved, index, now, length)
                now += length
            }
            // The turn has passed, and now the others move.
            if (events.count { show(it, now) } > 0) now += Ms.DEAD_WALK
        }
        val opened = if (atOnce.any { it is GameEvent.RoomSeen }) moved?.let { ways.getValue(it.through).spot } else null
        return Motion(plan, traces, survivor, dead, opened, busy = now)
    }

    private val sneaks = action is GameAction.Move && action.pace == Pace.SNEAK

    /** The engine puts the survivor in the next room at once, so they are through the door on the first turn. */
    private fun walk(moved: GameEvent.SurvivorMoved, turn: Int, start: Int, length: Int): Leg {
        val (near, far) = ways.getValue(moved.through).sides(moved.from)
        if (turns.size == 1) return Leg(start, length, listOf(Point.Start, near, far, Point.End))
        if (turn == 0) return Leg(start, length, listOf(Point.Start, near, far), eased = false)
        fun part(turn: Int) = Point.Part(far, Point.End, turn / (turns.size - 1f))
        return Leg(start, length, listOf(part(turn - 1), part(turn)), eased = false)
    }

    /** True when the player gets to see [event]. */
    private fun show(event: GameEvent, start: Int): Boolean = when (event) {
        is GameEvent.EnemyMoved -> deadWalks(event.enemy, event.from, event.to, event.through, start)
        is GameEvent.EnemyAppeared -> deadWalks(event.enemy, null, event.room, event.through, start)
        else -> false
    }

    private fun deadWalks(id: EnemyId, from: RoomId?, to: RoomId, through: PassageId, start: Int): Boolean {
        val left = stepsLeft.getValue(id) - 1
        stepsLeft[id] = left
        val fromSeen = from != null && rooms.getValue(from).seen
        val toSeen = rooms.getValue(to).seen
        if (!fromSeen && !toSeen) return false
        val legs = dead.getOrPut(id) { mutableListOf() }
        val (far, near) = ways.getValue(through).sides(to).let { it.second to it.first }
        val path = buildList {
            if (fromSeen) add(legs.lastOrNull()?.path?.last() ?: if (id in shownBefore) Point.Start else Point.Middle(rooms.getValue(from).area))
            add(far)
            add(near)
            if (toSeen) add(if (left == 0) Point.End else Point.Middle(rooms.getValue(to).area))
        }
        legs += Leg(start, Ms.DEAD_WALK, path)
        return true
    }

    /** The doorway on the side of [room], and then on the other side. */
    private fun Passage.sides(room: RoomId) = (from == room).let { Point.Door(spot, it) to Point.Door(spot, !it) }

    private fun GameEvent.walker(): EnemyId? = when (this) {
        is GameEvent.EnemyMoved -> enemy
        is GameEvent.EnemyAppeared -> enemy
        else -> null
    }
}
