package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.whatsleft.model.Area
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** Measures a name, which can have two lines, in letters of [size] sp. */
internal fun interface Measure {
    fun of(name: String, size: Int): Size
}

/** The letter of a way. */
internal data class LetterSpot(val label: String, val at: Offset, val way: PassageId)

/** Something to use. It is [sure] once its room has been seen, and somewhere around there before that. */
internal data class MarkSpot(val mark: PlanMark, val at: Offset, val sure: Boolean)

/** [number] is the middle of its number. */
internal data class DeadSpot(val enemy: PlanEnemy, val at: Offset, val radius: Float, val number: Offset = at)

internal data class NameSpot(val room: PlanRoom, val text: String, val size: Int, val area: Rect)

/** An arrow that points in through a door from outside. [area] holds it and its number. */
internal data class AlarmSpot(val alarm: PlanAlarm, val tip: Offset, val back: Offset, val number: Offset, val area: Rect)

/**
 * Where everything on the floor plan goes, so that nothing that matters covers anything else. [canvas] is the part of the
 * screen for the building. The room you are in has no name on the map, because the dock names it. In a crowded room next
 * door the people come before the name.
 */
internal class PlanLayout(private val plan: PlanView, private val canvas: Rect, private val dp: Float, private val measure: Measure) {
    /** Room for the arrows outside the walls. */
    private val edge = 17 * dp
    val square = minOf((canvas.width - 2 * edge) / plan.width, (canvas.height - 2 * edge) / plan.height)
    val corner = canvas.center - Offset(square * plan.width, square * plan.height) / 2f
    private val building = screen(Area(0, 0, plan.width, plan.height))

    /** Badges are smaller in a big building, where the rooms are smaller. */
    private val scale = minOf(1f, square / (46 * dp))
    val letterRadius = 13.5f * dp * scale
    val numberRadius = 11.5f * dp * scale

    /** How big people are, from an empty room to a crowded one. */
    private val radii = listOf(1f, 0.9f, 0.8f, 0.7f, 0.62f, 0.55f, 0.48f, 0.4f, 0.32f).map { it * minOf(square * 0.33f, 18 * dp) }
    private val furniture = plan.rooms.associate { room -> room.area to furnish(room, plan.ways.map(PlanWay::spot)).map { Rect(corner + it.area.topLeft * square, corner + it.area.bottomRight * square) } }

    val rooms: List<PlanRoom> get() = plan.rooms
    val weak get() = plan.weak
    val below get() = plan.below
    val dread get() = plan.dread
    val dusk get() = plan.dusk
    val fate get() = plan.fate
    val outfit get() = plan.outfit
    val whole get() = building

    /** In the corner of the room, where nobody stands. */
    val lures: List<Offset> = plan.lures.map { screen(it).topLeft + Offset(0.45f, 0.45f) * square }

    /** The room the survivor is in. */
    val here: Area = plan.rooms.first { it.here }.area

    val letters: List<LetterSpot> = placeLetters()
    val marks: List<MarkSpot> = placeMarks()
    val alarms: List<AlarmSpot> = plan.alarms.map(::placeAlarm)
    var survivor: Pair<Offset, Float> = Offset.Zero to 0f
        private set
    val dead = mutableListOf<DeadSpot>()
    val names = mutableListOf<NameSpot>()

    init {
        plan.rooms.forEach(::fill)
        val placed = mutableListOf<Offset>()
        dead.indices.forEach { index -> dead[index] = dead[index].copy(number = placeNumber(dead[index], placed).also { placed += it }) }
    }

    fun screen(area: Area) =
        Rect(corner + Offset(area.x * square, area.y * square), Size(area.width * square, area.height * square))

    /** The two ends of the opening. */
    private fun gap(spot: WallSpot): Pair<Offset, Offset> = spot.opening().let { corner + it.from * square to corner + it.to * square }

    fun middle(spot: WallSpot) = gap(spot).let { (start, end) -> (start + end) / 2f }

