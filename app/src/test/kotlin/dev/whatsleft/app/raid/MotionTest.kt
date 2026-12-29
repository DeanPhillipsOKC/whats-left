package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.whatsleft.content.loadContent
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.combat.CombatEvent
import dev.whatsleft.engine.raid.RaidAction
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.Area
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot
import dev.whatsleft.worldgen.FurniturePlacer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private val CANVAS = Rect(0f, 149f, 448f, 603f)

class MotionTest {
    private val content = loadContent()
    private val placer = FurniturePlacer(content)
    private val measure = Measure { name, size ->
        val lines = name.split('\n')
        Size(lines.maxOf { it.length } * size * 0.56f, lines.size * size * 1.2f)
    }

    private class Played(val before: RaidGame, val action: GameAction, val after: RaidGame)

    /** Every action of random runs that hardly ever leave. */
    private val played: List<Played> by lazy {
        (1L..50L).flatMap { seed ->
            val dice = RandomStream(seed)
            var game = RaidGame.start(content, seed).goIn()
            buildList {
                while (game.summary == null && size < 120) {
                    if (game.isOut) game = game.onward(content).goIn()
                    val view = game.view
                    val all = (view.subjects + view.ways + view.packItems).flatMap { it.choices }
                    val choices = all.filter { it.action !is RaidAction.Leave }.ifEmpty { all }
                    val action = choices[dice.nextInt(choices.size)].action
                    val next = game.after(action)
                    add(Played(game, action, next))
                    game = next
                }
            }
        }
    }

    private fun stage(played: Played): Stage {
        val plan = played.after.view.plan
        val motion = played.after.motion
        return Stage(PlanLayout(motion?.before ?: plan, CANVAS, 1f, measure), PlanLayout(plan, CANVAS, 1f, measure), played.after.traces, motion, 1f)
    }

    @Test
    fun `every motion ends as the still picture`() {
        for (one in played) {
            val moved = stage(one)
            val plan = PlanLayout(one.after.view.plan, CANVAS, 1f, measure)
            val still = Stage(plan, plan, one.after.traces, null, 1f)
            assertEquals(still.survivor(0), moved.survivor(AT_REST))
            assertEquals(still.dead(0).associateBy { it.enemy.id }, moved.dead(AT_REST).associateBy { it.enemy.id })
            assertEquals(1f, moved.soaked(AT_REST))
            assertEquals(still.light(0), moved.light(AT_REST))
            assertEquals(still.night(0), moved.night(AT_REST))
        }
    }

    @Test
    fun `what there is to hear comes from what there is to see`() {
        val heard = mutableSetOf<Moment>()
        for (one in played) {
            val motion = one.after.motion ?: continue
            val cues = soundsOf(motion, one.after.view.noiseMarks)
            heard += cues.map { it.moment }
            val seen = motion.beats.map { it.at } + motion.strokes.map { it.start } + motion.digs.map { it.start } + motion.survivor.flatMap { leg -> (0..2).map { leg.start + leg.length * it / 3 } }
            for (cue in cues) assertTrue(cue.at in seen, "$cue")
            for (cue in cues) assertTrue(cue.moment != Moment.DANGER || cue.level in 1..3, "$cue")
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
            assertEquals(0f, stage(Played(one.after, one.action, one.after)).survivor(AT_REST).alpha)
            assertEquals(1f to 1f, stage.survivor(0).alpha to stage.light(0))
            assertEquals(Ms.LEAVE, one.after.motion!!.survivor.single().length)
        }
        for (one in died) {
            val at = one.after.motion!!.beats.single { it.event is RaidEvent.SurvivorDied }.at
            assertEquals(listOf(0f, 1f), listOf(at, at + Ms.LAMP_OUT).map(stage(one)::night))
            assertEquals(0f, stage(one).light(AT_REST))
        }
    }

    @Test
    fun `the heart is heard once, when health gets low`() {
        for (one in played.filter { it.after.view.health.value > 0 && it.after.view.building == it.before.view.building }) {
            // Somebody who heals and is hurt on the same turn may get there twice.
            if (one.after.motion?.beats.orEmpty().any { (it.event as? SharedEvent.SurvivorRestored)?.let { restored -> restored.health > 0 } == true }) continue
            val low = one.before.view.health.value > LOW && one.after.view.health.value in 1..LOW
            val beats = one.after.motion?.let { soundsOf(it, one.after.view.noiseMarks) }.orEmpty().count { it.moment == Moment.WEAK }
            assertEquals(if (low) 1 else 0, beats)
        }
    }

