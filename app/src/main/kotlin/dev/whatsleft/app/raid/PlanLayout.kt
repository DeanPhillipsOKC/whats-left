package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.whatsleft.model.Area
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.Mood
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.Place
import dev.whatsleft.model.SurvivorId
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

    /** On somebody else who can be played. */
    data class Turn(val to: SurvivorId) : Tap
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
    val bodies: List<Rect> = plan.people.map { standing(it.at) } + listOfNotNull(plan.waiting?.let { standing(it.at) }) + plan.enemies.map { if (it.isDown || it.mood == Mood.ASLEEP) lying(it.at) else standing(it.at) }

    /** Those of the dead who are after somebody. */
    val awake: List<Pair<EnemyId, Rect>> = plan.enemies.filter { it.mood != Mood.ASLEEP && it.mood != Mood.IDLE }.map { it.id to standing(it.at) }
    private val faces: List<Rect> = (plan.people.map { it.at } + listOfNotNull(plan.waiting?.at) + plan.enemies.filter { !it.isDown && it.mood != Mood.ASLEEP }.map { it.at }).map { Rect(at(it.squares() + Offset(-FACE, FEET - TALL)), Size(2 * FACE, 0.42f * TALL) * square) }
    val letters: List<LetterSpot> = placeLetters()
    val marks: List<MarkSpot> = placeMarks()
    val alarms: List<AlarmSpot> = plan.alarms.map(::placeAlarm)

    fun at(squares: Offset) = corner + squares * square

    fun screen(area: Area) = Rect(at(Offset(area.x.toFloat(), area.y.toFloat())), Size(area.width * square, area.height * square))

    private fun standing(place: Place) = Rect(at(place.squares() + Offset(-WIDE, FEET - TALL - 0.11f)), at(place.squares() + Offset(WIDE, FEET + 0.06f)))

    /** They fall to either side. */
    private fun lying(place: Place) = Rect(at(place.squares() + Offset(-0.5f, -0.2f)), at(place.squares() + Offset(0.5f, 0.24f)))

    /**
     * What the camera is around, close by: the one who is played, and as many of the others as fit in [area] with them, the nearest first.
     * Those who sleep or haven't noticed anybody can wait.
     */
    fun middle(area: Rect): Offset {
        val you = plan.you.at.squares()
        val others = plan.others.map { it.at } + plan.enemies.filter { it.mood != Mood.ASLEEP && it.mood != Mood.IDLE }.map { it.at }
        val room = 0.12f * square
        return others.sortedBy { (it.squares() - you).getDistance() }.fold(standing(plan.you.at).inflate(room)) { box, other ->
            val all = standing(other).inflate(room).let { Rect(minOf(box.left, it.left), minOf(box.top, it.top), maxOf(box.right, it.right), maxOf(box.bottom, it.bottom)) }
            if (all.width <= area.width && all.height <= area.height) all else box
        }.center
    }

    /** The arrow for each bite: from whom, to whom, and where its middle is. */
    val bites: List<Triple<Offset, Offset, Offset>> = plan.enemies.fold(emptyList()) { placed, enemy ->
        val victim = plan.people.firstOrNull { it.id == enemy.bites } ?: return@fold placed
        val (from, to) = at(enemy.at.squares()) to at(victim.at.squares())
        placed + Triple(from, to, bite(from, to, placed.map { it.third }))
    }

    /** At the feet, between the two, and next to every face and every other arrow. */
    private fun bite(from: Offset, to: Offset, placed: List<Offset>): Offset {
        val feet = Offset(0f, FEET * square)
        val aside = (to - from).unit().sideways() * square
        val spots = listOf(0f, 0.12f, -0.12f, 0.24f, -0.24f, 0.36f, -0.36f).flatMap { out -> listOf(0.5f, 0.6f, 0.4f, 0.7f, 0.3f).map { between(from, to, it) + feet + aside * out } }
        return spots.firstOrNull { spot -> faces.none { it.inflate(ARROW * square).contains(spot) } && placed.none { (it - spot).getDistance() < 2 * ARROW * square } } ?: spots.first()
    }

    fun middle(spot: WallSpot) = spot.opening().let { at(between(it.from, it.to, 0.5f)) }

    /**
     * What a tap at this point means: one of the dead, something to use or to open, or a place to walk to. [reach] has those of this turn and [floor] all of them.
     * [zoom] is how large the building is shown, because a finger covers more of it from far away.
     */
    fun tapAt(at: Offset, reach: Set<Place>, zoom: Float = 1f, floor: Set<Place> = reach): Tap? {
        val squares = (at - corner) / square
        fun away(from: Offset) = (from - squares).getDistance()
        // A finger on the head means the one it belongs to. Whoever is in front counts first.
        val people = plan.others.map { it.at to Tap.Turn(it.id) } + listOfNotNull(plan.waiting?.let { it.at to Tap.Choose(Pick.Somebody) })
        val bodies = plan.enemies.map { it.at to Tap.Choose(Pick.Dead(it.id)) } + people
        (plan.enemies.filter { !it.isDown && it.mood != Mood.ASLEEP }.map { it.at to Tap.Choose(Pick.Dead(it.id)) } + people).filter { (at, _) -> at.isDrawnAt(squares) }.maxByOrNull { (at, _) -> at.y }?.let { return it.second }
        bodies.minByOrNull { (at, _) -> away(at.squares()) }?.takeIf { (at, _) -> away(at.squares()) < BODY }?.let { return it.second }
        val near = (letters.map { Pick.Way(it.way) to it.at } + marks.mapNotNull { spot -> spot.mark.pick?.let { it to spot.at } }).minByOrNull { (it.second - at).getDistance() }
        if (near != null && (near.second - at).getDistance() < minOf(FINGER * dp / zoom, LETTER * square)) return Tap.Choose(near.first)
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
            placed += LetterSpot(label, clear.minByOrNull { (it - door).getDistance() } ?: free.firstOrNull() ?: door, way.id)
        }
        return placed
    }

    /** Whether a letter here is next to everybody, and not over or behind them. */
    private fun isClear(at: Offset) = bodies.none { (at - at.within(it)).getDistance() < letterRadius }

    /** In a corner of its room, away from the doors. Nobody has seen the others, so they are in the dark near where they should be. */
    private fun placeMarks(): List<MarkSpot> {
        val placed = mutableListOf<MarkSpot>()
        for (mark in plan.marks) {
            val spots = if (mark.room != null) {
                val inside = screen(mark.room).deflate(letterRadius + RoomArt.THICK * square + 2 * dp)
                (0..12).flatMap { y -> (0..12).map { x -> inside.topLeft + Offset(inside.width * x / 12, inside.height * y / 12) } }
            } else {
                (0..<plan.height).flatMap { y -> (0..<plan.width).map { x -> Offset(x + 0.5f, y + 0.5f) } }.filter { at -> plan.rooms.none { it.area.holds(at) } }.map(::at)
            }
            val taken = letters.map { it.at } + placed.map { it.at }
            val free = spots.filter { at -> taken.none { (it - at).getDistance() < 2 * letterRadius + dp } }.ifEmpty { spots }.let { far -> far.filter(::isClear).ifEmpty { far } }
            val at = if (mark.room == null) {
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

        /** Half as wide as somebody with their arms. */
        private const val WIDE = 0.24f

        /** Half as wide as a face, and as an arrow. */
        private const val FACE = 0.13f
        private const val ARROW = 0.1f

        /** How far off a tap can be, in squares. */
        private const val BODY = 0.34f

        /** Half as wide as somebody is drawn, and how far they reach up from where they stand. */
        private const val HALF = 0.17f
        private const val HIGH = 0.66f
        private const val LETTER = 0.36f
        private const val DOOR = 0.3f
        private const val YOU = 0.24f

        /** Half of a finger, in dp. */
        private const val FINGER = 24
    }
}

/**
 * What of the building is on the screen: all of it, or a part from close by. [area] is the part of the screen that nothing covers.
 * What it is around is always in the middle of that, also at the edge of a building.
 */
internal class Camera(private val building: Size, val area: Rect) {
    /** How large the whole building is, against how large it is from close by. */
    val far = minOf(area.width / building.width, area.height / building.height, 1f)

    /** [closeness] goes from 0 for the whole building to 1. */
    fun zoom(closeness: Float) = far + (1 - far) * closeness

    /** Where the corner of the picture goes when it is [around] this point of it. */
    fun corner(around: Offset, closeness: Float): Offset = area.center - between(Offset(building.width, building.height) / 2f, around, closeness) * zoom(closeness)

    companion object {
        /** So many squares fit across the screen from close by. */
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