    /** What a tap at this point means: one of the dead, a way out, the room a way leads to, or this room. */
    fun pickAt(at: Offset): Pick? {
        val near = dead.map { Pick.Dead(it.enemy.id) to (it.at - at).getDistance() } +
            letters.map { Pick.Way(it.way) to (it.at - at).getDistance() } +
            marks.mapNotNull { spot -> spot.mark.pick?.let { it to (spot.at - at).getDistance() } } +
            plan.ways.filter { it.label != null }.map { Pick.Way(it.id) to (middle(it.spot) - at).getDistance() }
        near.minByOrNull { it.second }?.takeIf { it.second < NEAR * dp }?.let { return it.first }
        if (screen(here).contains(at)) return Pick.Here
        // On another room, or outside: the nearest way there.
        val square = (at - corner) / square
        val outside = !building.contains(at)
        if (outside && !building.inflate(edge * 2).contains(at)) return null
        return plan.ways.filter { it.label != null && !it.hatch }.filter { way ->
            val beyond = if (way.labelInside) way.spot.beyond() else Offset(way.spot.x + 0.5f, way.spot.y + 0.5f)
            val room = plan.rooms.firstOrNull { it.area.holds(beyond) }?.area
            val street = beyond.x < 0 || beyond.y < 0 || beyond.x > plan.width || beyond.y > plan.height
            if (outside) street else !street && (if (room == null) plan.rooms.none { it.area.holds(square) } else room.holds(square))
        }.minByOrNull { (middle(it.spot) - at).getDistance() }?.let { Pick.Way(it.id) }
    }

    private fun Area.holds(at: Offset) = at.x >= x && at.x < x + width && at.y >= y && at.y < y + height

    /** The middle of the square on the other side of the wall. */
    private fun WallSpot.beyond() = Offset(x + 0.5f, y + 0.5f) - inward()

    /** Beside the figure, to the upper right if possible. Never on a letter or on another number, and on somebody only if there is no other way. */
    private fun placeNumber(of: DeadSpot, placed: List<Offset>): Offset {
        val figures = dead.filter { it.enemy != of.enemy }.map { it.at to it.radius } + (if (of.enemy.room == here) listOf(survivor) else emptyList())
        val spots = listOf(0.75f, 0.95f, 1.2f, 1.6f, 2.1f, 2.7f, 3.4f).flatMap { far ->
            listOf(-45, -90, -135, 0, 180, 45, 135, 90, -20, -70, -110, -160).map { degrees ->
                val angle = degrees * PI / 180
                of.at + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (of.radius + numberRadius * far)
            }
        }
        return spots.withIndex().minBy { (index, at) ->
            val badges = placed.count { (it - at).getDistance() < 2 * numberRadius + dp } + (letters.map { it.at } + marks.map { it.at }).count { (it - at).getDistance() < letterRadius + numberRadius + dp }
            val covered = figures.sumOf { (spot, radius) -> ((radius + numberRadius * 0.7f - (spot - at).getDistance()) / dp).coerceAtLeast(0f).toDouble() }
            val named = names.count { (at - at.within(it.area)).getDistance() < numberRadius }
            (if (canvas.deflate(numberRadius).contains(at)) 0.0 else 50_000.0) + badges * 10_000 + (if (building.inflate(edge).contains(at)) 0 else 5_000) + covered * 40 + named * 60 + index
        }.value
    }

    private val floors = mutableMapOf<Area, Paths>()

    private fun floor(room: Area) = floors.getOrPut(room) {
        val radius = if (room == here) survivor.second else dead.firstOrNull { it.enemy.room == room }?.radius ?: radii.first()
        Paths(screen(room).deflate(RoomArt.THICK * square + radius * 0.8f), furniture.getValue(room), radius)
    }

    /** Where somebody who searches the room goes, one place for each turn. */
    val stops: List<Stop> by lazy { floor(here).stops(survivor.first, MOST_STOPS) }

    /** Around the furniture, when both are in one room that has been seen. A doorway counts for the room it is in. */
    fun route(from: Offset, to: Offset): List<Offset> {
        val room = plan.rooms.firstOrNull { room -> screen(room.area).let { it.contains(from) && it.contains(to) } } ?: return listOf(from, to)
        return floor(room.area).route(from, to)
    }