    @Test
    fun `the survivor goes through the door of the button`() {
        val walks = played.filter { it.action is RaidAction.Move }
        assertTrue(walks.size > 100, "Only ${walks.size} walks")
        for (one in walks) {
            val way = one.before.view.ways.first { way -> way.choices.any { it.action == one.action } }
            val door = one.before.view.plan.ways.first { it.label == way.label }.spot
            val motion = assertNotNull(one.after.motion)
            assertEquals(listOf(door), motion.survivor.flatMap { it.path }.flatMap { it.doors() }.map { it.spot }.distinct())
            assertEquals(one.after.view.turn - one.before.view.turn, motion.survivor.size)
        }
    }

    @Test
    fun `everybody stays inside the rooms and only leaves them through a door`() {
        var walks = 0
        for (one in played) {
            val motion = one.after.motion ?: continue
            val stage = stage(one)
            val layout = PlanLayout(one.after.view.plan, CANVAS, 1f, measure)
            val rooms = one.after.view.plan.rooms.map { layout.screen(it.area) }
            // From the cellar the doors of the room above it are out of sight, and the dead still go through them.
            val used = motion.dead.values.flatten().flatMap { it.path }.flatMap { it.doors() }.map { it.spot }
            val doors = ((one.before.view.plan.ways + one.after.view.plan.ways).map { it.spot } + used).distinct().map(layout::middle)
            for (now in 0..motion.busy step 8) {
                val people = stage.dead(now).filter { it.enemy.id in motion.dead }.map { it.pose.at }.also { walks += it.size } + stage.survivor(now).at
                for (at in people) {
                    // Between two rooms there is only the wall, and that is crossed in a doorway.
                    val clear = rooms.any { it.deflate(3f).contains(at) } || doors.any { (it - at).getDistance() < layout.square * 0.5f }
                    assertTrue(clear, "Somebody is in a wall at $at, $now of ${one.action}, squares of ${layout.square}, rooms $rooms, doors $doors: $motion")
                }
            }
        }
        assertTrue(walks > 1000, "Only $walks moments with somebody walking")
    }

    @Test
    fun `nobody jumps`() {
        for (one in played) {
            val motion = one.after.motion ?: continue
            val stage = stage(one)
            var last = stage.survivor(0).at to stage.dead(0).associate { it.enemy.id to it.pose.at }
            for (now in 4..motion.busy step 4) {
                val next = stage.survivor(now).at to stage.dead(now).associate { it.enemy.id to it.pose.at }
                val steps = next.second.mapNotNull { (id, at) -> last.second[id]?.let { (at - it).getDistance() } } + (next.first - last.first).getDistance()
                // At most 600 dp across the plan in 300 ms, at the fastest moment.
                assertTrue(steps.all { it < 18f }, "A step of ${steps.max()} at $now of ${one.action}: $motion")
                last = next
                if (stage.survivor(now + 4).alpha == 0f) break
            }
        }
    }

    @Test
    fun `there is one stroke for each turn`() {
        val lengths = mutableSetOf<Int>()
        for (one in played) {
            val motion = one.after.motion ?: continue
            assertEquals(one.after.view.turn - one.before.view.turn, motion.strokes.size, "${one.action}")
            assertTrue(motion.strokes.zipWithNext().all { (first, second) -> first.end <= second.start } && motion.strokes.last().end <= motion.busy)
            assertEquals(motion.strokes.size, motion.turnsOver(motion.busy))
            lengths += motion.strokes.size
        }
        assertTrue(lengths.containsAll(listOf(1, 2, 3)))
    }

    /** What comes in on turn 2 shows after stroke 2 and before stroke 3, and hits come one at a time. */
    @Test
    fun `whatever happens partway shows on its own turn`() {
        var partway = 0
        var pairs = 0
        for (one in played) {
            val motion = one.after.motion ?: continue
            for (beat in motion.beats) {
                val turn = beat.turn ?: continue
                assertTrue(beat.at >= motion.strokes[turn].end, "$beat is too early in $motion")
                motion.strokes.getOrNull(turn + 1)?.let {
                    assertTrue(beat.at <= it.start, "$beat is too late in $motion")
                    partway++
                }
            }
            val hits = motion.beats.filter { it.event is CombatEvent.SurvivorHurt || it.event is CombatEvent.EnemyMissed }.map { it.at }
            assertTrue(hits.zipWithNext().all { (first, second) -> second - first >= Ms.HIT })
            if (hits.size > 1) pairs++
            assertEquals(one.before.view.health.value - motion.damageTaken(motion.busy) + motion.beats.sumOf { (it.event as? SharedEvent.SurvivorRestored)?.health ?: 0 }, one.after.view.health.value)
        }
        assertTrue(partway > 50 && pairs > 10, "$partway partway and $pairs pairs of hits")
    }

