package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.Area
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Mood
import dev.whatsleft.model.SurvivorId
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Later than any motion, which leaves everything as it is while nothing moves. */
internal const val AT_REST = Int.MAX_VALUE

/** How somebody stands at one moment. [angle] is where they face, in radians, with 0 to the right. [reach] is how far they stretch out their arms. */
internal data class Pose(
    val at: Offset, val radius: Float, val angle: Float, val alpha: Float, val reach: Float = 0f, /** From 0 to 1 while they dig through something. */ val dig: Float = 0f,
    /** Which foot is in front, if any. */ val step: Int = 0, /** From 0 to 1 while they fall over. */ val lies: Float = 0f,
    /** From 0 to 1 while they lie low. */ val low: Float = 0f,
) {
    /** Both hands are up. While they dig, now and then. */
    val busy: Boolean get() = reach > 0f || dig > 0f && (dig * 14).toInt() % 2 == 0
}

/** Somebody alive, or who was until now. */
internal data class PersonPose(val person: PlanPerson, val pose: Pose)

internal data class DeadPose(val enemy: PlanEnemy, val pose: Pose)

internal data class Print(val at: Offset, val angle: Float, val left: Boolean, val time: Int)

/** Where the drawing goes for a point on the plan, and how big a square and a body are in it. */
internal class Scale(val corner: Offset, val square: Float, val dp: Float) {
    val radius = BODY * square
    fun at(squares: Offset) = corner + squares * square

    private companion object {
        /** Two bodies that stand as close as they can still have a little floor between them. */
        const val BODY = 0.145f
    }
}

/**
 * Where everybody is at any moment of a motion. All of it is worked out once, and asking for a moment is cheap,
 * because that happens on every frame. At [AT_REST] it is exactly the still picture.
 */
internal class Stage(private val before: PlanView, private val after: PlanView, private val motion: Motion?, private val scale: Scale) {
    private val dp = scale.dp
    private val beats = motion?.beats.orEmpty()

    /** Whoever did it, and whoever is played now. */
    private val who = before.you.id
    private val next = after.you.id
    private val people: Map<SurvivorId, PersonTrack> = (before.people + after.people).distinctBy { it.id }.associate { it.id to PersonTrack(it.id) }
    private val survivorTrack = people.getValue(who).track
    private val dead: List<DeadTrack>

    /** When the plan becomes how it is after the action. */
    val crossing: Int = motion?.changes ?: 0

    /** Nobody leaves a trail that is not on the floor that is drawn. */
    val prints: List<Print> = if (before.below == after.below) survivorTrack.prints() else emptyList()

    /** The last moment at which anything still changes. */
    val length: Int = if (motion == null) 0 else maxOf(
        maxOf(motion.busy, motion.beats.maxOfOrNull { it.at + Ms.FLOAT } ?: 0),
        if (motion.opened == null) 0 else crossing + Ms.SOAK,
        if (prints.isEmpty()) 0 else prints.last().time + Ms.PRINT,
        motion.busy + LAG + if (who == next) 0 else Ms.GLIDE,
    )

    init {
        val old = before.enemies.associateBy { it.id }
        val new = after.enemies.associateBy { it.id }
        val died = motion?.beats.orEmpty().mapNotNull { beat -> (beat.event as? FightEvent.DeadHurt)?.takeIf { it.dies }?.let { it.target to beat.at } }.toMap()
        dead = (old.keys + new.keys).map { id ->
            val from = old[id] ?: new.getValue(id)
            val to = new[id] ?: from
            val walker = motion?.dead?.get(id)
            val track = Track(from.at.squares(), from.angle, to.at.squares(), to.angle, walker?.legs.orEmpty())
            DeadTrack(
                id, from, to, track,
                appears = if (id in old || motion == null) null else walker?.appears ?: crossing,
                leaves = if (id in new || motion == null) null else died[id]?.let { it + Ms.DIE } ?: walker?.leaves ?: crossing,
                fades = if (id in died) Ms.DIE else FADE,
            )
        }
    }

    /** Whoever is played, and until the end of it whoever did it. */
    fun survivor(now: Int): Pose = people.getValue(if (motion == null || now >= motion.busy) next else who).at(now)

