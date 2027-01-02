package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.whatsleft.model.Area
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.Mood
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot

/** The letter of a way. */
internal data class LetterSpot(val label: String, val at: Offset, val way: PassageId)

/** Something to use. It is [sure] once its room has been seen, and somewhere around there before that. */
internal data class MarkSpot(val mark: PlanMark, val at: Offset, val sure: Boolean)

/** An arrow that points in through a door from outside. */
internal data class AlarmSpot(val alarm: PlanAlarm, val tip: Offset, val back: Offset, val number: Offset)

/** What a tap on the map means. */
internal sealed interface Tap {
    data class Choose(val pick: Pick) : Tap
    data class Walk(val to: Place) : Tap
}

/**
 * Where everything on the floor plan goes, in a picture of the whole building that is as large as it is seen from close by. [square] is one
 * square of it. What the [Camera] shows of it is another matter.
 */
internal class PlanLayout(private val plan: PlanView, val square: Float, private val dp: Float) {
    /** Room for the walls, and for the arrows outside them. */
    private val edge = EDGE * dp
    val corner = Offset(edge, edge)
    val size = Size(plan.width * square + 2 * edge, plan.height * square + 2 * edge)
    val whole = screen(Area(0, 0, plan.width, plan.height))
    val letterRadius = 13f * dp
    val rooms: List<PlanRoom> get() = plan.rooms

    /** The room the survivor is in. */
    val here: Area = plan.rooms.first { it.here }.area
    val lures: List<Offset> = plan.lures.map { at(it.squares()) }

    /** What everybody covers, with the health over their heads. */
    val bodies: List<Rect> = plan.people.map { if (it.isDown) lying(it.at) else standing(it.at) } + listOfNotNull(plan.waiting?.let { standing(it.at) }) + plan.enemies.map { if (it.isDown || it.mood == Mood.ASLEEP) lying(it.at) else standing(it.at) }

    /** Where the dead are about to walk, with a dot for every step, and the rings around everybody's feet. */
    private val taken: List<Offset> = (plan.enemies.filter { it.walks.isNotEmpty() }.map { enemy -> (listOf(enemy.at) + enemy.walks).map { at(it.squares()) } })
        .flatMap { way -> way.zipWithNext().flatMap { (from, to) -> (0..STEPS).map { between(from, to, it / STEPS.toFloat()) } } } +
        (plan.people.map { it.at } + plan.enemies.map { it.at }).flatMap { place -> listOf(-0.3f, -0.15f, 0f, 0.15f, 0.3f).map { feet(place) + Offset(it * square, 0f) } }
    val letters: List<LetterSpot> = placeLetters()
    val marks: List<MarkSpot> = placeMarks()
    val alarms: List<AlarmSpot> = plan.alarms.map(::placeAlarm)

    fun at(squares: Offset) = corner + squares * square

    fun screen(area: Area) = Rect(at(Offset(area.x.toFloat(), area.y.toFloat())), Size(area.width * square, area.height * square))

    private fun standing(place: Place) = Rect(at(place.squares() + Offset(-WIDE, FEET - TALL - 0.11f)), at(place.squares() + Offset(WIDE, FEET + 0.06f)))

    /** They fall to either side. */
    private fun lying(place: Place) = Rect(at(place.squares() + Offset(-0.5f, -0.2f)), at(place.squares() + Offset(0.5f, 0.24f)))

    /** All of the building, with its walls. */
    val everything = Rect(Offset.Zero, size)

    /** Everybody who matters: you, those of the dead who are after somebody, whoever waits here, and whoever is with you if they are near. */
    private val important: List<Place> = listOf(plan.you.at) + plan.others.map { it.at }.filter { (it.squares() - plan.you.at.squares()).getDistance() < NEAR } +
        plan.enemies.filter { it.mood == Mood.HUNTING || it.stirs || it.hears }.map { it.at } + listOfNotNull(plan.waiting?.at)

    /** What the camera shows: the rooms of everybody who matters, all of each. Somebody can also stand where nobody has been, and then it is only them. */
    val frame: Rect = important.flatMap { place -> plan.rooms.filter { it.area.holds(place.squares()) } }.plus(plan.rooms.first { it.here }).distinct()
        .map { room -> screen(room.area).let { Rect(it.left - MARGIN * square, it.top - ABOVE * square, it.right + MARGIN * square, it.bottom + MARGIN * square) } }
        .plus(important.map { around(at(it.squares())) }).reduce(Rect::and)

    /** Where somebody at this point is drawn, with some room around them. */
    fun around(at: Offset) = Rect(at + Offset(-WIDE, FEET - TALL) * square, at + Offset(WIDE, FEET) * square).inflate(0.2f * square)

