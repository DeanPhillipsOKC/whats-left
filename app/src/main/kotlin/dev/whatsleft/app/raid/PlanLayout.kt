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
    fun of(name: String, size: Int, bold: Boolean): Size
}

/** The letter of a way. */
internal data class LetterSpot(val label: String, val at: Offset, val way: PassageId)

/** [number] is the middle of its number, or null when that has to go on the figure itself. */
internal data class DeadSpot(val enemy: PlanEnemy, val at: Offset, val radius: Float, val number: Offset? = null)

/** [pointer] leads from a name in the margin to its room, or is null when the name is inside. */
internal data class NameSpot(val room: PlanRoom, val text: String, val size: Int, val area: Rect, val pointer: Pair<Offset, Offset>?)

/** An arrow that points in through a door from outside. [area] holds it and its number. */
internal data class AlarmSpot(val alarm: PlanAlarm, val tip: Offset, val back: Offset, val number: Offset, val area: Rect)

/**
 * Where everything on the floor plan goes, so that nothing covers anything else. A small room cannot hold its name,
 * four of the dead and three letters. So when it gets crowded, the name moves to the margin beside the building.
 */
internal class PlanLayout(private val plan: PlanView, canvas: Size, private val dp: Float, private val measure: Measure) {
    val letterRadius = 8 * dp

    /** Room for the arrows outside the walls. */
    private val edge = 17 * dp
    val square = minOf((canvas.width - 2 * edge) / plan.width, (canvas.height - 2 * edge) / plan.height)
    val corner = Offset((canvas.width - square * plan.width) / 2, (canvas.height - square * plan.height) / 2)
    private val canvasArea = Rect(Offset.Zero, canvas)
    private val building = screen(Area(0, 0, plan.width, plan.height))

    val weak get() = plan.weak
    val dread get() = plan.dread
    val fate get() = plan.fate
    val whole get() = building

    /** The room the survivor is in. */
    val here: Area = plan.rooms.first { it.here }.area

    val letters: List<LetterSpot> = placeLetters()
    val alarms: List<AlarmSpot> = plan.alarms.map(::placeAlarm)
    var survivor: Pair<Offset, Float> = Offset.Zero to 0f
        private set
    val dead = mutableListOf<DeadSpot>()
    val names = mutableListOf<NameSpot>()

    init {
        // Names in the margin come last, so that their pointers can keep clear of everybody.
        plan.rooms.filterNot(::fill).forEach { names += nameOutside(it) }
        // One alone needs no number.
        if (dead.size > 1) dead.indices.forEach { dead[it] = dead[it].copy(number = placeNumber(dead[it])) }
    }

    fun screen(area: Area) =
        Rect(corner + Offset(area.x * square, area.y * square), Size(area.width * square, area.height * square))

    /** The two ends of the opening. */
    fun gap(spot: WallSpot): Pair<Offset, Offset> {
        val (start, end) = when (spot.side) {
            Side.TOP -> Offset(GAP_START, 0f) to Offset(GAP_END, 0f)
            Side.BOTTOM -> Offset(GAP_START, 1f) to Offset(GAP_END, 1f)
            Side.LEFT -> Offset(0f, GAP_START) to Offset(0f, GAP_END)
            Side.RIGHT -> Offset(1f, GAP_START) to Offset(1f, GAP_END)
        }
        val origin = corner + Offset(spot.x * square, spot.y * square)
        return origin + start * square to origin + end * square
    }

    fun middle(spot: WallSpot) = gap(spot).let { (start, end) -> (start + end) / 2f }