    /** Everybody who is still to be seen. */
    fun people(now: Int): List<PersonPose> = people.values.map { PersonPose(it.person, it.at(now)) }.filter { it.pose.alpha > 0f }

    /** What the map is around, on its way [from] one middle [to] the next. It goes along with whoever walks, and glides to whoever is played next. */
    fun focus(now: Int, from: Offset, to: Offset): Offset {
        if (motion == null || now >= motion.busy + LAG + (if (who == next) 0 else Ms.GLIDE)) return to
        // A little behind, so that it glides along when somebody goes this way and that.
        return List(TRAIL) { follow((now - LAG * it / (TRAIL - 1)).coerceAtLeast(0), from, to) }.reduce(Offset::plus) / TRAIL.toFloat()
    }

    private fun follow(now: Int, from: Offset, to: Offset): Offset {
        if (now >= motion!!.busy + (if (who == next) 0 else Ms.GLIDE)) return to
        val left = people.getValue(who).track.at(now).at + from - scale.at(before.you.at.squares())
        val reached = people.getValue(next).track.at(now).at + to - scale.at(after.you.at.squares())
        return between(left, reached, ease(if (who == next) share(now, 0, motion.busy) else share(now, motion.busy, Ms.GLIDE)))
    }

    /** Whoever hasn't been talked to, and how much of them is still there. */
    fun waiting(now: Int): PersonPose? {
        val person = (if (now < crossing) before.waiting else after.waiting) ?: before.waiting?.takeIf { it.at !in after.others.map { other -> other.at } } ?: return null
        val gone = if (after.waiting == null && motion != null) share(now, crossing, FADE) else if (after.waiting == null) 1f else 0f
        return PersonPose(person, Pose(scale.at(person.at.squares()), scale.radius, person.angle, 1 - gone)).takeIf { gone < 1f }
    }

    /** What they do with their hands, on top of where they are. */
    private fun acting(id: SurvivorId, pose: Pose, now: Int): Pose {
        if (motion == null || now >= motion.busy) return pose
        if (motion.action is IndoorAction.LieLow) return pose.copy(low = ease(minOf(share(now, 0, FADE), share(motion.busy - now, 0, FADE))))
        if (id != who) return pose.copy(reach = beats.filter { it.event is FightEvent.BiteStopped && it.event.who == id }.sumOf { (5 * lunge(now, it.at)).toDouble() }.toFloat())
        motion.digs.firstOrNull { now >= it.start && now < it.start + it.length }?.let { return pose.copy(dig = share(now, it.start, it.length).coerceAtLeast(0.01f)) }
        var (at, reach, angle) = Triple(pose.at, 0f, pose.angle)
        motion.attack?.let { attack ->
            val out = lunge(now, attack.at)
            val target = deadAt(attack.target, now) ?: return@let
            if (out <= 0f) return@let
            angle = pose.at.angleTo(target.at)
            // A gun kicks back.
            if (attack.thrown) return@let
            at += if (attack.shot) (pose.at - target.at).unit() * (4 * dp * out) else (target.at - pose.at) * (0.28f * out)
            if (!attack.shot) reach += 6 * out
        }
        for (flight in motion.flights) if (now >= flight.start) {
            angle = pose.at.angleTo(scale.at(flight.to.at))
            reach += 6 * (1 - share(now, flight.start, Ms.HIT))
        }
        for (beat in motion.beats) {
            // Thrown off, just in time.
            if (beat.event is FightEvent.BiteStopped && beat.event.who == who) reach += 5 * lunge(now, beat.at)
        }
        return pose.copy(at = at, reach = reach, angle = angle)
    }

    fun dead(now: Int): List<DeadPose> = dead.mapNotNull { track -> track.at(now)?.let { if (motion == null || now == AT_REST) it else it.copy(pose = pushed(it, now)) } }

