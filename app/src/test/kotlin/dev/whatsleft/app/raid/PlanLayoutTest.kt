package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.whatsleft.content.loadContent
import dev.whatsleft.model.Area
import dev.whatsleft.model.Box
import dev.whatsleft.model.Furniture
import dev.whatsleft.model.Place
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Side
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the floor plan has on the phone, in dp, and one square from close by. */
private val CANVAS = Rect(0f, 149f, 448f, 603f)
internal const val SQUARE = 448 / Camera.ACROSS

class PlanLayoutTest {
    private val content = loadContent()

    /** Different moments from runs that are played by tapping anything. */
    private val games: List<RaidGame> by lazy {
        (1L..60L).flatMap { seed ->
            val dice = RandomStream(seed)
            generateSequence(RaidGame.start(content, seed).goIn()) { game -> if (game.isOut) game.onward(content).goIn() else game.tap(dice)?.let(game::after) }.filter { it.view.status == RaidStatus.ACTIVE }.take(150).toList()
        }.distinctBy { it.view.plan }
    }
    private val plans get() = games.map { it.view.plan }

    private fun layout(plan: PlanView) = PlanLayout(plan, SQUARE, 1f)

    @Test
    fun `letters and marks never cover each other and stay in their rooms`() {
        val problems = plans.flatMap { plan ->
            val layout = layout(plan)
            val circles = layout.letters.map { it.at } + layout.marks.map { it.at }
            buildList {
                if (layout.marks.size != plan.marks.size || layout.letters.size != plan.ways.count { it.label != null }) add("something is missing")
                for (mark in layout.marks) if (plan.rooms.any { room -> room.area != mark.mark.room && layout.screen(room.area).contains(mark.at) }) add("${mark.mark.name} is in the wrong room")
                for (letter in layout.letters) if (!layout.screen(layout.here).contains(letter.at)) add("${letter.label} is outside")
                for ((index, one) in circles.withIndex()) for (other in circles.drop(index + 1)) if ((one - other).getDistance() < 2 * layout.letterRadius - 0.01f) add("two overlap")
            }.map { "$it: $plan" }
        }
        assertTrue(problems.isEmpty(), "${problems.size} problems in ${plans.size} plans, such as ${problems.take(3).joinToString("\n")}")
    }

    /** Done when, W-104: tap one of the dead to choose it, and the floor to walk. */
    @Test
    fun `a tap finds whatever is under it, from close by and from far away`() {
        var walks = 0
        var all = 0
        val covered = mutableListOf<String>()
        for ((index, game) in games.withIndex()) {
            val plan = game.view.plan
            val layout = layout(plan)
            val camera = Camera(layout.size, CANVAS)
            val reach = game.near
            for (zoom in listOf(1f, camera.far)) {
                fun tap(place: Place) = layout.tapAt(layout.at(place.squares()), reach, zoom)
                for (enemy in plan.enemies) {
                    // Somebody in front may cover the feet, but never all of one.
                    val front = plan.enemies.filter { it.at.y >= enemy.at.y }.map { Tap.Choose(Pick.Dead(it.id)) } + plan.alive()
                    assertTrue(tap(enemy.at) in front, "${enemy.id}")
                    val body = (0..8).map { enemy.at.squares() - Offset(0f, it * 0.1f) } + listOf(-0.3f, 0.3f).map { enemy.at.squares() + Offset(it, 0f) }
                    all++
                    if (body.none { layout.tapAt(layout.at(it), reach, zoom) == Tap.Choose(Pick.Dead(enemy.id)) }) covered += "${enemy.id} of ${plan.enemies.map { it.id to it.at }}"
                }
                for (letter in layout.letters) (layout.tapAt(letter.at, reach, zoom).takeIf { it !in plan.alive() } as Tap.Choose?)?.let { assertTrue(it.pick == Pick.Way(letter.way) || it.pick is Pick.Dead || it.pick is Pick.Way && zoom < 1f || it.pick is Pick.Prize || it.pick is Pick.Feature, "$it for ${letter.label}") }
                for (mark in layout.marks) mark.mark.pick?.let { pick -> assertTrue(layout.tapAt(mark.at, reach, zoom).let { it == Tap.Choose(pick) || it in plan.alive() || (it as Tap.Choose).pick is Pick.Dead || zoom < 1f }) }
                // Nobody needs a steady hand, but nobody walks somewhere else either.
                for (place in reach.filter { it.below == plan.below }.some(index)) {
                    val tap = tap(place) as? Tap.Walk ?: continue
                    walks++
                    assertEquals(place, tap.to)
                }
            }
        }
        assertTrue(walks > 5_000, "Only $walks")
        // In the middle of a dense crowd one can be behind all the others.
        assertTrue(covered.size * 200 < all, "${covered.size} of $all: $covered")
    }