    private fun placeAlarm(alarm: PlanAlarm): AlarmSpot {
        val out = alarm.at.inward() * -1f
        val tip = middle(alarm.at) + out * (3 * dp)
        val back = tip + out * (12 * dp)
        // Along the wall, and always to the same side.
        val number = between(tip, back, 0.5f) + (if (out.x == 0f) Offset(1f, 0f) else Offset(0f, 1f)) * (13 * dp)
        val corners = listOf(tip, back, number)
        val area = Rect(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y }).inflate(6 * dp)
        return AlarmSpot(alarm, tip, back, number, area)
    }

    private fun placeLetters(): List<LetterSpot> {
        val here = screen(plan.rooms.first { it.here }.area).deflate(letterRadius + RoomArt.THICK * square + dp)
        val placed = mutableListOf<LetterSpot>()
        for (way in plan.ways) {
            val label = way.label ?: continue
            val inward = if (way.labelInside) way.spot.inward() else way.spot.inward() * -1f
            // Next to a hatch and not on it.
            val door = middle(way.spot) + inward * (letterRadius + (if (way.hatch) 0.8f else RoomArt.THICK) * square + 1.5f * dp)
            // Two doors in one corner: the second letter slides along its own wall.
            fun isFree(at: Offset) = placed.none { (it.at - at).getDistance() < 2 * letterRadius + dp }
            val free = (0..100).asSequence().map { if (it % 2 == 0) it / 2 else -(it + 1) / 2 }
                .map { (door + inward.sideways() * (it * dp)).within(here) }
                .firstOrNull(::isFree)
            // With doors on every side of a small room, it goes as near to its own as it can.
            placed += LetterSpot(label, free ?: spotsIn(here).filter(::isFree).minByOrNull { (it - door).getDistanceSquared() } ?: door, way.id)
        }
        return placed
    }

    /** In a corner of its room, away from the doors. Nobody has seen the others, so they are in the dark near where they should be. */
    private fun placeMarks(): List<MarkSpot> {
        val placed = mutableListOf<MarkSpot>()
        for (mark in plan.marks) {
            val spots = if (mark.room != null) {
                val inside = screen(mark.room).deflate(letterRadius + RoomArt.THICK * square + 2 * dp)
                spotsIn(inside).ifEmpty { listOf(inside.center) }
            } else {
                (0..<plan.height).flatMap { y -> (0..<plan.width).map { x -> Offset(x + 0.5f, y + 0.5f) } }.filter { at -> plan.rooms.none { it.area.holds(at) } }.map { corner + it * square }
            }
            val taken = letters.map { it.at } + placed.map { it.at }
            val free = spots.filter { at -> taken.none { (it - at).getDistance() < 2 * letterRadius + dp } }.ifEmpty { spots }
            val at = if (mark.room == null) {
                free.minByOrNull { (it - corner - mark.near * square).getDistanceSquared() } ?: continue
            } else {
                val doors = plan.ways.map { middle(it.spot) }
                free.maxBy { at -> doors.minOf { (it - at).getDistance() }.coerceAtMost(2.5f * square) - (at - screen(mark.room).center).getDistance() * -0.6f }
            }
            placed += MarkSpot(mark, at, sure = mark.room != null)
        }
        return placed
    }

    private fun spotsIn(area: Rect): List<Offset> = buildList {
        val steps = 2 * dp
        for (row in 0..(area.height / steps).toInt()) for (column in 0..(area.width / steps).toInt()) {
            add(area.topLeft + Offset(column * steps, row * steps))
        }
    }

    /** Places everybody in the room, and its name if that fits too. */
    private fun fill(room: PlanRoom) {
        val inside = screen(room.area).deflate(RoomArt.THICK * square + 2 * dp)
        val dead = plan.enemies.filter { it.room == room.area }
        val count = dead.size + if (room.here) 1 else 0

        fun settle(spots: List<Offset>, radius: Float) {
            if (room.here) survivor = spots.first() to radius
            dead.zip(spots.takeLast(dead.size)) { enemy, at -> this.dead += DeadSpot(enemy, at, radius) }
        }

        if (!room.here) {
            val names = names(room, inside)
            for (radius in if (count == 0) radii.take(1) else radii.dropLast(4)) for (name in names) {
                val spots = stand(room, count, radius, inside, name.area) ?: continue
                if (dead.zip(spots).any { (enemy, at) -> enemy.heading != null && crosses(at, middle(enemy.heading), name.area) }) continue
                settle(spots, radius)
                this.names += name
                return
            }
        }
        for (radius in radii) return settle(stand(room, count, radius, inside, name = null) ?: continue, radius)
        // More than any room can hold side by side. They overlap, but each number still shows.
        settle(
            List(count) { index ->
                val columns = ceil(count / 2f).toInt()
                Offset(inside.left + inside.width * (index % columns + 0.5f) / columns, inside.top + inside.height * (index / columns + 0.5f) / 2)
            },
            radii.last(),
        )
    }

    /** From the best place for the name to the worst: off the furniture before on it, large before small, and low before high. */
    private fun names(room: PlanRoom, inside: Rect): List<NameSpot> {
        val broken = room.name.replaceFirst(' ', '\n')
        val spots = (listOf(16, 15, 14, 13).map { room.name to it } + listOf(15, 13).map { broken to it } + listOf(12, 11).map { room.name to it } + listOf(11, 10, 9).map { broken to it })
            .distinct().flatMap { (text, size) ->
                val needs = measure.of(text, size)
                if (needs.width > inside.width || needs.height > inside.height) return@flatMap emptyList()
                val rows = generateSequence(inside.bottom - needs.height - 2 * dp) { it - 9 * dp }.takeWhile { it >= inside.top }
                rows.flatMap { top ->
                    sequenceOf(inside.center.x - needs.width / 2, inside.left + 3 * dp, inside.right - needs.width - 3 * dp).map { left -> NameSpot(room, text, size, Rect(Offset(left, top), needs)) }
                }.toList()
            }
        val things = furniture.getValue(room.area)
        val mine = marks.filter { it.mark.room == room.area }.map { it.at }
        val (clear, over) = spots.filter { spot -> mine.none { (it - it.within(spot.area)).getDistance() < letterRadius + dp } }.partition { spot -> things.none(spot.area::overlaps) }
        return clear.take(40) + over.take(12)
    }

    /** The survivor and the dead stand in a row if they can, and otherwise wherever there is space. They keep off the furniture while there is floor. */
    private fun stand(room: PlanRoom, count: Int, radius: Float, inside: Rect, name: Rect?): List<Offset>? {
        if (count == 0) return emptyList()
        val space = 2 * radius + dp
        val floor = inside.deflate(radius)
        if (floor.width < 0 || floor.height < 0) return null
        val letters = (if (room.here) letters.map { it.at } else emptyList()) + marks.filter { it.mark.room == room.area }.map { it.at }
        val free = inside.width * inside.height - (name?.run { width * height } ?: 0f) - letters.size * PI * letterRadius * letterRadius
        if (free < count * space * space * 0.7) return null

        fun isFree(at: Offset) = (name == null || (at - at.within(name)).getDistance() >= radius + dp) &&
            letters.none { (at - it).getDistance() < radius + letterRadius + dp / 2 }
        val things = furniture.getValue(room.area)
        fun isBare(at: Offset) = things.none { (at - at.within(it)).getDistance() < radius * 0.8f }
        val step = 3 * dp
        val grid = buildList {
            for (row in 0..(floor.height / step).toInt()) for (column in 0..(floor.width / step).toInt()) {
                val at = floor.topLeft + Offset(column * step, row * step)
                if (isFree(at)) add(at)
            }
        }
        for (spots in listOf(grid.filter(::isBare), grid)) {
            // Wide enough apart for the numbers beside them.
            for (gap in listOf(space + numberRadius, space + 2 * dp, space)) {
                val apart = minOf(gap, floor.width / (count - 1).coerceAtLeast(1)).coerceAtLeast(space)
                val first = Offset(inside.center.x - apart * (count - 1) / 2, inside.top + inside.height * 0.55f)
                val row = mutableListOf<Offset>()
                for (index in 0 until count) {
                    val wanted = first + Offset(apart * index, 0f)
                    row += spots.filter { at -> row.none { (it - at).getDistance() < gap - dp } }.minByOrNull { (it - wanted).getDistanceSquared() } ?: break
                }
                if (row.size == count) return row
            }
        }
        // Packed tightly from one corner, which fits more than starting in the middle.
        val packed = mutableListOf<Offset>()
        for (at in grid) if (packed.size < count && packed.none { (it - at).getDistance() < space }) packed += at
        return packed.takeIf { it.size == count }
    }

    private companion object {
        /** A finger this close to something means it, in dp. */
        const val NEAR = 26

        /** A search never takes more turns. */
        const val MOST_STOPS = 3
    }
}

/** One step from the wall into the square that the spot belongs to. */
internal fun WallSpot.inward() = when (side) {
    Side.TOP -> Offset(0f, 1f)
    Side.BOTTOM -> Offset(0f, -1f)
    Side.LEFT -> Offset(1f, 0f)
    Side.RIGHT -> Offset(-1f, 0f)
}

/** The closest point inside [area]. */
internal fun Offset.within(area: Rect) = Offset(
    if (area.width < 0) area.center.x else x.coerceIn(area.left, area.right),
    if (area.height < 0) area.center.y else y.coerceIn(area.top, area.bottom),
)

/** Whether the line between two points touches [area]. */
internal fun crosses(from: Offset, to: Offset, area: Rect): Boolean {
    val along = to - from
    var enters = 0f
    var leaves = 1f
    for ((start, move, low, high) in listOf(
        listOf(from.x, along.x, area.left, area.right),
        listOf(from.y, along.y, area.top, area.bottom),
    )) {
        if (abs(move) < 0.001f) {
            if (start < low || start > high) return false
        } else {
            val (one, other) = (low - start) / move to (high - start) / move
            enters = maxOf(enters, minOf(one, other))
            leaves = minOf(leaves, maxOf(one, other))
        }
    }
    return enters <= leaves
}