    /** Knocked back, swaying out of the way, or on its way to bite. */
    private fun pushed(dead: DeadPose, now: Int): Pose {
        val pose = dead.pose
        fun awayFrom(id: SurvivorId) = pose.at - (people[id]?.track ?: survivorTrack).at(now).at
        var (by, reach) = Offset.Zero to 0f
        var angle = pose.angle
        motion?.attack?.takeIf { (it.target == dead.enemy.id || dead.enemy.id in it.others) && now >= it.at && !it.shove }?.let { attack ->
            val sway = sin(share(now, attack.at, Ms.HIT) * PI.toFloat()) * KNOCK * dp
            by += awayFrom(who).unit().let { if (attack.lands) it else it.sideways() } * sway
        }
        for (beat in motion!!.beats) {
            val event = beat.event
            if (event.dead() != dead.enemy.id) continue
            when (event) {
                is FightEvent.PersonBitten, is FightEvent.BiteStopped -> lunge(now, beat.at).let {
                    if (it <= 0f) return@let
                    val away = awayFrom(event.victim() ?: who)
                    by += away * (-0.45f * it)
                    reach += 5 * it
                    angle = Offset.Zero.angleTo(away * -1f)
                }
                is IndoorEvent.DeadHeard -> if (now in beat.at until beat.at + Ms.CROSS) by += Offset(sin(share(now, beat.at, Ms.CROSS) * 30) * 2.5f * dp, 0f)
                else -> Unit
            }
        }
        return pose.copy(at = pose.at + by, reach = reach, angle = angle)
    }

    private fun deadAt(id: EnemyId, now: Int) = dead.firstOrNull { it.id == id }?.track?.at(now)

    /** The slashes of the survivor's attack, with how much of them has passed. */
    fun slashes(now: Int): List<Slash> {
        val attack = motion?.attack ?: return emptyList()
        val passed = share(now, attack.at, Ms.SLASH)
        if (now < attack.at || passed >= 1f || attack.shove || attack.thrown) return emptyList()
        return (listOf(attack.target) + attack.others).mapNotNull { deadAt(it, attack.at) }.map { Slash(survivorTrack.at(attack.at).at, it.at, attack.lands, attack.shot, passed) }
    }

    /** What is in the air, where it is, and how far it has turned. It goes up and comes down again. */
    fun flying(now: Int): Flying? = motion?.flights?.firstOrNull { now >= it.start && now < it.end }?.let { flight ->
        val share = share(now, flight.start, flight.length)
        val high = sin(share * PI.toFloat()) * 0.5f + 0.38f
        Flying(flight.item, between(scale.at(flight.from.at), scale.at(flight.to.at), share) - Offset(0f, high * scale.square), share * SPIN)
    }

    /** Words and numbers that rise: hits and misses, what helps, and what time takes. A price they chose is on the button, so only the health in it shows. */
    fun rising(now: Int): List<Rising> {
        val beats = motion?.beats ?: return emptyList()
        val missed = motion.attack?.takeIf { !it.lands }?.let { Triple(it.at, "Miss" to false, deadAt(it.target, it.at)?.at) }
        val all = listOfNotNull(missed) + beats.mapNotNull { beat ->
            val event = beat.event
            val you = people[event.victim() ?: who]?.track?.at(beat.at)?.at
            fun dead() = event.dead()?.let { deadAt(it, beat.at)?.at }
            when {
                event is FightEvent.DeadHurt -> Triple(beat.at, (if (event.dies) "Dead" else if (event.damage == 0) "Armor" else "−${event.damage}") to false, dead())
                event is IndoorEvent.Stopped -> event.by?.let { Triple(beat.at, "!" to true, deadAt(it, beat.at)?.at) }
                event is FightEvent.BiteStopped -> Triple(beat.at, "Blocked" to false, you)
                event is SharedEvent.SurvivorRestored -> Triple(beat.at, "+${event.health + event.energy}" to false, you)
                event.wounds() > 0 -> Triple(beat.at, "−${event.wounds()}" to true, you)
                event.isToll() -> Triple(beat.at, "−${(event as SharedEvent.EnergySpent).energy} energy" to false, you)
                else -> null
            }
        }
        return all.mapIndexedNotNull { index, (at, words, from) ->
            val passed = share(now, at, Ms.FLOAT)
            // Two at once float side by side.
            if (from == null || now < at || passed >= 1f) null else Rising(words.first, words.second, from + Offset(all.take(index).count { it.first == at && it.third == from } * 18 * dp, 0f), passed)
        }
    }