    /** The arrow for each bite: it starts at the feet of the one who bites and is always nearer to them than to anybody else. */
    val bites: List<Pair<Offset, Offset>> = plan.enemies.mapNotNull { enemy ->
        val victim = plan.people.firstOrNull { it.id == enemy.bites } ?: return@mapNotNull null
        val (from, to) = feet(enemy.at) to feet(victim.at)
        val way = (to - from).unit()
        val far = (to - from).getDistance() / square
        val arrow = from + way * (minOf(0.12f, far * 0.3f) * square) to from + way * (minOf(BITE, far * 0.75f) * square)
        // Past the head of whoever stands in the way, when there is room beside it.
        val up = (plan.people + listOfNotNull(plan.waiting)).map { it.at } + plan.enemies.filter { !it.isDown && it.mood != Mood.ASLEEP }.map { it.at }
        listOf(0f, 0.12f, -0.12f, 0.2f, -0.2f, 0.27f, -0.27f).map { aside -> (way.sideways() * (aside * square)).let { arrow.first + it to arrow.second + it } }
            .let { all -> all.firstOrNull { one -> up.none { covers(one, at(it.squares())) } } ?: arrow }
    }

    /** An arrow over a face hides who that is, so then it goes behind them. [at] is where they stand. */
    fun covers(bite: Pair<Offset, Offset>, at: Offset): Boolean {
        val face = at - Offset(0f, 0.5f * square)
        return (0..6).any { (between(bite.first, bite.second, it / 6f) - face).getDistance() < 0.2f * square }
    }

    /** Where the feet of somebody are on the map who stands here. */
    fun feet(at: Place) = at(at.squares()) + Offset(0f, FEET * square * 0.8f)

    fun middle(spot: WallSpot) = spot.opening().let { at(between(it.from, it.to, 0.5f)) }

    /**
     * What a tap at this point means: one of the dead, something to use or to open, or a place to walk to. [reach] has those of this turn and [floor] all of them.
     * In a fight every step counts, so there only the letter itself is one. [zoom] is how large the building is shown, because a finger covers more of it from far away.
     */
    fun tapAt(at: Offset, reach: Set<Place>, zoom: Float = 1f, floor: Set<Place> = reach, fights: Boolean = false): Tap? {
        val squares = (at - corner) / square
        fun away(from: Offset) = (from - squares).getDistance()
        // A finger on the head means the one it belongs to. In a crowd it is the one that it is nearest to.
        val people = listOfNotNull(plan.waiting?.let { it.at to Tap.Choose(Pick.Somebody) })
        val friends = plan.others.filter { it.isDown }.map { it.at to Tap.Choose(Pick.Friend(it.id)) }
        val bodies = plan.enemies.map { it.at to Tap.Choose(Pick.Dead(it.id)) } + people + friends
        (plan.enemies.filter { !it.isDown && it.mood != Mood.ASLEEP }.map { it.at to Tap.Choose(Pick.Dead(it.id)) } + people).filter { (at, _) -> at.isDrawnAt(squares) }.minByOrNull { (at, _) -> away(at.squares() - Offset(0f, (HIGH - HALF) / 2)) }?.let { return it.second }
        bodies.minByOrNull { (at, _) -> away(at.squares()) }?.takeIf { (at, _) -> away(at.squares()) < BODY }?.let { return it.second }
        val near = (letters.map { Pick.Way(it.way) to it.at } + marks.mapNotNull { spot -> spot.mark.pick?.let { it to spot.at } }).minByOrNull { (it.second - at).getDistance() }
        if (near != null && (near.second - at).getDistance() < (if (fights) letterRadius else minOf(FINGER * dp / zoom, LETTER * square))) return Tap.Choose(near.first)
        val door = plan.ways.minByOrNull { (middle(it.spot) - at).getDistance() }
        if (door != null && (middle(door.spot) - at).getDistance() < DOOR * square) return Tap.Choose(Pick.Way(door.id))
        (plan.tall + plan.things).firstOrNull { Rect(it.corner, Size(it.width, it.height)).contains(squares) }?.let { return Tap.Choose(it.pick) }
        if (away(plan.you.at.squares()) < YOU) return Tap.Choose(Pick.Here)
        // Nobody has to look for a place that somebody fits in. The nearest one in the same room is meant.
        val room = plan.rooms.firstOrNull { it.area.holds(squares) }
        if (room != null) return floor.filter { it.below == plan.below && room.area.holds(it.squares()) }.minByOrNull { away(it.squares()) }?.let { Tap.Walk(it) }
        return wayTo(squares)?.let { Tap.Choose(Pick.Way(it.id)) }
    }