    @Test
    fun `all of the floor that can be reached can be tapped, but for what stands on it`() {
        for (game in games.filter { it.view.plan.enemies.isEmpty() && it.view.plan.alive().isEmpty() }.distinctBy { game -> game.view.plan.run { rooms.map { it.area to it.here } to ways.map { it.look } } }) {
            val layout = layout(game.view.plan)
            val reach = game.near
            val rooms = game.view.plan.rooms.map { layout.screen(it.area) }
            val here = reach.filter { place -> place.below == game.view.plan.below && rooms.any { it.contains(layout.at(place.squares())) } }.ifEmpty { continue }
            val tapped = here.count { layout.tapAt(layout.at(it.squares()), reach) is Tap.Walk }
            // A small room with many doors is mostly doors.
            assertTrue(tapped > here.size / 3 || here.size < 20, "$tapped of ${here.size}: ${here.groupingBy { layout.tapAt(layout.at(it.squares()), reach)?.let { tap -> (tap as? Tap.Choose)?.pick?.toString() ?: "walk" } }.eachCount()}")
        }
    }

    /** Done when, W-111: an arrow for a bite never covers a face, and a letter or a mark never covers anybody. */
    @Test
    fun `nothing is drawn over a face`() {
        var bites = 0
        for (plan in plans) {
            val layout = layout(plan)
            // A small room can be full of them.
            for (at in layout.letters.map { it.at } + layout.marks.map { it.at }) if (layout.bodies.any { it.contains(at) }) assertTrue(plan.enemies.size > 3, "$at: $plan")
            for ((from, tip) in layout.bites) {
                bites++
                // It starts at its own feet, and stays nearer to them than to those of any other that bites.
                val biters = plan.enemies.filter { it.bites != null }.sortedBy { (layout.feet(it.at) - from).getDistance() }
                assertTrue((layout.feet(biters[0].at) - from).getDistance() < 0.3f * SQUARE, "$from: $plan")
                val feet = plan.people.map { it.at } + plan.enemies.filter { !it.isDown }.map { it.at }
                // Over a face it goes behind them.
                val over = feet.filter { place -> listOf(from, between(from, tip, 0.5f), tip).any { (layout.at(place.squares() - Offset(0f, 0.5f)) - it).getDistance() < 0.15f * SQUARE } }
                assertTrue(over.all { layout.covers(from to tip, layout.at(it.squares())) }, "$from: $plan")
            }
        }
        assertTrue(bites > 100, "Only $bites")
    }

    /** Whoever comes for somebody is on the map, or there is a sign at its edge. */
    @Test
    fun `the dead who are after somebody are never out of sight`() {
        var signs = 0
        for (plan in plans) {
            val layout = layout(plan)
            val camera = Camera(layout.size, CANVAS)
            val corner = camera.corner(layout.middle(CANVAS), 1f)
            val pointers = camera.pointers(layout, corner, 1f)
            assertEquals(layout.awake.filterNot { (_, body) -> CANVAS.contains(corner + body.center) }.map { it.first }, pointers.map { it.id })
            assertTrue(pointers.all { CANVAS.contains(it.at) })
            for ((index, one) in pointers.withIndex()) assertTrue(pointers.drop(index + 1).none { (it.at - one.at).getDistance() < 2 * layout.letterRadius }, "Two signs in one place: $plan")
            signs += pointers.size
        }
        assertTrue(signs > 10, "Only $signs")
    }

