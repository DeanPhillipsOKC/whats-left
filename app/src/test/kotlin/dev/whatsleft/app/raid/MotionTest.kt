package dev.whatsleft.app.raid

import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.indoors.IndoorEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MotionTest {
    private val content = loadContent()

    private class Played(val before: RaidGame, val action: GameAction, val after: RaidGame) {
        /** Whoever did it. Somebody else may be played afterwards. */
        val who = before.view.plan.you.id

        /** What they have left, or null when they are out and gone. */
        val health = after.snapshot.state.people[who]?.health

        fun PlanView.actor() = people.firstOrNull { it.id == who }
    }

    /** Every action of random runs that hardly ever leave. */
    private val played: List<Played> by lazy {
        (1L..60L).flatMap { seed ->
            val dice = RandomStream(seed)
            var game = RaidGame.start(content, seed).goIn()
            buildList {
                while (game.summary == null && size < 150) {
                    if (game.isOut) game = game.onward(content).goIn()
                    val action = checkNotNull(game.tap(dice, leaves = seed % 3 == 0L))
                    game = game.playing(action)
                    val next = game.after(action)
                    add(Played(game, action, next))
                    game = next
                }
            }
        }
    }
    private val moving get() = played.mapNotNull { one -> one.after.motion?.let { one to it } }

    private fun stage(played: Played): Stage {
        val plan = played.after.view.plan
        val motion = played.after.motion
        return Stage(motion?.before ?: plan, plan, motion, Scale(androidx.compose.ui.geometry.Offset.Zero, SQUARE, 1f))
    }

    @Test
    fun `every motion ends as the still picture`() {
        for (one in played) {
            val moved = stage(one)
            val still = Stage(one.after.view.plan, one.after.view.plan, null, Scale(androidx.compose.ui.geometry.Offset.Zero, SQUARE, 1f))
            assertEquals(still.survivor(0), moved.survivor(AT_REST))
            assertEquals(still.dead(0).associateBy { it.enemy.id }, moved.dead(AT_REST).associateBy { it.enemy.id })
            assertEquals(listOf(1f, still.light(0), still.night(0)), listOf(moved.soaked(AT_REST), moved.light(AT_REST), moved.night(AT_REST)))
        }
    }

    @Test
    fun `what there is to hear comes from what there is to see`() {
        val heard = mutableSetOf<Moment>()
        for ((one, motion) in moving) {
            val cues = soundsOf(motion, one.after.view.noiseMarks)
            heard += cues.map { it.moment }
            for (cue in cues) {
                val walks = (cue.moment == Moment.STEP || cue.moment == Moment.SNEAK) && motion.survivor.any { cue.at in it.start..it.end }
                val seen = motion.beats.map { it.at } + motion.strokes.map { it.start } + motion.digs.map { it.start } + motion.flights.map { it.end } + listOfNotNull(motion.attack?.at)
                assertTrue(walks || cue.at in seen, "$cue")
                assertTrue(cue.moment != Moment.DANGER || cue.level in 1..3, "$cue")
            }
        }
        // Guns and keys are rare, and most of these runs end before the third building.
        val rare = setOf(Moment.SHOT, Moment.UNLOCK, Moment.SCREAM, Moment.CLANK, Moment.GURGLE, Moment.RASP, Moment.BURST, Moment.BLAST, Moment.LEVER, Moment.BELL, Moment.ALARM)
        assertEquals(Moment.entries.toSet(), heard + rare)
    }

    @Test
    fun `nobody is left inside after an escape, and the lamp goes out with a death`() {
        val left = played.filter { it.after.view.plan.fate == Fate.OUT && it.before.view.plan.fate == Fate.INSIDE }
        val died = played.filter { it.after.view.plan.fate == Fate.DEAD }
        assertTrue(left.isNotEmpty() && died.isNotEmpty())
        for (one in left) {
            val stage = stage(one)
            assertEquals(0f, stage.survivor(AT_REST).alpha)
            assertEquals(1f to 1f, stage.survivor(0).alpha to stage.light(0))
        }
        for (one in died) {
            val at = one.after.motion!!.beats.last { it.event is FightEvent.PersonFell }.at
            assertEquals(listOf(0f, 1f), listOf(at, at + Ms.LAMP_OUT).map(stage(one)::night))
            assertEquals(0f, stage(one).light(AT_REST))
        }
    }

    @Test
    fun `the heart is heard once, when health gets low`() {
        for ((one, motion) in moving.filter { (one, _) -> (one.health ?: 0) > 0 }) {
            // Somebody who heals and is hurt on the same turn may get there twice.
            if (motion.beats.any { (it.event as? SharedEvent.SurvivorRestored)?.let { restored -> restored.health > 0 } == true }) continue
            val low = one.before.view.health.value > LOW && one.health!! in 1..LOW
            assertEquals(if (low) 1 else 0, soundsOf(motion, one.after.view.noiseMarks).count { it.moment == Moment.WEAK })
        }
    }

    /** The path is that of the rules, so it goes around the furniture and through the doors. */
    @Test
    fun `everybody walks from where they stood to where they stand`() {
        var walks = 0
        for ((one, motion) in moving) {
            for (walk in listOf(motion.survivor) + motion.dead.values.map { it.legs }) {
                for ((leg, next) in walk.zipWithNext()) assertTrue(leg.end <= next.start && leg.path.last() == next.path.first(), "$walk")
            }
            assertEquals(one.before.view.plan, motion.before)
            motion.survivor.firstOrNull()?.let { assertEquals(one.before.view.plan.you.at.squares(), it.path.first().at) }
            with(one) { after.view.plan.actor() }?.takeIf { one.after.view.plan.fate == Fate.INSIDE }?.let { actor -> motion.survivor.lastOrNull()?.let { assertEquals(actor.at.squares(), it.path.last().at) } }
            for ((id, walker) in motion.dead) {
                if (walker.appears == null) assertEquals(one.before.view.plan.enemies.first { it.id == id }.at.squares(), walker.legs.first().path.first().at)
                one.after.view.plan.enemies.firstOrNull { it.id == id }?.let { assertEquals(it.at.squares(), walker.legs.last().path.last().at) }
                walks++
            }
        }
        assertTrue(walks > 300, "Only $walks")
    }

    @Test
    fun `nobody jumps`() {
        for ((one, motion) in moving) {
            val stage = stage(one)
            fun actor(now: Int) = stage.people(now).firstOrNull { it.person.id == one.who }?.pose
            var last = actor(0)!!.at to stage.dead(0).associate { it.enemy.id to it.pose.at }
            for (now in 8..motion.busy step 8) {
                val next = (actor(now) ?: break).at to stage.dead(now).associate { it.enemy.id to it.pose.at }
                val steps = next.second.mapNotNull { (id, at) -> last.second[id]?.let { (at - it).getDistance() } } + (next.first - last.first).getDistance()
                // Down through a hatch is one step, and on the plan it is none.
                assertTrue(steps.all { it < 0.28f * SQUARE }, "A step of ${steps.max()} at $now of ${one.action}: $motion")
                last = next
            }
        }
    }

    /** Done when, W-104: long actions are shown turn by turn, and quickly. */
    @Test
    fun `there is one stroke for each turn, and nothing takes long to watch`() {
        val lengths = mutableSetOf<Int>()
        for ((one, motion) in moving) {
            assertEquals(one.after.view.turn - one.before.view.turn, motion.strokes.size, "${one.action}")
            assertTrue(motion.strokes.zipWithNext().all { (first, second) -> first.end <= second.start } && (motion.strokes.lastOrNull()?.end ?: 0) <= motion.busy)
            assertEquals(motion.strokes.size, motion.turnsOver(motion.busy))
            lengths += motion.strokes.size
            val quiet = motion.beats.none { it.event is FightEvent.PersonBitten || it.event is RaidEvent.BoardsStruck || it.event is IndoorEvent.Stopped } && motion.loot.isEmpty() && motion.dead.isEmpty()
            if (quiet && motion.strokes.size >= 3) assertTrue(motion.busy < 1_200 + 600 * motion.strokes.size, "${motion.busy} for ${one.action}")
        }
        assertTrue(lengths.containsAll(listOf(0, 1, 2, 3)), "$lengths")
    }

    /** What comes in on turn 2 shows after stroke 2, and bites come one at a time. */
    @Test
    fun `whatever happens partway shows on its own turn`() {
        var partway = 0
        var pairs = 0
        for ((one, motion) in moving) {
            for (beat in motion.beats) {
                val turn = beat.turn ?: continue
                assertTrue(beat.at >= motion.strokes[turn].end, "$beat is too early in $motion")
                motion.strokes.getOrNull(turn + 1)?.let {
                    // What was found on the last turn may still be on its way into the pack.
                    if (beat.event !is RaidEvent.ItemFound) assertTrue(beat.at <= it.end, "$beat is too late in $motion")
                    partway++
                }
            }
            val hits = motion.beats.filter { it.event is FightEvent.PersonBitten || it.event is FightEvent.BiteStopped }.map { it.at }
            assertTrue(hits.zipWithNext().all { (first, second) -> second - first >= Ms.HIT })
            if (hits.size > 1) pairs++
            if (one.health != null) assertEquals(one.health, (one.before.view.health.value - motion.damageTaken(motion.busy) + motion.beats.sumOf { (it.event as? SharedEvent.SurvivorRestored)?.takeIf { restored -> restored.who == one.who }?.health ?: 0 }).coerceAtLeast(0))
        }
        assertTrue(partway > 50 && pairs > 10, "$partway partway and $pairs pairs of hits")
    }

    /** Done when, W-104: when something stops you, the picture stops on that turn. */
    @Test
    fun `what stops a long action is the last thing to see, on whoever did it`() {
        var stops = 0
        for ((one, motion) in moving) {
            val stop = motion.beats.firstOrNull { it.event is IndoorEvent.Stopped } ?: continue
            stops++
            assertTrue(one.after.isStopped)
            assertTrue(motion.beats.filter { it.event !is RaidEvent.ItemFound }.all { it.at <= stop.at }, "$motion")
            assertEquals(motion.strokes.size - 1, stop.turn ?: -1)
            val by = (stop.event as IndoorEvent.Stopped).by
            if (by != null && by in one.after.view.plan.enemies.map { it.id }) assertTrue(stage(one).rising(stop.at + 1).any { it.text == "!" }, "$motion")
        }
        assertTrue(stops > 50, "Only $stops")
    }

    /** Done when, W-113: the bar moves when somebody makes a noise, and by as much as they made. */
    @Test
    fun `the noise goes up with everything that makes it, and ends where the building is`() {
        var steps = 0
        for ((one, motion) in moving) {
            if (one.after.view.status != RaidStatus.ACTIVE) continue
            val (level, fresh) = one.before.view.run { noise.value to noiseNew }
            for (beat in motion.beats) if (beat.event is RaidEvent.NoiseMade) {
                val (heard, new) = motion.noise(beat.at, level, fresh)
                assertTrue(new >= (beat.event as RaidEvent.NoiseMade).noise && heard <= 100, "$new at ${beat.at}: $motion")
                steps++
            }
            assertEquals(one.after.view.run { noise.value to noiseNew }, motion.noise(motion.busy, level, fresh), "${one.action}: ${motion.beats}")
        }
        assertTrue(steps > 500, "Only $steps")
    }

    /** Done when, W-113: there is one noise, whoever is played. */
    @Test
    fun `the noise is the same whoever is played`() {
        val together = played.map { it.after }.filter { game -> game.view.people.size > 1 && game.view.noiseNew > 0 }
        for (game in together) for (person in game.view.people) assertEquals(game.view.run { listOf(noise, noiseNew, drawn, noiseMarks) }, game.turnTo(person.id).view.run { listOf(noise, noiseNew, drawn, noiseMarks) })
        assertTrue(together.size > 5, "Only ${together.size}")
    }

    /** Done when, W-112: searching is something you see, and no turn of it takes longer than before. */
    @Test
    fun `whoever searches works at one thing after the other, and every find comes out of one of them`() {
        var walks = 0
        for ((one, motion) in moving.filter { (one, _) -> one.action.wants is IndoorAction.Search }) {
            val digs = motion.digs.filter { it.at != null }.ifEmpty { continue }
            assertTrue(digs.size >= motion.strokes.count { stroke -> digs.any { it.start in stroke.start..<stroke.end } })
            // Whoever had to come there first takes longer in that turn.
            if (one.action is IndoorAction.Search) for (stroke in motion.strokes) assertTrue(digs.filter { it.start in stroke.start..<stroke.end }.let { it.isEmpty() || it.last().end - it.first().start <= Ms.ROUND }, "$motion")
            for (loot in motion.loot) assertTrue(digs.any { it.at == loot.from && it.end <= loot.at }, "$motion")
            for ((first, second) in motion.loot.zipWithNext()) assertTrue(second.at >= first.at + Ms.NEXT && (second.row != first.row || second.at >= first.at + Ms.FIND + Ms.STOW), "Two at once in $motion")
            walks += motion.survivor.size
        }
        assertTrue(walks > 100, "Only $walks")
    }

    /** Done when, W-104: everything moves. */
    @Test
    fun `strikes, falls, bites and doors can be seen`() {
        val all = moving.map { it.second }
        for ((_, motion) in moving.filter { (one, _) -> one.action is FightAction.Strike || one.action is FightAction.Shove }) assertTrue(motion.attack != null || motion.survivor.isNotEmpty(), "$motion")
        assertTrue(all.any { it.swings.any { swing -> swing.shuts } } && all.any { motion -> motion.beats.any { it.event is FightEvent.DeadFell } } && all.any { motion -> motion.beats.any { it.event is FightEvent.DeadGotUp } })
        for ((one, motion) in moving) for (beat in motion.beats.filter { it.event is FightEvent.PersonBitten }) {
            val stage = stage(one)
            val by = beat.event.dead()!!
            val poses = listOf(beat.at - Ms.LUNGE, beat.at).map { now -> stage.dead(now).firstOrNull { it.enemy.id == by }?.pose?.at to stage.people(now).firstOrNull { it.person.id == beat.event.victim() }?.pose?.at }
            val far = poses.mapNotNull { (at, you) -> if (at == null || you == null) null else (at - you).getDistance() }
            if (far.size == 2) assertTrue(far[1] < far[0], "Nobody lunges in $motion")
        }
    }

    @Test
    fun `the dead that nobody sees are left out`() {
        for ((one, motion) in moving) {
            val known: Set<EnemyId> = (one.before.view.plan.enemies + one.after.view.plan.enemies + one.before.view.subjects.mapNotNull { it.foe?.id } + one.after.view.subjects.mapNotNull { it.foe?.id }).map { if (it is PlanEnemy) it.id else it as EnemyId }.toSet()
            assertTrue(known.containsAll(motion.dead.keys + motion.beats.filter { it.event !is IndoorEvent.Stopped }.mapNotNull { it.event.dead() }))
        }
    }
}