    private fun Place.isDrawnAt(squares: Offset): Boolean {
        val off = squares - squares()
        return off.x in -HALF..HALF && off.y in -HIGH..HALF
    }

    /** On the dark, or outside: the nearest way there. */
    private fun wayTo(squares: Offset): PlanWay? {
        val outside = squares.x < 0 || squares.y < 0 || squares.x > plan.width || squares.y > plan.height
        if (outside && !whole.inflate(edge).contains(at(squares))) return null
        return plan.ways.filter { it.label != null && !it.hatch }.filter { way ->
            val beyond = if (way.labelInside) way.spot.beyond() else Offset(way.spot.x + 0.5f, way.spot.y + 0.5f)
            val street = beyond.x < 0 || beyond.y < 0 || beyond.x > plan.width || beyond.y > plan.height
            if (outside) street else !street && plan.rooms.none { it.area.holds(beyond) }
        }.minByOrNull { (middle(it.spot) - at(squares)).getDistance() }
    }

    /** The middle of the square on the other side of the wall. */
    private fun WallSpot.beyond() = Offset(x + 0.5f, y + 0.5f) - inward()

    private fun placeAlarm(alarm: PlanAlarm): AlarmSpot {
        val out = alarm.at.inward() * -1f
        val tip = middle(alarm.at) + out * (3 * dp)
        val back = tip + out * (13 * dp)
        // Along the wall, and always to the same side.
        return AlarmSpot(alarm, tip, back, between(tip, back, 0.5f) + (if (out.x == 0f) Offset(1f, 0f) else Offset(0f, 1f)) * (14 * dp))
    }

    private fun placeLetters(): List<LetterSpot> {
        val here = screen(here).deflate(letterRadius + RoomArt.THICK * square)
        val placed = mutableListOf<LetterSpot>()
        for (way in plan.ways) {
            val label = way.label ?: continue
            val inward = if (way.labelInside) way.spot.inward() else way.spot.inward() * -1f
            // Next to a hatch and not on it.
            val door = middle(way.spot) + inward * (letterRadius + (if (way.hatch) 0.8f else RoomArt.THICK) * square + 2 * dp)
            // Two doors in one corner: the second letter slides along its own wall.
            val free = (0..100).asSequence().map { if (it % 2 == 0) it / 2 else -(it + 1) / 2 }.map { (door + inward.sideways() * (it * dp)).within(here) }
                .filter { at -> placed.none { (it.at - at).getDistance() < 2 * letterRadius + dp } }
            // Not behind anybody either, and farther from the door if it has to be.
            val clear = (0..8).asSequence().flatMap { out -> (0..24).asSequence().map { side -> (door + inward * (out * 0.12f * square) + inward.sideways() * ((if (side % 2 == 0) side / 2 else -(side + 1) / 2) * 0.1f * square)).within(here) } }
                .filter { at -> placed.none { (it.at - at).getDistance() < 2 * letterRadius + dp } && isClear(at) }
            // Next to its door comes first, and then off every path and ring.
            val near = clear.filter { (it - door).getDistance() < NEXT_TO * square }.toList()
            val best = near.filter { at -> taken.none { (it - at).getDistance() < letterRadius + 3 * dp } }.ifEmpty { near }.minByOrNull { (it - door).getDistance() } ?: clear.minByOrNull { (it - door).getDistance() }
            placed += LetterSpot(label, best ?: free.firstOrNull() ?: door, way.id)
        }
        return placed
    }

    /** Whether a letter here is next to everybody, and not over or behind them. */
    private fun isClear(at: Offset) = bodies.none { (at - at.within(it)).getDistance() < letterRadius }