    /** What a tap at this point means: one of the dead, a way out, the room a way leads to, or this room. */
    fun pickAt(at: Offset): Pick? {
        val near = dead.map { Pick.Dead(it.enemy.id) to (it.at - at).getDistance() } +
            letters.map { Pick.Way(it.way) to (it.at - at).getDistance() } +
            plan.ways.filter { it.label != null }.map { Pick.Way(it.id) to (middle(it.spot) - at).getDistance() }
        near.minByOrNull { it.second }?.takeIf { it.second < NEAR * dp }?.let { return it.first }
        if (screen(here).contains(at)) return Pick.Here
        // On another room, or outside: the nearest way there.
        val square = (at - corner) / square
        val outside = !building.contains(at)
        return plan.ways.filter { it.label != null }.filter { way ->
            val beyond = if (way.labelInside) way.spot.beyond() else Offset(way.spot.x + 0.5f, way.spot.y + 0.5f)
            val room = plan.rooms.firstOrNull { it.area.holds(beyond) }?.area
            val street = beyond.x < 0 || beyond.y < 0 || beyond.x > plan.width || beyond.y > plan.height
            if (outside) street else !street && (if (room == null) plan.rooms.none { it.area.holds(square) } else room.holds(square))
        }.minByOrNull { (middle(it.spot) - at).getDistance() }?.let { Pick.Way(it.id) }
    }

    private fun Area.holds(at: Offset) = at.x >= x && at.x < x + width && at.y >= y && at.y < y + height

    /** The middle of the square on the other side of the wall. */
    private fun WallSpot.beyond() = Offset(x + 0.5f, y + 0.5f) - inward()

    /** Beside the figure, above it if possible, and clear of everything else. */
    private fun placeNumber(of: DeadSpot): Offset? {
        val room = screen(of.enemy.room)
        val figures = dead.filter { it.enemy != of.enemy }.map { it.at to it.radius } + survivor + letters.map { it.at to letterRadius }
        return listOf(-90, -45, -135, 0, 180, 45, 135, 90).firstNotNullOfOrNull { degrees ->
            val angle = degrees * PI / 180
            val at = of.at + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (of.radius + NUMBER * dp)
            val box = Rect(at.x - 4 * dp, at.y - 6 * dp, at.x + 4 * dp, at.y + 6 * dp)
            at.takeIf {
                room.contains(box.topLeft) && room.contains(box.bottomRight) && names.none { it.area.overlaps(box) } &&
                    figures.none { (spot, radius) -> (spot - spot.within(box)).getDistance() < radius } &&
                    dead.none { other -> other.number != null && (other.number - at).getDistance() < 13 * dp }
            }
        }
    }

    /** Where somebody who searches the room can stand, one place for each piece of furniture, from the nearest one on. */
    val besideFurniture: List<Offset> by lazy {
        val room = screen(here)
        val (at, radius) = survivor
        val free = room.deflate(radius + 2 * dp)
        val others = dead.filter { it.enemy.room == here }
        fun Offset.place() = corner + this * square
        val spots = furnish(plan.rooms.first { it.here }, plan.ways.map(PlanWay::spot)).mapNotNull { shape ->
            val piece = when (shape) {
                is Shape.Block -> Rect(shape.area.topLeft.place(), shape.area.bottomRight.place())
                is Shape.Round -> Rect(shape.center.place(), shape.radius * square)
                is Shape.Line -> return@mapNotNull null
            }
            // From its nearest edge towards the middle of the room.
            val edge = room.center.within(piece)
            (edge + (room.center - edge).unit() * radius).within(free)
        }.filter { spot -> others.none { (it.at - spot).getDistance() < it.radius + radius } }
        val far = mutableListOf<Offset>()
        for (spot in spots.sortedBy { (it - at).getDistanceSquared() }) if (far.none { (it - spot).getDistance() < 2 * radius }) far += spot
        // Always something to look at, even in a room without furniture.
        far.ifEmpty { listOf(at) }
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
        val here = screen(plan.rooms.first { it.here }.area).deflate(letterRadius + 2 * dp)
        val placed = mutableListOf<LetterSpot>()
        for (way in plan.ways) {
            val label = way.label ?: continue
            val inward = if (way.labelInside) way.spot.inward() else way.spot.inward() * -1f
            val door = middle(way.spot) + inward * (letterRadius + 3 * dp)
            // Two doors in one corner: the second letter slides along its own wall.
            fun isFree(at: Offset) = placed.none { (it.at - at).getDistance() < 2 * letterRadius + dp }
            val free = (0..60).asSequence().map { if (it % 2 == 0) it / 2 else -(it + 1) / 2 }
                .map { (door + inward.sideways() * (it * dp)).within(here) }
                .firstOrNull(::isFree)
            // With doors on every side of a small room, it goes as near to its own as it can.
            placed += LetterSpot(label, free ?: spotsIn(here).filter(::isFree).minByOrNull { (it - door).getDistanceSquared() } ?: door, way.id)
        }
        return placed
    }