    @Test
    fun `a search goes to one place for each turn, and what is found rises from there`() {
        var onTheMove = 0
        for (one in played.filter { it.action is RaidAction.Search }) {
            val motion = one.after.motion!!
            // Someone who wakes at once was hiding here.
            val here = one.before.view.plan.run { rooms.first { it.here }.area.let { room -> enemies.any { it.room == room } } } ||
                motion.beats.any { it.at == 0 && it.event is CombatEvent.EnemyWoke }
            if (here) assertTrue(motion.digs.isEmpty()) else assertEquals(0, motion.digs.first().stop)
            // It ends early when the dead come in.
            val comes = motion.beats.firstOrNull { !it.far && (it.event is CombatEvent.EnemyAppeared || it.event is CombatEvent.EnemyMoved) }
            if (!here && comes == null) assertEquals(motion.strokes.indices.toList(), motion.digs.map { it.stop })
            for (dig in motion.digs) assertTrue(motion.strokes[dig.stop].let { dig.start > it.start && dig.start + Ms.DIG == it.end })
            assertTrue(motion.loot.zipWithNext().all { (first, second) -> second.at >= first.at + Ms.FIND + Ms.STOW }, "Two at once in $motion")
            for (loot in motion.loot) loot.stop?.let { assertTrue(loot.at >= motion.strokes[it].end) }
            if (motion.loot.any { it.at < motion.strokes.last().end }) onTheMove++
        }
        assertTrue(onTheMove > 10, "$onTheMove")
    }

    @Test
    fun `in every type of room there are three places to search, and the way there goes around the furniture`() {
        val doors = listOf(listOf(WallSpot(1, 0, Side.TOP)), listOf(WallSpot(0, 1, Side.LEFT), WallSpot(1, 1, Side.BOTTOM)))
        for (type in content.rooms.values) for ((width, height) in listOf(2 to 2, 3 to 2, 2 to 4, 4 to 4, 8 to 4)) for (spots in doors) {
            val ways = spots.mapIndexed { index, spot -> PlanWay(PassageId(index), if (spot.side == Side.BOTTOM) spot.copy(y = height - 1) else spot, WayLook.OPEN_DOOR, "A", labelInside = true) }
            val area = Area(0, 0, width, height)
            val room = PlanRoom(type.id, type.name, area, SearchState.UNTOUCHED, here = true, RoomId(0), placer.furnish(type.id, area, ways.map { it.spot }, RandomStream(width * 10L + height)))
            val layout = PlanLayout(PlanView(8, 8, listOf(room), ways, emptyList()), CANVAS, 1f, measure)
            val floor = layout.screen(room.area).deflate(RoomArt.THICK * layout.square)
            val things = furnish(room).map { Rect(layout.corner + it.area.topLeft * layout.square, layout.corner + it.area.bottomRight * layout.square) }
            val stops = layout.stops
            assertEquals(3, stops.size)
            assertTrue(stops.map { it.at }.zipWithNext().all { (one, other) -> (one - other).getDistance() > 10 }, "Two stops in one place in $room: $stops")
            for (stop in stops) {
                assertTrue(floor.contains(stop.at) && things.none { it.contains(stop.at) }, "On top of something in $room")
                assertTrue((stop.at - stop.target).getDistance() < layout.square * 1.3f, "Out of reach in $room")
            }
            for ((from, to) in (listOf(layout.survivor.first) + stops.map { it.at } + layout.survivor.first).zipWithNext()) {
                val route = layout.route(from, to)
                assertEquals(from to to, route.first() to route.last())
                assertTrue(route.all(floor::contains), "Through a wall in $room")
                for ((one, other) in route.zipWithNext()) assertTrue(things.none { crosses(one, other, it.deflate(1f)) }, "Over the furniture in $room: $route")
            }
        }
    }

    @Test
    fun `the dead in unseen rooms are left out`() {
        for (one in played) {
            val known = (one.before.view.plan.enemies + one.after.view.plan.enemies).map { it.id }.toSet()
            assertTrue(known.containsAll(one.after.motion?.dead?.keys.orEmpty().filter { id -> one.after.motion!!.dead.getValue(id).all { Point.End in it.path } }))
        }
    }

    private fun Point.doors(): List<Point.Door> = when (this) {
        is Point.Door -> listOf(this)
        is Point.Part -> from.doors() + to.doors()
        else -> emptyList()
    }
}