    /** Done when, W-104: the camera follows, and the whole building can be seen. */
    @Test
    fun `the camera keeps the survivor in view, and from far away it shows everything`() {
        for (plan in plans) {
            val layout = layout(plan)
            val camera = Camera(layout.size, CANVAS)
            val you = layout.at(plan.you.at.squares())
            // Everybody it is around is all on the map, also at the edge of a building.
            val near = camera.corner(layout.middle(CANVAS), 1f)
            assertTrue(CANVAS.contains(near + you + Offset(0f, 0.1f * SQUARE)) && CANVAS.contains(near + you - Offset(0f, 0.7f * SQUARE)))
            assertEquals(CANVAS.center.y, (near + layout.middle(CANVAS)).y, 0.1f)
            val corner = camera.corner(you, 0f)
            assertTrue(CANVAS.inflate(0.1f).run { contains(corner) && contains(corner + Offset(layout.size.width, layout.size.height) * camera.far) })
            // A square is large enough for a finger.
            assertTrue(layout.square >= 48)
        }
    }

    @Test
    fun `light stays in rooms that have been seen, but for a little behind an open door`() {
        for (plan in plans) {
            val rooms = plan.rooms.map { room -> room.area.run { Rect(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()) } }
            // In a doorway there are two rooms, and both are seen.
            if (plan.you.at.squares().let { you -> rooms.none { it.deflate(0.2f).contains(you) } }) continue
            val shade = Shade(plan)
            for (to in beam(plan.you.at.squares(), shade) { 1f }) {
                val dark = rooms.minOf { distance(to, it) }
                val door = shade.curtains.minOfOrNull { (between(it.from, it.to, 0.5f) - to).getDistance() } ?: 100f
                assertTrue(dark < 0.2f || door < 1.5f, "Light at $to in $plan")
            }
        }
    }

    /** Whoever else stands here, dead or not, can be in front of what lies behind. */
    private fun PlanView.alive(): List<Tap> = listOfNotNull(waiting?.let { Tap.Choose(Pick.Somebody) })

    /** Every seventh of them, and others for the next moment. */
    private fun <T> List<T>.some(from: Int) = filterIndexed { index, _ -> index % 7 == from % 7 }

    private fun PlanLayout.screen(area: Rect) = Rect(at(area.topLeft), at(area.bottomRight))

    @Test
    fun `furniture keeps clear of doors and windows and stays in its room`() {
        for (plan in plans) {
            val layout = layout(plan)
            for (room in plan.rooms) {
                val area = layout.screen(room.area)
                for (thing in furnish(room.copy(furniture = room.furniture.filter { !it.fallen }))) {
                    val taken = layout.screen(thing.area)
                    assertTrue(area.contains(taken.topLeft) && area.contains(taken.bottomRight), "Furniture outside the ${room.name}")
                    assertTrue(plan.ways.none { distance(layout.middle(it.spot), taken) < layout.square * 0.1f }, "Furniture blocks a way")
                }
            }
        }
    }

    @Test
    fun `everything that can stand in a room can be drawn`() {
        for (type in content.furniture.values) {
            val thing = Furniture(type.id, Box(8, 8, type.width, type.depth), Side.TOP)
            val room = PlanRoom(content.rooms.keys.first(), "Room", Area(0, 0, 8, 8), SearchState.UNTOUCHED, here = false, RoomId(0), listOf(thing))
            assertTrue(furnish(room).single().shapes.isNotEmpty(), type.id.value)
            for (back in Side.entries) assertTrue(furnish(room.copy(furniture = listOf(thing.copy(back = back, fallen = true)))).single().shapes.isNotEmpty(), type.id.value)
        }
    }

    private fun distance(at: Offset, area: Rect) =
        (at - Offset(at.x.coerceIn(area.left, area.right), at.y.coerceIn(area.top, area.bottom))).getDistance()
}
