package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.model.Area
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.WallSpot
import kotlin.math.PI
import kotlin.math.atan2

/** Later than any motion, which leaves everything as it is while nothing moves. */
internal const val AT_REST = Int.MAX_VALUE

/** How somebody stands at one moment. [angle] is where they face, in radians, with 0 to the right. */
internal data class Pose(val at: Offset, val radius: Float, val angle: Float, val alpha: Float)

internal data class DeadPose(val enemy: PlanEnemy, val pose: Pose)

internal data class Print(val at: Offset, val angle: Float, val left: Boolean, val time: Int)

/**
 * Where everybody is at any moment of a motion. All of it is worked out once, and asking for a moment is cheap,
 * because that happens on every frame. At [AT_REST] it is exactly the still picture.
 */
internal class Stage(
    private val before: PlanLayout,
    private val after: PlanLayout,
    traces: Traces,
    private val motion: Motion?,
    private val dp: Float,
) {
    private val survivorRest = after.survivorPose(traces)
    private val survivorTrack = Track(
        before.survivorPose(motion?.tracesBefore ?: traces), survivorRest, motion?.survivor.orEmpty(), shifts = true,
    )
    private val dead: List<DeadTrack>

    /** When the plan becomes how it is after the action. On a walk, that is when the survivor is through the door. */
    val crossing: Int = if (motion == null) 0 else motion.changes ?: survivorTrack.timeAt(leg = 0, corner = 1)

    /** Nobody leaves a trail while they search a room. */
    val prints: List<Print> = if (motion?.changes == null) survivorTrack.prints() else emptyList()

    /** The last moment at which anything still changes. */
    val length: Int = if (motion == null) 0 else maxOf(
        maxOf(motion.busy, motion.beats.maxOfOrNull { it.at + Ms.DIE } ?: 0),
        if (motion.opened == null) 0 else crossing + Ms.SOAK,
        if (prints.isEmpty()) 0 else prints.last().time + Ms.PRINT,
    )

    init {
        val old = before.dead.associateBy { it.enemy.id }
        val new = after.dead.associateBy { it.enemy.id }
        dead = if (motion == null) {
            new.values.map { DeadTrack(it.enemy, null, 0, after.pose(it).let { pose -> Track(pose, pose, emptyList(), shifts = false) }, null, null, FADE) }
        } else {
            val died = motion.beats.mapNotNull { beat -> (beat.event as? GameEvent.EnemyDied)?.let { it.enemy to beat.at + Ms.DIE } }.toMap()
            val woke = motion.beats.mapNotNull { beat -> (beat.event as? GameEvent.EnemyWoke)?.let { it.enemy to beat.at + Ms.CROSS } }.toMap()
            (old.keys + new.keys + motion.dead.keys).mapNotNull { id ->
                val legs = motion.dead[id].orEmpty()
                val from = old[id]
                val to = new[id]
                val known = to ?: from ?: return@mapNotNull null
                val pose = after.pose(known)
                DeadTrack(
                    known.enemy,
                    // Asleep until something wakes it, and not from the start.
                    from?.enemy?.takeIf { id in woke }, woke[id] ?: 0,
                    Track(from?.let(before::pose) ?: pose, to?.let(after::pose) ?: pose, legs, shifts = from != null && to != null),
                    // One in a room just entered comes into view with that room.
                    appears = if (from != null) null else legs.firstOrNull()?.start ?: crossing,
                    leaves = if (to != null) null else died[id] ?: legs.lastOrNull()?.end ?: crossing,
                    fades = if (id in died) Ms.DIE else FADE,
                )
            }
        }
    }

    fun survivor(now: Int): Pose = survivorTrack.at(now)

    fun dead(now: Int): List<DeadPose> = dead.mapNotNull { it.at(now) }

    /** How far the new plan has soaked in from [Motion.opened], from 0 to 1. Without a new room it is there at once. */
    fun soaked(now: Int): Float = when {
        motion == null || now >= length -> 1f
        now < crossing -> 0f
        motion.opened == null -> 1f
        else -> ease(share(now, crossing, Ms.SOAK))
    }

    /** How bright the lamp is in each room that it lights. */
    fun lamp(now: Int): List<Pair<Area, Float>> {
        val here = after.here to share(now, crossing, Ms.LAMP)
        return if (before.here == after.here) listOf(after.here to 1f) else listOf(before.here to 1 - here.second, here)
    }

    private inner class DeadTrack(
        val enemy: PlanEnemy, val asleep: PlanEnemy?, val wakes: Int, val track: Track, val appears: Int?, val leaves: Int?, val fades: Int,
    ) {
        fun at(now: Int): DeadPose? {
            val shown = (if (appears == null) 1f else share(now, appears, FADE)) * if (leaves == null) 1f else 1 - share(now, leaves - fades, fades)
            return if (shown <= 0f) null else DeadPose(if (asleep != null && now < wakes) asleep else enemy, track.at(now).copy(alpha = shown))
        }
    }

    /** With [shifts], somebody who has to make room without walking slides over. */
    private inner class Track(private val from: Pose, private val to: Pose, legs: List<Leg>, private val shifts: Boolean) {
        private val lines = legs.map { leg -> Line(leg, leg.path.map { it.place(from.at, to.at) }) }

        fun at(now: Int): Pose {
            val busy = motion?.busy ?: 0
            if (now >= busy) return to
            val line = lines.lastOrNull { it.leg.start <= now }
            val radius = mix(from.radius, to.radius, share(now, 0, busy))
            if (line == null) {
                if (lines.isNotEmpty() || !shifts) return from
                val moved = ease(share(now, busy - SHIFT, SHIFT))
                return Pose(between(from.at, to.at, moved), radius, turn(from.angle, to.angle, moved), 1f)
            }
            val (at, angle) = line.at(now)
            val rest = if (line === lines.last() && line.leg.path.last() == Point.End) share(now, line.leg.end - Ms.TURN, Ms.TURN) else 0f
            return Pose(at, radius, turn(angle, to.angle, rest), 1f)
        }

        fun timeAt(leg: Int, corner: Int): Int = lines[leg].timeAt(corner)

        fun prints(): List<Print> = lines.flatMap { it.prints() }.mapIndexed { index, print -> print.copy(left = index % 2 == 0) }

        private fun Point.place(from: Offset, to: Offset): Offset = when (this) {
            Point.Start -> from
            Point.End -> to
            is Point.Door -> after.middle(spot) + spot.inward() * ((if (inside) 1 else -1) * after.square * 0.2f)
            is Point.Middle -> after.screen(room).center
            is Point.Near -> after.besideFurniture.let { it[number % it.size] }
            is Point.Part -> between(this.from.place(from, to), this.to.place(from, to), share)
        }
    }

    private inner class Line(val leg: Leg, val points: List<Offset>) {
        private val lengths = points.zipWithNext { one, other -> (other - one).getDistance() }
        private val whole = lengths.sum()

        fun at(now: Int): Pair<Offset, Float> {
            val share = share(now, leg.start, leg.length)
            return along((if (leg.eased) ease(share) else share) * whole)
        }

        private fun along(distance: Float): Pair<Offset, Float> {
            var left = distance
            var index = 0
            while (index < lengths.lastIndex && left > lengths[index]) left -= lengths[index++]
            val (from, to) = points[index] to points[index + 1]
            // Too short a stretch has no direction of its own.
            val far = if (whole < 1f) points.last() - points.first() else to - from
            return between(from, to, if (lengths[index] == 0f) 1f else (left / lengths[index]).coerceAtMost(1f)) to atan2(far.y, far.x)
        }

        fun timeAt(corner: Int): Int = timeAfter(lengths.take(corner).sum())

        private fun timeAfter(distance: Float): Int = (leg.start..leg.end).firstOrNull { now ->
            val share = share(now, leg.start, leg.length)
            (if (leg.eased) ease(share) else share) * whole >= distance
        } ?: leg.end

        fun prints(): List<Print> {
            val pace = PRINT_GAP * dp
            return (1..(whole / pace).toInt()).map { step -> along(step * pace).let { (at, angle) -> Print(at, angle, true, timeAfter(step * pace)) } }
        }
    }

    private companion object {
        const val FADE = 120
        const val SHIFT = 200
        const val PRINT_GAP = 11

        fun mix(from: Float, to: Float, share: Float) = from + (to - from) * share

        /** The short way round. */
        fun turn(from: Float, to: Float, share: Float): Float {
            var by = (to - from) % (2 * PI).toFloat()
            if (by > PI) by -= (2 * PI).toFloat()
            if (by < -PI) by += (2 * PI).toFloat()
            return from + by * share
        }
    }
}

