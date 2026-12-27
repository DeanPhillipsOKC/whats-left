package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Size
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.RandomStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private val CANVAS = Size(424f, 330f)

class MotionTest {
    private val content = loadContent()
    private val measure = Measure { name, size, _ ->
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
                    val view = game.view
                    val all = (view.subjects + view.ways + view.packItems).flatMap { it.choices } + view.next?.choices.orEmpty()
                    val choices = all.filter { it.action !is GameAction.Leave }.ifEmpty { all }
                    val action = choices[dice.nextInt(choices.size)].action
                    val next = game.after(action)
                    add(Played(game, action, next))
                    game = next.goIn()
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
            assertEquals(listOf(1f), moved.lamp(AT_REST).map { it.second }.filter { it > 0 })
        }
    }

    @Test
    fun `the survivor goes through the door of the button`() {
        val walks = played.filter { it.action is GameAction.Move }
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
            val doors = one.after.view.plan.ways.map { layout.middle(it.spot) }
            for (now in 0..motion.busy step 8) {
                val people = stage.dead(now).filter { it.enemy.id in motion.dead }.map { it.pose.at }.also { walks += it.size } + stage.survivor(now).at
                for (at in people) {
                    // Between two rooms there is only the wall, and that is crossed in a doorway.
                    val clear = rooms.any { it.deflate(3f).contains(at) } || doors.any { (it - at).getDistance() < layout.square * 0.4f }
                    assertTrue(clear, "Somebody is in a wall at $now of ${one.action}: $motion")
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