    /** How far the whole map is shaken. */
    fun shake(now: Int): Offset {
        val beat = motion?.beats?.lastOrNull { it.at <= now && it.shakes() } ?: return Offset.Zero
        val passed = share(now, beat.at, Ms.HIT)
        return Offset(sin(passed * 32) * 5, cos(passed * 25) * 3) * (dp * (1 - passed))
    }

    private fun Beat.shakes() = event is FightEvent.PersonBitten && event.damage > 0 || event is FightEvent.PersonHurt || event is RaidEvent.RoomBurned || event is IndoorEvent.PulledOver || event is RaidEvent.DoorChanged && !far

    /** A room that goes up in flames, and how much of it has passed. */
    fun fire(now: Int): Pair<Area, Float>? = motion?.beats?.firstOrNull { it.event is RaidEvent.RoomBurned && now >= it.at && now < it.at + Ms.BURN }
        ?.let { beat -> after.rooms.firstOrNull { it.id == (beat.event as RaidEvent.RoomBurned).room }?.let { it.area to share(now, beat.at, Ms.BURN) } }

    /** A door on its way, and how far it is open. */
    fun swing(now: Int): Pair<Swing, Float>? = motion?.swings?.firstOrNull { now >= it.at - Ms.SWING && now < it.at + (if (it.shuts) 0 else Ms.HANDY) }?.let { swing ->
        swing to if (swing.shuts) 1 - ease(share(now, swing.at - Ms.SWING, Ms.SWING)) else ease(share(now, swing.at, Ms.HANDY))
    }

    fun ripples(now: Int): List<Pair<Ripple, Offset>> = motion?.ripples.orEmpty().filter { now >= it.at && now < it.at + Ms.RING }
        .map { it to (it.from?.let(scale::at) ?: survivorTrack.at(it.at).at) }

    /** How far each stain has soaked in. The oldest come first, as in [Traces]. */
    fun stained(count: Int, now: Int): List<Float> {
        val new = motion?.beats.orEmpty().filter { it.event.stains() }
        return List(count) { index -> new.getOrNull(index - (count - new.size))?.let { if ((it.event as? FightEvent.DeadHurt)?.dies == true) ease(share(now, it.at, Ms.DIE)) else if (now >= it.at) 1f else 0f } ?: 1f }
    }

