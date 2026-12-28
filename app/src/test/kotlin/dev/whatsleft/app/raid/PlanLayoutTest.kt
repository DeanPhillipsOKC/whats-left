package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.Area
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the floor plan has on the phone, in dp. */
private val CANVAS = Rect(0f, 149f, 448f, 603f)

class PlanLayoutTest {
    private val content = loadContent()

    /** A little wider than the real letters, so that whatever fits here fits on the phone. */
    private val measure = Measure { name, size ->
        val lines = name.split('\n')
        Size(lines.maxOf { it.length } * size * 0.56f, lines.size * size * 1.2f)
    }

    /** Different plans from runs that are played by tapping any button. */
    private val plans: List<PlanView> by lazy {
        (1L..200L).flatMap { seed ->
            val dice = RandomStream(seed)
            generateSequence(RaidGame.start(content, seed).goIn()) { game ->
                val view = game.view
                val choices = (view.subjects + view.ways + view.packItems).flatMap { it.choices }
                if (game.isOut) game.onward(content).goIn() else if (choices.isEmpty()) null else game.after(choices[dice.nextInt(choices.size)].action)
            }.map { it.view.plan }.toList()
        }.distinct()
    }

    @Test
    fun `nothing on the plan covers anything else`() {
        val problems = plans.flatMap { plan ->
            val layout = PlanLayout(plan, CANVAS, 1f, measure)
            val packed = plan.isPacked()
            val people = layout.dead.map { it.at to it.radius } + layout.survivor
            val letters = layout.letters.map { it.at to layout.letterRadius }
            val marks = layout.marks.map { it.at to layout.letterRadius }
            val numbers = layout.dead.map { it.number to layout.numberRadius }
            buildList {
                if (layout.dead.size != plan.enemies.size || layout.marks.size != plan.marks.size) add("something is missing")
                for (mark in layout.marks) if (plan.rooms.any { room -> room.area != mark.mark.room && layout.screen(room.area).contains(mark.at) }) add("${mark.mark.name} is in the wrong room")
                for ((what, circles) in listOf("people, letters and marks" to people + letters + marks, "badges" to letters + marks + numbers)) {
                    for ((index, one) in circles.withIndex()) for (other in circles.drop(index + 1)) {
                        if (!packed && (one.first - other.first).getDistance() < one.second + other.second - 0.01f) add("two $what overlap")
                    }
                }
                for ((index, one) in layout.names.withIndex()) {
                    if ((people + letters + marks).any { distance(it.first, one.area) < it.second }) add("a circle covers ${one.text}")
                    if (layout.names.drop(index + 1).any { it.area.overlaps(one.area) }) add("two names overlap")
                    if (!layout.screen(one.room.area).run { contains(one.area.topLeft) && contains(one.area.bottomRight) }) add("${one.text} leaves its room")
                }
                for ((at, radius) in numbers) if (!CANVAS.deflate(radius).contains(at)) add("a number leaves the map")
                for (dead in layout.dead) {
                    val heading = dead.enemy.heading ?: continue
                    if (layout.names.any { crosses(dead.at, layout.middle(heading), it.area) }) add("a path runs through a name")
                }
            }.map { "$it: $plan" }
        }
        assertTrue(plans.any { plan -> plan.enemies.groupBy { it.room }.any { it.value.size >= 4 } }, "No crowded room to test")
        val packed = plans.count { it.isPacked() }
        assertTrue(packed < plans.size / 10, "$packed of ${plans.size} plans are too crowded to check")
        assertTrue(problems.isEmpty(), "${problems.size} problems in ${plans.size} plans, such as ${problems.take(3).joinToString("\n")}")
    }

    @Test
    fun `every room you are not in has its name, unless the dead fill it, and seldom on furniture`() {
        var named = 0
        var covering = 0
        for (plan in plans) {
            val layout = PlanLayout(plan, CANVAS, 1f, measure)
            assertTrue(layout.names.none { it.room.here })
            for (room in plan.rooms.filter { !it.here }) {
                val name = layout.names.firstOrNull { it.room == room }
                if (name == null) assertTrue(plan.enemies.any { it.room == room.area }, "${room.name} has no name") else named++
                if (name != null && furnish(room, plan.ways.map { it.spot }).any { layout.screen(it.area).overlaps(name.area) }) covering++
            }
        }
        assertTrue(covering < named / 5, "$covering of $named names lie on furniture")
    }

    @Test
    fun `light stays in rooms that have been seen, but for a little behind an open door`() {
        for (plan in plans) {
            val rooms = plan.rooms.map { room -> room.area.run { Rect(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()) } }
            val from = PlanLayout(plan, CANVAS, 1f, measure).run { (survivor.first - corner) / square }
            val shade = Shade(plan)
            for (to in beam(from, shade) { 1f }) {
                val dark = rooms.minOf { distance(to, it) }
                val door = shade.curtains.minOfOrNull { (between(it.from, it.to, 0.5f) - to).getDistance() } ?: 100f
                assertTrue(dark < 0.2f || door < 1.5f, "Light at $to in $plan")
            }
        }
    }

    private fun PlanLayout.screen(area: Rect) = Rect(corner + area.topLeft * square, corner + area.bottomRight * square)

    @Test
    fun `names never break inside a word`() {
        for (plan in plans) {
            for (name in PlanLayout(plan, CANVAS, 1f, measure).names) assertEquals(name.room.name, name.text.replace('\n', ' '))
        }
    }

    @Test
    fun `furniture keeps clear of doors and windows and stays in its room`() {
        for (plan in plans) {
            val layout = PlanLayout(plan, CANVAS, 1f, measure)
            for (room in plan.rooms) {
                val area = layout.screen(room.area)
                for (thing in furnish(room, plan.ways.map { it.spot })) {
                    val taken = layout.screen(thing.area)
                    assertTrue(area.contains(taken.topLeft) && area.contains(taken.bottomRight), "Furniture outside the ${room.name}")
                    assertTrue(plan.ways.none { distance(layout.middle(it.spot), taken) < layout.square * 0.1f }, "Furniture blocks a way")
                }
            }
        }
    }

    @Test
    fun `furniture says nothing about searching or who is there`() {
        for (room in plans.flatMap { it.rooms }.distinctBy { it.type to it.area }) {
            val before = furnish(room.copy(search = SearchState.UNTOUCHED, here = false), emptyList())
            assertEquals(before, furnish(room.copy(search = SearchState.SEARCHED_CAREFULLY, here = true), emptyList()))
        }
    }

    @Test
    fun `every type of room has furniture`() {
        for (type in content.rooms.values) {
            val room = PlanRoom(type.id, type.name, Area(0, 0, 4, 4), SearchState.UNTOUCHED, here = false, RoomId(0))
            assertTrue(furnish(room, emptyList()).isNotEmpty(), type.name)
        }
    }

    /** Five circles or more in a room of the smallest size cannot always lie side by side, and neither can ten in the next size. */
    private fun PlanView.isPacked(): Boolean {
        val here = rooms.first { it.here }.area
        val circles = 1 + enemies.count { it.room == here } + ways.count { it.label != null } + marks.count { it.room == here }
        return circles >= mapOf(4 to 5, 6 to 10).getOrDefault(here.width * here.height, Int.MAX_VALUE)
    }

    private fun distance(at: Offset, area: Rect) =
        (at - Offset(at.x.coerceIn(area.left, area.right), at.y.coerceIn(area.top, area.bottom))).getDistance()
}