    /** In a corner of its room, away from the doors. Nobody has seen the others, so they are in the dark near where they should be. */
    private fun placeMarks(): List<MarkSpot> {
        val placed = mutableListOf<MarkSpot>()
        // What lies somewhere comes before what is only somewhere in the room.
        for (mark in plan.marks.sortedBy { !it.exact }) {
            val spots = if (mark.room != null) {
                val inside = screen(mark.room).deflate(letterRadius + RoomArt.THICK * square + 2 * dp)
                (0..12).flatMap { y -> (0..12).map { x -> inside.topLeft + Offset(inside.width * x / 12, inside.height * y / 12) } }
            } else {
                (0..<plan.height).flatMap { y -> (0..<plan.width).map { x -> Offset(x + 0.5f, y + 0.5f) } }.filter { at -> plan.rooms.none { it.area.holds(at) } }.map(::at)
            }.let { all -> if (mark.exact) all + at(mark.near + BESIDE).let { it.within(screen(mark.room!!).deflate(letterRadius + RoomArt.THICK * square)) } else all }
            val taken = letters.map { it.at } + placed.map { it.at }
            val free = spots.filter { at -> taken.none { (it - at).getDistance() < 2 * letterRadius + dp } }.ifEmpty { spots }.let { far -> if (mark.exact) far else far.filter(::isClear).ifEmpty { far } }
            val at = if (mark.exact) {
                free.minBy { (it - at(mark.near + BESIDE)).getDistanceSquared() }
            } else if (mark.room == null) {
                free.minByOrNull { (it - at(mark.near)).getDistanceSquared() } ?: continue
            } else {
                val doors = plan.ways.map { middle(it.spot) }
                free.maxBy { at -> doors.minOf { (it - at).getDistance() }.coerceAtMost(2.5f * square) + (at - screen(mark.room).center).getDistance() * 0.6f }
            }
            placed += MarkSpot(mark, at, sure = mark.room != null)
        }
        return placed
    }

    companion object {
        const val EDGE = 24

        /** How tall somebody is, in squares, and how far in front of their place their feet are. A square is two steps, and nobody is taller than a step and a half. */
        const val TALL = 0.75f
        const val FEET = 0.09f

        /** From where somebody lies to what they had with them. */
        private val BESIDE = Offset(0f, -0.35f)

        /** Half as wide as somebody with their arms. */
        private const val WIDE = 0.24f

        /** So many dots on each step of a path. */
        private const val STEPS = 4

        /** A letter that is farther away than this, in squares, could belong to another door. */
        private const val NEXT_TO = 0.8f

        /** How far an arrow for a bite reaches from the feet, in squares. */
        private const val BITE = 0.46f

        /** How far off a tap can be, in squares. */
        private const val BODY = 0.34f

        /** Half as wide as somebody is drawn, and how far they reach up from where they stand. */
        private const val HALF = 0.17f
        private const val HIGH = 0.66f
        private const val LETTER = 0.36f
        private const val DOOR = 0.3f
        private const val YOU = 0.24f

        /** Whoever is with you is near for so many squares. */
        private const val NEAR = 3.5f

        /** Around a room, for its walls and doors, and above it for the heads of those who stand at the back. */
        private const val MARGIN = 0.35f
        private const val ABOVE = 0.6f

        /** Half of a finger, in dp. */
        private const val FINGER = 24
    }
}

/** The same points, but none of them closer to another than [far]. From far away, letters that fit next to each other would touch. */
internal fun List<Offset>.apart(far: Float): List<Offset> {
    val spots = toMutableList()
    repeat(40) {
        var isDone = true
        for (one in spots.indices) for (other in one + 1..<spots.size) {
            val between = spots[other] - spots[one]
            val less = far - between.getDistance()
            if (less <= 0.01f) continue
            isDone = false
            val aside = (if (between == Offset.Zero) Offset(1f, 0f) else between.unit()) * (less / 2 + 0.01f)
            spots[one] -= aside
            spots[other] += aside
        }
        if (isDone) return spots
    }
    return spots
}

/** Where the name of a room goes that is so [large]: [inside] the room, all of it in what is [seen], and not behind one of the [bodies]. Null when there is no such place. */
internal fun placeName(inside: Rect, large: Size, seen: Rect, bodies: List<Rect>): Offset? {
    val free = inside.intersect(seen)
    val (wide, high) = free.width - large.width to free.height - large.height
    if (wide < 0 || high < 0) return null
    // Low and in the middle comes first, then to a side, and then higher up.
    return listOf(1f, 0.75f, 0.5f, 0.25f, 0f).asSequence().flatMap { down -> listOf(0.5f, 0.25f, 0.75f, 0f, 1f).asSequence().map { free.topLeft + Offset(wide * it, high * down) } }
        .firstOrNull { at -> bodies.none { it.overlaps(Rect(at, large)) } }
}

/** Both, and all between them. */
internal infix fun Rect.and(other: Rect) = Rect(minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom))

/** Shows all of this [frame] of the building in the middle of [area], which is the part of the screen that nothing covers. It never goes closer than it is painted. */
internal class Camera(area: Rect, frame: Rect) {
    val zoom = minOf(area.width / frame.width, area.height / frame.height, 1f)

    /** Where the corner of the building goes. */
    val corner: Offset = area.center - frame.center * zoom

    companion object {
        /** So many squares fit across the screen from as close as it gets. */
        const val ACROSS = 4.2f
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