    /** How wide the lamp of somebody shines. */
    fun lampSize(now: Int, id: SurvivorId = next): Float {
        fun size(person: PlanPerson?) = if (person?.weak == true) WEAK else 1f
        val (old, new) = before.people.firstOrNull { it.id == id } to after.people.firstOrNull { it.id == id }
        val hurt = beats.lastOrNull { it.event.victim() == id && (it.event.wounds() > 0 || it.event is SharedEvent.SurvivorRestored) } ?: return size(new ?: old)
        return mix(size(old), size(new ?: old), share(now, hurt.at, Ms.DIM))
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

    /** A lamp leaves with whoever carries it, or goes out with them. */
    fun light(now: Int, id: SurvivorId = next): Float = people[id]?.light(now) ?: 0f

    /** How far whoever is played has fallen into the dark. */
    fun night(now: Int): Float = people.getValue(next).fallen(now)

    /** Somebody alive. When they are gone afterwards, they went out of a door, or fell. */
    private inner class PersonTrack(val id: SurvivorId) {
        private val old = before.people.firstOrNull { it.id == id }
        private val new = after.people.firstOrNull { it.id == id }
        val person = new ?: checkNotNull(old)
        val track = checkNotNull(old ?: new).let { from ->
            val legs = if (id == who) motion?.survivor.orEmpty() else emptyList()
            // Whoever is played ends where the still picture has them, also when they are gone by then.
            Track(from.at.squares(), from.angle, if (new == null && legs.isNotEmpty()) legs.last().path.last().at else (new ?: from).at.squares(), (new ?: from).angle, legs)
        }
        private val left = beats.firstOrNull { (it.event as? IndoorEvent.PersonLeft)?.who == id }?.at
        private val fell = beats.firstOrNull { it.event.isEndOf(id) }?.at
        private val isDead = fell != null || id == next && after.fate == Fate.DEAD
        private val isOut = !isDead && (left != null || id == next && after.fate == Fate.OUT)

        fun fallen(now: Int): Float = if (isDead) ease(share(now, fell ?: 0, Ms.LAMP_OUT)).since(motion) else 0f

        fun light(now: Int): Float = if (isOut) 1 - ease(share(now, (left ?: 0) - Ms.OUTSIDE, Ms.LEAVE)).since(motion) else (1 - fallen(now)) * here(now)

        /** Whoever was on another floor is there once the plan has changed. */
        private fun here(now: Int) = if (motion == null || (if (now < crossing) old else new ?: old) != null) 1f else 0f

        fun at(now: Int): Pose {
            val pose = acting(id, track.at(now), now)
            val alpha = when {
                isOut -> 1 - share(now, left ?: 0, Ms.LEAVE - Ms.OUTSIDE).since(motion)
                // Whoever falls while somebody goes on lies there for a moment.
                isDead && new == null -> 1 - share(now, (fell ?: 0) + Ms.LAMP_OUT, FADE).since(motion)
                new == null -> if (now < crossing) 1f else 0f
                else -> here(now)
            }
            return pose.copy(alpha = alpha, lies = fallen(now))
        }
    }

    private fun GameEvent.isEndOf(id: SurvivorId) = this is FightEvent.PersonFell && who == id

    /** What was just found and how far each is on its way up, and then into the pack. */
    fun loot(now: Int): List<Triple<Loot, Float, Float>> = motion?.loot.orEmpty().filter { now >= it.at && now < it.at + Ms.FIND + Ms.STOW }
        .map { Triple(it, share(now, it.at, Ms.FIND), share(now, it.at + Ms.FIND, Ms.STOW)) }

    private inner class DeadTrack(val id: EnemyId, private val from: PlanEnemy, private val to: PlanEnemy, val track: Track, private val appears: Int?, private val leaves: Int?, private val fades: Int) {
        /** What happens to it, one after the other. */
        private val own = motion?.beats.orEmpty().filter { it.event.dead() == id }

        fun at(now: Int): DeadPose? {
            // Whoever falls for good lies there for a moment before they are gone.
            val alpha = (if (appears == null) 1f else share(now, appears, FADE)) * if (leaves == null) 1f else 1 - share(now, leaves - fades / 2, fades / 2)
            return if (alpha <= 0f) null else DeadPose(looks(now), track.at(now).copy(alpha = alpha, lies = lies(now)))
        }

        private val PlanEnemy.lies get() = if (isDown || mood == Mood.ASLEEP) 1f else 0f

        /** Falling over takes a moment, and so does getting up. */
        private fun lies(now: Int): Float {
            if (motion == null || now >= motion.busy) return to.lies
            var (enemy, lies) = from to from.lies
            for (beat in own) {
                if (beat.at > now) break
                enemy = enemy.after(beat.event)
                lies = mix(lies, enemy.lies, ease(share(now, beat.at, Ms.FALL)))
            }
            return lies
        }

        private fun looks(now: Int): PlanEnemy {
            if (motion == null || now >= motion.busy) return to
            var enemy = from
            for (beat in own) if (beat.at <= now) enemy = enemy.after(beat.event)
            return enemy
        }

        private fun PlanEnemy.after(event: GameEvent) = when (event) {
            is FightEvent.DeadHurt -> copy(health = (health - event.damage).coerceAtLeast(0), isDown = isDown || event.dies, mood = if (mood == Mood.ASLEEP) Mood.IDLE else mood)
            is FightEvent.DeadFell -> copy(isDown = true)
            is FightEvent.DeadGotUp -> copy(isDown = false)
            is FightEvent.DeadNoticed, is IndoorEvent.DeadHeard -> copy(mood = Mood.HUNTING)
            else -> this
        }
    }

    /** Somebody who has to make room without walking slides over. */
    private inner class Track(from: Offset, private val fromAngle: Float, to: Offset, private val toAngle: Float, legs: List<Leg>) {
        private val from = scale.at(from)
        private val to = scale.at(to)
        private val lines = legs.map(::Line)
        private val busy = motion?.busy ?: 0

        fun at(now: Int): Pose {
            if (motion == null || now >= busy) return Pose(to, scale.radius, toAngle, 1f)
            val line = lines.lastOrNull { it.leg.start <= now }
            if (line == null) {
                if (lines.isNotEmpty()) return Pose(from, scale.radius, fromAngle, 1f)
                val moved = ease(share(now, busy - SHIFT, SHIFT))
                return Pose(between(from, to, moved), scale.radius, turn(fromAngle, toAngle, moved), 1f)
            }
            val (at, angle) = line.at(now)
            return Pose(at, scale.radius, turn(angle, toAngle, if (line === lines.last()) share(now, line.leg.end - Ms.TURN, Ms.TURN) else 0f), 1f, step = line.step(now))
        }

        fun prints(): List<Print> = lines.flatMap { it.prints() }.mapIndexed { index, print -> print.copy(left = index % 2 == 0) }
    }

    private inner class Line(val leg: Leg) {
        private val points = leg.path.map { scale.at(it.at) }
        private val lengths = points.zipWithNext { one, other -> (other - one).getDistance() }
        private val whole = lengths.sum()

        fun at(now: Int): Pair<Offset, Float> {
            val share = share(now, leg.start, leg.length)
            return along((if (leg.eased) ease(share) else share) * whole)
        }

        /** One foot, both, the other foot, both. */
        fun step(now: Int): Int {
            val share = share(now, leg.start, leg.length)
            return if (share <= 0f || share >= 1f) 0 else STEPS[((if (leg.eased) ease(share) else share) * whole / (STEP * dp)).toInt() % STEPS.size]
        }

        private fun along(distance: Float): Pair<Offset, Float> {
            var left = distance
            var index = 0
            while (index < lengths.lastIndex && left > lengths[index]) left -= lengths[index++]
            val (from, to) = points[index] to points[index + 1]
            val far = to - from
            return between(from, to, if (lengths[index] == 0f) 1f else (left / lengths[index]).coerceAtMost(1f)) to atan2(far.y, far.x)
        }

        fun prints(): List<Print> {
            val pace = PRINT_GAP * dp
            return (1..(whole / pace).toInt()).map { step ->
                val time = (leg.start..leg.end step 8).firstOrNull { now -> share(now, leg.start, leg.length).let { if (leg.eased) ease(it) else it } * whole >= step * pace } ?: leg.end
                along(step * pace).let { (at, angle) -> Print(at, angle, true, time) }
            }
        }
    }

    private companion object {
        const val FADE = 160

        /** The camera is so far behind, in so many points that it takes the middle of. */
        const val LAG = 360
        const val TRAIL = 7
        const val SHIFT = 200
        const val PRINT_GAP = 11
        const val STEP = 9

        /** In degrees. */
        const val SPIN = 540f
        val STEPS = listOf(1, 0, -1, 0)

        /** In dp. */
        const val KNOCK = 9

        /** How far a weak survivor's lamp shines, against a strong one's. */
        const val WEAK = 0.77f

        /** Out until the blow lands, and back after it. */
        fun lunge(now: Int, blow: Int) = if (now < blow) share(now, blow - Ms.LUNGE, Ms.LUNGE) else 1 - share(now, blow, Ms.HIT)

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

internal data class Flying(val item: ItemTypeId, val at: Offset, val turned: Float)

/** The time in the building took its point. */
private fun GameEvent.isToll() = this is SharedEvent.EnergySpent && toll == Toll.CLOCK && energy > 0

/** Something that rises and fades. */
internal data class Rising(val text: String, val danger: Boolean, val from: Offset, val passed: Float)

/** Slow, fast, slow. */
internal fun ease(share: Float) = if (share < 0.5f) 2 * share * share else 1 - 2 * (1 - share) * (1 - share)

internal fun Offset.angleTo(other: Offset) = atan2(other.y - y, other.x - x)
