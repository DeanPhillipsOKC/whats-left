package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.Area
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.SearchState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the floor plan has on the phone, in dp. */
private val CANVAS = Size(424f, 372f)

class PlanLayoutTest {
    private val content = loadContent()

    /** A little wider than the real letters, so that whatever fits here fits on the phone. */
    private val measure = Measure { name, size, _ ->
        val lines = name.split('\n')
        Size(lines.maxOf { it.length } * size * 0.56f, lines.size * size * 1.2f)
    }

    /** Different plans from runs that are played by tapping any button. */
    private val plans: List<PlanView> by lazy {
        (1L..200L).flatMap { seed ->
            val dice = RandomStream(seed)
            generateSequence(RaidGame.start(content, seed).goIn()) { game ->
                val view = game.view
                val choices = (view.subjects + view.ways + view.packItems).flatMap { it.choices } + view.next?.places.orEmpty().map { it.choice }
                if (choices.isEmpty()) null else game.after(choices[dice.nextInt(choices.size)].action).goIn()
            }.map { it.view.plan }.toList()
        }.distinct()
    }

    @Test
    fun `nothing on the plan covers anything else`() {
        val problems = plans.flatMap { plan ->
            val layout = PlanLayout(plan, CANVAS, 1f, measure)
            val packed = plan.isPacked()
            val tokens = layout.dead.map { it.at to it.radius } + layout.survivor + layout.letters.map { it.at to layout.letterRadius }
            buildList {
                if (layout.dead.size != plan.enemies.size || layout.names.size != plan.rooms.size) add("something is missing")
                for ((index, one) in tokens.withIndex()) {
                    for (other in tokens.drop(index + 1)) {
                        if (!packed && (one.first - other.first).getDistance() < one.second + other.second - 0.01f) add("two circles overlap")
                    }
                    for (name in layout.names) if (distance(one.first, name.area) < one.second) add("a circle covers ${name.text}")
                }
                for ((index, one) in layout.names.withIndex()) {
                    if (layout.names.drop(index + 1).any { it.area.overlaps(one.area) }) add("two names overlap")
                    if (one.area.left < 0 || one.area.top < 0 || one.area.right > CANVAS.width || one.area.bottom > CANVAS.height) {
                        add("${one.text} leaves the screen")
                    }
                }
                for (name in layout.names) {
                    val (from, to) = name.pointer ?: continue
                    if (tokens.any { crosses(from, to, Rect(it.first, it.second)) }) add("the pointer to ${name.text} runs through a circle")
                    if (layout.names.any { it != name && crosses(from, to, it.area) }) add("the pointer to ${name.text} runs through a name")
                }
                for (dead in layout.dead) {
                    val heading = dead.enemy.heading ?: continue
                    if (layout.names.any { crosses(dead.at, layout.middle(heading), it.area) }) add("a path runs through a name")
                }
            }.map { "$it: $plan" }
        }
        assertTrue(plans.any { plan -> plan.enemies.groupBy { it.room }.any { it.value.size >= 4 } }, "No crowded room to test")
        val packed = plans.count { it.isPacked() }
        assertTrue(packed < plans.size / 20, "$packed of ${plans.size} plans are too crowded to check")
        assertTrue(problems.isEmpty(), "${problems.size} problems in ${plans.size} plans, such as ${problems.take(3).joinToString("\n")}")
    }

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
                for (shape in furnish(room, plan.ways.map { it.spot })) {
                    val taken = when (shape) {
                        is Shape.Block -> shape.area
                        is Shape.Round -> Rect(shape.center, shape.radius)
                        is Shape.Line -> Rect(shape.from, 0f)
                    }.let { Rect(layout.corner + it.topLeft * layout.square, layout.corner + it.bottomRight * layout.square) }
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
            val room = PlanRoom(type.id, type.name, Area(0, 0, 4, 4), SearchState.UNTOUCHED, here = false)
            assertTrue(furnish(room, emptyList()).isNotEmpty(), type.name)
        }
    }

    /** Five circles or more in a room of the smallest size cannot always lie side by side, so there they may overlap. */
    private fun PlanView.isPacked(): Boolean {
        val here = rooms.first { it.here }.area
        val circles = 1 + enemies.count { it.room == here } + ways.count { it.label != null }
        return here.width == 2 && here.height == 2 && circles >= 5
    }

    private fun distance(at: Offset, area: Rect) =
        (at - Offset(at.x.coerceIn(area.left, area.right), at.y.coerceIn(area.top, area.bottom))).getDistance()
}