/** Slow, fast, slow. */
internal fun ease(share: Float) = if (share < 0.5f) 2 * share * share else 1 - 2 * (1 - share) * (1 - share)

internal fun Offset.angleTo(other: Offset) = atan2(other.y - y, other.x - x)

/** Facing the nearest of the dead that is up and in the room, or else with their back to the door they came by. */
internal fun PlanLayout.survivorPose(traces: Traces): Pose {
    val (at, radius) = survivor
    val threat = dead.filter { it.enemy.awake && it.enemy.room == here }.minByOrNull { (it.at - at).getDistanceSquared() }
    val away = traces.cameBy?.let { spot ->
        // The spot belongs to one of the two rooms, and the survivor can be in the other.
        val inward = spot.inward()
        if (isInside(spot)) inward else inward * -1f
    } ?: Offset(0f, -1f)
    return Pose(at, radius, if (threat != null) at.angleTo(threat.at) else Offset.Zero.angleTo(away), 1f)
}

private fun PlanLayout.isInside(spot: WallSpot) = spot.x in here.x until here.x + here.width && spot.y in here.y until here.y + here.height

/** Facing the way they go, or the survivor. Those asleep lie as they fell. */
internal fun PlanLayout.pose(dead: DeadSpot): Pose {
    val heading = dead.enemy.heading
    val angle = when {
        !dead.enemy.awake -> Hand(dead.enemy.id.value * 97 + 5).share() * 2 * PI.toFloat()
        heading != null -> dead.at.angleTo(middle(heading))
        else -> dead.at.angleTo(survivor.first)
    }
    return Pose(dead.at, dead.radius, angle, 1f)
}