    private fun spotsIn(area: Rect): List<Offset> = buildList {
        val steps = 2 * dp
        for (row in 0..(area.height / steps).toInt()) for (column in 0..(area.width / steps).toInt()) {
            add(area.topLeft + Offset(column * steps, row * steps))
        }
    }

    /** Places everybody in the room, and its name if that fits too. False when the name has to go outside. */
    private fun fill(room: PlanRoom): Boolean {
        val inside = screen(room.area).deflate(3 * dp)
        val dead = plan.enemies.filter { it.room == room.area }
        val count = dead.size + if (room.here) 1 else 0
        val letters = if (room.here) letters.map { Rect(it.at, letterRadius) } else emptyList()

        fun settle(spots: List<Offset>, radius: Float) {
            if (room.here) survivor = spots.first() to radius
            dead.zip(spots.takeLast(dead.size)) { enemy, at -> this.dead += DeadSpot(enemy, at, radius) }
        }

        val inRoom = namesInside(room, inside, letters, sideways = count == 0).toList()
        for (radius in if (hasNoMargin(room)) RADII else RADII.dropLast(2)) {
            for (name in inRoom) {
                val spots = stand(count, radius * dp, inside, room.here, name.area) ?: continue
                val crossed = dead.zip(spots.takeLast(dead.size)).any { (enemy, at) ->
                    enemy.heading != null && crosses(at, middle(enemy.heading), name.area)
                }
                if (crossed) continue
                settle(spots, radius * dp)
                names += name
                return true
            }
        }
        for (radius in RADII) {
            val spots = stand(count, radius * dp, inside, room.here, name = null) ?: continue
            settle(spots, radius * dp)
            return false
        }
        // More than any room can hold side by side. They overlap, but each number still shows.
        val spots = List(count) { index ->
            val columns = ceil(count / 2f).toInt()
            Offset(
                inside.left + inside.width * (index % columns + 0.5f) / columns,
                inside.top + inside.height * (index / columns + 0.5f) / 2,
            )
        }
        settle(spots, 5 * dp)
        return false
    }

    /** Beside a wide building there is no space for this name, so it has to go inside whatever it takes. */
    private fun hasNoMargin(room: PlanRoom) = measure.of(room.name.replaceFirst(' ', '\n'), 13, room.here).width > building.left - 12 * dp

    /** From the best place for the name to the worst: large before small, one line before two, and high up before low. */
    private fun namesInside(room: PlanRoom, inside: Rect, letters: List<Rect>, sideways: Boolean): Sequence<NameSpot> = sequence {
        val broken = room.name.replaceFirst(' ', '\n')
        val ways = listOf(room.name to 14, room.name to 13, room.name to 12, broken to 13, broken to 12).distinct() +
            // A pointer to a room in the middle runs through its neighbor, so there small letters are better.
            (if (room.area.x > 0 && room.area.x + room.area.width < plan.width) listOf(room.name to 11, room.name to 10) else emptyList()) +
            (if (hasNoMargin(room)) listOf(broken to 11, broken to 10, broken to 9) else emptyList())
        for ((text, size) in ways) {
            val needs = measure.of(text, size, room.here)
            if (needs.width > inside.width || needs.height > inside.height) continue
            val columns = listOf(
                inside.center.x - needs.width / 2, inside.left, inside.right - needs.width,
            ).take(if (sideways || letters.isNotEmpty()) 3 else 1)
            for (left in columns) {
                var top = inside.top + 2 * dp
                while (top + needs.height <= inside.bottom) {
                    val area = Rect(Offset(left, top), needs)
                    if (letters.none(area::overlaps)) yield(NameSpot(room, text, size, area, null))
                    top += 4 * dp
                }
            }
        }
    }

