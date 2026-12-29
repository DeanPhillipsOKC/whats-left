package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.combat.CombatAction
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.Area
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.WallSpot
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Later than any motion, which leaves everything as it is while nothing moves. */
internal const val AT_REST = Int.MAX_VALUE

/** How somebody stands at one moment. [angle] is where they face, in radians, with 0 to the right. [reach] is how far they stretch out their arms. */
internal data class Pose(val at: Offset, val radius: Float, val angle: Float, val alpha: Float, val reach: Float = 0f, /** From 0 to 1 while they dig through something. */ val dig: Float = 0f)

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
            val died = motion.beats.mapNotNull { beat -> (beat.event as? CombatEvent.EnemyDied)?.let { it.enemy to beat.at + Ms.DIE } }.toMap()
            val woke = motion.beats.mapNotNull { beat -> (beat.event as? CombatEvent.EnemyWoke)?.let { it.enemy to beat.at + Ms.CROSS } }.toMap()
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

    fun survivor(now: Int): Pose {
        val pose = survivorTrack.at(now).let { if (after.fate == Fate.OUT) it.copy(alpha = 1 - share(now, Ms.OUTSIDE, Ms.LEAVE - Ms.OUTSIDE).since(motion)) else it }
        if (motion == null || now == AT_REST) return pose
        digging(now)?.let { (stop, passed) ->
            val turned = share(now, motion.digs.first { it.stop == stop }.start, Ms.TURN)
            return pose.copy(angle = turn(pose.angle, pose.at.angleTo(after.stops[stop % after.stops.size].target), turned), dig = passed)
        }
        var (at, reach) = pose.at to 0f
        for (beat in motion.beats) {
            val attack = beat.attack()
            val out = lunge(now, beat.at)
            if (attack != null && out > 0f) {
                val target = deadAt(attack.target, now) ?: continue
                // A gun kicks back.
                at += if (attack.shot) (pose.at - target.at).unit() * (4 * dp * out) else (target.at - pose.at) * (0.28f * out)
                if (!attack.shot) reach += 6 * out
            }
            // Out of the way, just in time.
            (beat.event as? CombatEvent.EnemyMissed)?.let { miss ->
                val from = deadAt(miss.by, now) ?: return@let
                at += (pose.at - from.at).unit().sideways() * (KNOCK * dp * sin(share(now, beat.at - Ms.HIT / 3, Ms.HIT) * PI.toFloat()))
            }
            if (beat.turn == null && (beat.event is RaidEvent.DoorChanged || beat.event is RaidEvent.WindowBroken) && motion.action !is RaidAction.UnlockDoor) {
                at += Offset(cos(pose.angle), sin(pose.angle)) * (swing(now - beat.at) * dp)
            }
        }
        return pose.copy(at = at, reach = reach)
    }

    private fun digging(now: Int): Pair<Int, Float>? =
        motion?.digs?.firstOrNull { now >= it.start && now < it.start + Ms.DIG }?.let { it.stop to share(now, it.start, Ms.DIG) }

    /** What the survivor is searching, and how far they are with it. */
    fun search(now: Int): Pair<Offset, Float>? = digging(now)?.let { (stop, passed) -> after.stops[stop % after.stops.size].target to passed }

    /** Where this was found. */
    fun source(loot: Loot): Offset = if (loot.stop == null) survivor(AT_REST).at else after.stops[loot.stop % after.stops.size].target

    fun dead(now: Int): List<DeadPose> = dead.mapNotNull { track -> track.at(now)?.let { if (motion == null || now == AT_REST) it else it.copy(pose = pushed(it, now)) } }

    /** Knocked back, swaying out of the way, or on its way to hit. */
    private fun pushed(dead: DeadPose, now: Int): Pose {
        val pose = dead.pose
        val survivor = survivorTrack.at(now)
        val away = pose.at - survivor.at
        var (by, reach) = Offset.Zero to 0f
        for (beat in motion!!.beats) {
            val attack = beat.attack()
            val passed = share(now, beat.at, Ms.HIT)
            val event = beat.event
            when {
                attack != null && attack.target == dead.enemy.id && now >= beat.at -> by += when {
                    attack.out && attack.success -> Offset.Zero
                    attack.shove && attack.success -> away.unit() * (PUSH * dp * ease(passed) * (1 - ease(share(now, beat.at + Ms.HIT, Ms.RECOVER))))
                    attack.success -> away.unit() * (KNOCK * dp * sin(passed * PI.toFloat()))
                    attack.shove -> Offset.Zero
                    else -> away.unit().sideways() * (KNOCK * dp * sin(passed * PI.toFloat()))
                }
                (event is CombatEvent.SurvivorHurt && event.by == dead.enemy.id) || (event is CombatEvent.EnemyMissed && event.by == dead.enemy.id) -> lunge(now, beat.at).let {
                    by += away * (-0.5f * it)
                    reach += 5 * it
                }
                event is CombatEvent.EnemyWoke && event.enemy == dead.enemy.id && now in beat.at until beat.at + Ms.CROSS ->
                    by += Offset(sin(share(now, beat.at, Ms.CROSS) * 30) * 2.5f * dp, 0f)
            }
        }
        if (by == Offset.Zero) return pose
        val room = after.screen(dead.enemy.room).deflate(pose.radius)
        return pose.copy(at = (pose.at + by).let { if (room.contains(pose.at)) it.within(room) else it }, reach = reach)
    }

    private fun deadAt(id: EnemyId, now: Int) = dead.firstOrNull { it.enemy.id == id }?.track?.at(now)

    /** The slashes of the survivor's attacks, with how much of each has passed. */
    fun slashes(now: Int): List<Slash> = motion?.beats.orEmpty().mapNotNull { beat ->
        val attack = beat.attack() ?: return@mapNotNull null
        val passed = share(now, beat.at, Ms.SLASH)
        if (now < beat.at || passed >= 1f || attack.shove) return@mapNotNull null
        val target = deadAt(attack.target, beat.at) ?: return@mapNotNull null
        val survivor = survivorTrack.at(beat.at)
        Slash(survivor.at, target.at, attack.success, attack.shot, passed)
    }

    /** What floats up from the survivor: hits, what helps, and what time takes. A price they chose is on the button, so only the health in it shows. Two hits in a row float side by side. */
    fun rising(now: Int): List<Rising> = motion?.beats.orEmpty().filter { it.event is SharedEvent.SurvivorRestored || it.event.wounds() > 0 || it.event.isToll() }
        .mapIndexedNotNull { index, beat ->
            val passed = share(now, beat.at, Ms.FLOAT)
            if (now < beat.at || passed >= 1f) return@mapIndexedNotNull null
            val event = beat.event
            val hurt = event.wounds() > 0
            val words = if (event is SharedEvent.SurvivorRestored) "+${event.health + event.energy}" else if (hurt) "−${event.wounds()}" else "−${(event as SharedEvent.EnergySpent).energy} energy"
            Rising(words, hurt, survivorTrack.at(beat.at).at + Offset(index * 16 * dp, 0f), passed)
        }

    /** How far the whole map is shaken. */
    fun shake(now: Int): Offset {
        val beat = motion?.beats?.lastOrNull { it.at <= now && it.shakes() } ?: return Offset.Zero
        val passed = share(now, beat.at, Ms.HIT)
        return Offset(sin(passed * 32) * 5, cos(passed * 25) * 3) * (dp * (1 - passed))
    }

    /** A room that goes up in flames, and how much of it has passed. */
    fun fire(now: Int): Pair<Area, Float>? = motion?.beats?.firstOrNull { it.event is RaidEvent.RoomBurned && now >= it.at && now < it.at + Ms.BURN }
        ?.let { beat -> after.rooms.firstOrNull { it.id == (beat.event as RaidEvent.RoomBurned).room }?.let { it.area to share(now, beat.at, Ms.BURN) } }

    private fun Beat.shakes() = event is CombatEvent.SurvivorHurt || event is RaidEvent.RoomBurned || (event is RaidEvent.DoorChanged && motion?.action is RaidAction.ForceDoor && turn == null)

    fun ripples(now: Int): List<Pair<Ripple, Offset>> = motion?.ripples.orEmpty().filter { now >= it.at && now < it.at + Ms.RING }
        .map { it to (it.room?.let { room -> after.screen(room).center } ?: survivorTrack.at(it.at).at) }

    /** How far each stain has soaked in. The oldest come first, as in [Traces]. */
    fun stained(count: Int, now: Int): List<Float> {
        val new = motion?.beats.orEmpty().filter { it.event.stains() }
        return List(count) { index -> new.getOrNull(index - (count - new.size))?.let { if (it.event is CombatEvent.EnemyDied) ease(share(now, it.at, Ms.DIE)) else if (now >= it.at) 1f else 0f } ?: 1f }
    }

    /** How wide the lamp shines. */
    fun lampSize(now: Int): Float {
        fun size(plan: PlanLayout) = if (plan.weak) WEAK else 1f
        val hurt = motion?.beats?.lastOrNull { it.event.wounds() > 0 || it.event is SharedEvent.SurvivorRestored } ?: return size(after)
        return mix(size(before), size(after), share(now, hurt.at, Ms.DIM))
    }

    /** How strongly the edge of the map shows what was before, and what is now. */
    fun dread(now: Int): List<Pair<Dread, Float>> {
        if (before.dread == after.dread) return listOf(after.dread to 1f)
        val crossed = motion?.beats?.lastOrNull { it.event is RaidEvent.NoiseThresholdCrossed }?.at ?: motion?.busy ?: 0
        val new = share(now, crossed, Ms.DREAD)
        return listOf(before.dread to 1 - new, after.dread to new)
    }

    /** How far the new plan has soaked in from [Motion.opened], from 0 to 1. Without a new room it is there at once. */
    fun soaked(now: Int): Float = when {
        motion == null || now >= length -> 1f
        now < crossing -> 0f
        motion.opened == null -> 1f
        else -> ease(share(now, crossing, Ms.SOAK))
    }

    /** The lamp leaves with the survivor, or goes out with them. */
    fun light(now: Int): Float = when (after.fate) {
        Fate.INSIDE -> 1f
        Fate.OUT -> 1 - ease(share(now, 0, Ms.LEAVE)).since(motion)
        Fate.DEAD -> 1 - ease(share(now, died, Ms.LAMP_OUT)).since(motion)
    }

    private val died = motion?.beats?.firstOrNull { it.event is RaidEvent.SurvivorDied }?.at ?: 0

    /** How far the survivor has fallen into the dark. */
    fun night(now: Int): Float = if (after.fate == Fate.DEAD) 1 - light(now) else 0f

    /** What was just found and how far it is on its way up, and then into the pack. */
    fun loot(now: Int): Triple<Loot, Float, Float>? = motion?.loot?.lastOrNull { now >= it.at && now < it.at + Ms.FIND + Ms.STOW }
        ?.let { Triple(it, share(now, it.at, Ms.FIND), share(now, it.at + Ms.FIND, Ms.STOW)) }

    private inner class DeadTrack(
        val enemy: PlanEnemy, val asleep: PlanEnemy?, val wakes: Int, val track: Track, val appears: Int?, val leaves: Int?, val fades: Int,
    ) {
        fun at(now: Int): DeadPose? {
            val shown = (if (appears == null) 1f else share(now, appears, FADE)) * if (leaves == null) 1f else 1 - share(now, leaves - fades, fades)
            val alpha = shown * track.inSight(now)
            return if (alpha <= 0f) null else DeadPose(if (asleep != null && now < wakes) asleep else enemy, track.at(now).copy(alpha = alpha))
        }
    }

    /** With [shifts], somebody who has to make room without walking slides over. */
    private inner class Track(private val from: Pose, private val to: Pose, private val legs: List<Leg>, private val shifts: Boolean) {
        private val lines = legs.map { leg -> Line(leg, leg.path.map { it.place(from.at, to.at) }, leg.path.map { it !is Point.Part }) }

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

        /** 0 while it crosses an unseen room, between going in by one door and coming out by another. */
        fun inSight(now: Int): Float {
            for ((into, out) in legs.zipWithNext()) {
                if (into.path.last() == out.path.first() || now !in into.end - FADE..out.start + FADE) continue
                return maxOf(1 - share(now, into.end - FADE, FADE), share(now, out.start, FADE))
            }
            return 1f
        }

        fun timeAt(leg: Int, corner: Int): Int = lines[leg].timeAt(corner)

        fun prints(): List<Print> = lines.flatMap { it.prints() }.mapIndexed { index, print -> print.copy(left = index % 2 == 0) }

        private fun Point.place(from: Offset, to: Offset): Offset = when (this) {
            Point.Start -> from
            Point.End -> to
            is Point.Door -> after.middle(spot) + spot.inward() * ((if (inside) 1 else -1) * after.square * 0.2f)
            is Point.Middle -> after.screen(room).center
            is Point.Near -> after.stops.let { it[number % it.size].at }
            is Point.Part -> between(this.from.place(from, to), this.to.place(from, to), share)
        }
    }

    /** [corners] are the places it has to go by. Between two of them that are [free], it goes around the furniture. */
    private inner class Line(val leg: Leg, corners: List<Offset>, free: List<Boolean>) {
        private val points: List<Offset>

        /** Where each of the corners is among the points. */
        private val marks = mutableListOf(0)

        init {
            val all = mutableListOf(corners.first())
            for (index in 1..corners.lastIndex) {
                all += if (free[index - 1] && free[index]) after.route(corners[index - 1], corners[index]).drop(1) else listOf(corners[index])
                marks += all.lastIndex
            }
            points = all
        }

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

        fun timeAt(corner: Int): Int = timeAfter(lengths.take(marks[corner]).sum())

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

        /** In dp. */
        const val PUSH = 24
        const val KNOCK = 9

        /** How far a weak survivor's lamp shines, against a strong one's. */
        const val WEAK = 0.77f

        /** Out until the blow lands, and back after it. */
        fun lunge(now: Int, blow: Int) = if (now < blow) share(now, blow - Ms.LUNGE, Ms.LUNGE) else 1 - share(now, blow, Ms.HIT)

        /** A step back from the door, and then into it. In dp, with 0 as the moment it gives way. */
        fun swing(now: Int): Float = when {
            now < -Ms.SWING -> 0f
            now < -70 -> -10 * share(now, -Ms.SWING, Ms.SWING - 70)
            now < 0 -> mix(-10f, 14f, share(now, -70, 70))
            else -> 14 * (1 - share(now, 0, Ms.HIT))
        }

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

/** Without a motion it is over already. */
private fun Float.since(motion: Motion?) = if (motion == null) 1f else this

/** One swing from the survivor to one of the dead. */
internal data class Slash(val from: Offset, val to: Offset, val hits: Boolean, val shot: Boolean, val passed: Float)

/** The time in the building took its point. */
private fun GameEvent.isToll() = this is SharedEvent.EnergySpent && toll == Toll.CLOCK

/** A number that rises and fades. */
internal data class Rising(val text: String, val danger: Boolean, val from: Offset, val passed: Float)

/** [out] when it goes through a door, which its own steps show. */
private class Attack(val target: EnemyId, val success: Boolean, val shove: Boolean, val shot: Boolean, val out: Boolean = false)

private fun Beat.attack(): Attack? {
    val rolled = event as? SharedEvent.OddsRolled ?: return null
    return when (val action = rolled.action) {
        is CombatAction.Strike -> Attack(action.enemy, rolled.success, shove = false, shot = false)
        is CombatAction.Shoot -> Attack(action.enemy, rolled.success, shove = false, shot = true)
        is CombatAction.Shove -> Attack(action.enemy, rolled.success, shove = true, shot = false, out = action.through != null)
        else -> null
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