    /** Beside the building, wherever the pointer crosses the least. */
    private fun nameOutside(room: PlanRoom): NameSpot {
        val area = screen(room.area)
        val margin = building.left - 14 * dp
        val broken = room.name.replaceFirst(' ', '\n')
        val text = if (measure.of(room.name, 13, room.here).width <= margin) room.name else broken
        val needs = measure.of(text, 13, room.here)
        val figures = dead.map { Rect(it.at, it.radius) } + Rect(survivor.first, survivor.second) + letters.map { Rect(it.at, letterRadius) } + alarms.map { it.area }

        fun spot(left: Boolean, target: Float, shift: Int): NameSpot {
            val to = Offset(if (left) area.left + 3 * dp else area.right - 3 * dp, area.top + area.height * target)
            val x = if (left) building.left - 12 * dp - needs.width else building.right + 12 * dp
            val beside = Rect(Offset(x, to.y - needs.height / 2 + shift * 4 * dp), needs)
            val from = Offset(if (left) beside.right + 2 * dp else beside.left - 2 * dp, beside.center.y)
            return NameSpot(room, text, 13, beside, from to to)
        }

        fun cost(spot: NameSpot, shift: Int): Float {
            val (from, to) = spot.pointer!!
            val covered = names.count { it.area.overlaps(spot.area) } + alarms.count { it.area.overlaps(spot.area) } +
                if (spot.area.top < canvasArea.top || spot.area.bottom > canvasArea.bottom) 1 else 0
            val crossed = figures.count { crosses(from, to, it) } + names.count { crosses(from, to, it.area) } +
                names.count { it.pointer != null && crosses(it.pointer.first, it.pointer.second, spot.area) }
            return covered * 1000f + crossed * 100f + (to - from).getDistance() / dp / 4 + abs(shift)
        }
        return listOf(area.center.x < building.center.x, area.center.x >= building.center.x).flatMap { left ->
            listOf(0.5f, 0.3f, 0.7f, 0.15f, 0.85f).flatMap { target -> (-20..20).map { spot(left, target, it) to it } }
        }.minBy { (spot, shift) -> cost(spot, shift) }.first
    }

    /** The survivor and the dead stand in a row below the name if they can, and otherwise wherever there is space. */
    private fun stand(count: Int, radius: Float, inside: Rect, here: Boolean, name: Rect?): List<Offset>? {
        if (count == 0) return emptyList()
        val space = 2 * radius + dp
        val floor = inside.deflate(radius)
        if (floor.width < 0 || floor.height < 0) return null
        val letters = if (here) letters.map { it.at } else emptyList()
        val free = inside.width * inside.height - (name?.run { width * height } ?: 0f) - letters.size * PI * letterRadius * letterRadius
        if (free < count * space * space * 0.7) return null

        fun isFree(at: Offset) = (name == null || (at - at.within(name)).getDistance() >= radius + dp) &&
            letters.none { (at - it).getDistance() < radius + letterRadius + dp / 2 }
        val step = 1.5f * dp
        val grid = buildList {
            for (row in 0..(floor.height / step).toInt()) for (column in 0..(floor.width / step).toInt()) {
                val at = floor.topLeft + Offset(column * step, row * step)
                if (isFree(at)) add(at)
            }
        }
        val apart = minOf(space + 2 * dp, floor.width / (count - 1).coerceAtLeast(1)).coerceAtLeast(space)
        val first = Offset(inside.center.x - apart * (count - 1) / 2, inside.top + inside.height * 0.62f)
        val row = mutableListOf<Offset>()
        for (index in 0 until count) {
            val wanted = first + Offset(apart * index, 0f)
            row += (sequenceOf(wanted).filter { floor.contains(it) && isFree(it) } + grid)
                .filter { at -> row.none { (it - at).getDistance() < space } }
                .minByOrNull { (it - wanted).getDistanceSquared() } ?: break
        }
        if (row.size == count) return row

        // Packed tightly from one corner, which fits more than starting in the middle.
        val packed = mutableListOf<Offset>()
        for (at in grid) {
            if (packed.size < count && packed.none { (it - at).getDistance() < space }) packed += at
        }
        return packed.takeIf { it.size == count }
    }

    companion object {
        const val GAP_START = 0.2f
        const val GAP_END = 0.8f

        /** How big people are, in dp, from an empty room to a crowded one. */
        val RADII = listOf(15f, 13f, 11f, 9.5f, 8f, 7f, 6f, 5f)

        /** A finger this close to something means it, in dp. */
        const val NEAR = 26

        /** From the edge of a figure to the middle of its number. */
        const val NUMBER = 7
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
