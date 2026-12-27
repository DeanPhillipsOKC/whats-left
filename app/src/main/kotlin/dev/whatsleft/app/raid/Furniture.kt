package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot
import kotlin.random.Random

/**
 * Decoration for the floor plan, measured in squares. It depends only on the type and shape of the room and on where its
 * doors are, all of which the player can see. So it can never hint at loot, and stays the same all raid.
 */
internal sealed interface Shape {
    data class Block(val area: Rect) : Shape
    data class Round(val center: Offset, val radius: Float) : Shape
    data class Line(val from: Offset, val to: Offset) : Shape
}

/** [width] runs along the wall and [depth] into the room. The shapes are drawn as if the wall were at the top. */
private class Piece(val width: Float, val depth: Float, val shapes: List<Shape>, val center: Boolean = false)

private fun block(x: Float, y: Float, width: Float, height: Float) = Shape.Block(Rect(Offset(x, y), Size(width, height)))

private fun box(width: Float, depth: Float, vararg details: Shape) = Piece(width, depth, listOf(block(0f, 0f, width, depth)) + details)

private fun line(x1: Float, y1: Float, x2: Float, y2: Float) = Shape.Line(Offset(x1, y1), Offset(x2, y2))

private fun round(radius: Float) = Piece(2 * radius, 2 * radius, listOf(Shape.Round(Offset(radius, radius), radius)))

private val shelves = box(1.7f, 0.45f, line(0.55f, 0.05f, 0.55f, 0.4f), line(1.1f, 0.05f, 1.1f, 0.4f))
private val shortShelves = box(1.1f, 0.4f, line(0.55f, 0.05f, 0.55f, 0.35f))
private val crate = box(0.5f, 0.5f, line(0.05f, 0.05f, 0.45f, 0.45f))
private val counter = box(1.7f, 0.5f)
private val sink = box(0.55f, 0.4f, Shape.Round(Offset(0.27f, 0.2f), 0.12f))
private val stove = box(0.6f, 0.5f, Shape.Round(Offset(0.17f, 0.25f), 0.1f), Shape.Round(Offset(0.43f, 0.25f), 0.1f))
private val sofa = box(1.6f, 0.65f, line(0.1f, 0.2f, 1.5f, 0.2f))
private val bed = box(1.0f, 1.5f, line(0.12f, 0.4f, 0.88f, 0.4f))
private val tub = box(1.3f, 0.6f, line(0.2f, 0.3f, 1.05f, 0.3f))
private val desk = Piece(1.3f, 0.95f, listOf(block(0f, 0f, 1.3f, 0.5f), Shape.Round(Offset(0.65f, 0.75f), 0.18f)))
private val couch = box(1.3f, 0.6f, line(0.35f, 0.05f, 0.35f, 0.55f))
private val chairs = box(1.7f, 0.4f, line(0.42f, 0.05f, 0.42f, 0.35f), line(0.85f, 0.05f, 0.85f, 0.35f), line(1.28f, 0.05f, 1.28f, 0.35f))
private val schoolDesks = box(1.5f, 0.45f, line(0.5f, 0.05f, 0.5f, 0.4f), line(1.0f, 0.05f, 1.0f, 0.4f))
private val bunk = box(1.5f, 0.6f, line(0.35f, 0.05f, 0.35f, 0.55f))
private val booth = Piece(1.5f, 0.9f, listOf(block(0f, 0f, 0.35f, 0.9f), block(0.45f, 0.1f, 0.6f, 0.7f), block(1.15f, 0f, 0.35f, 0.9f)))
private val pews = Piece(2.6f, 2.5f, List(4) { block(0f, it * 0.7f, 1.15f, 0.35f) } + List(4) { block(1.45f, it * 0.7f, 1.15f, 0.35f) }, center = true)
private val altar = box(1.4f, 0.5f, line(0.7f, 0.1f, 0.7f, 0.4f), line(0.55f, 0.2f, 0.85f, 0.2f))
private val bars = Piece(1.6f, 0.9f, listOf(block(0f, 0f, 1.6f, 0.4f)) + List(6) { line(0.05f + it * 0.3f, 0.45f, 0.05f + it * 0.3f, 0.9f) })
private val stairs = Piece(0.95f, 0.85f, List(5) { line(0f, 0.08f + it * 0.18f, 0.95f, 0.08f + it * 0.18f) })
private val table = Piece(
    1.7f,
    1.4f,
    listOf(
        Shape.Round(Offset(0.85f, 0.55f), 0.4f),
        Shape.Round(Offset(0.2f, 0.55f), 0.16f),
        Shape.Round(Offset(1.5f, 0.55f), 0.16f),
        Shape.Round(Offset(0.85f, 1.18f), 0.16f),
    ),
    center = true,
)

/** The most telling piece first, because a small room only has space for that. */
private val furniture: Map<String, List<Piece>> = mapOf(
    "room.entry_hall" to listOf(box(1.1f, 0.35f), round(0.17f)),
    "room.living_room" to listOf(sofa, box(1.2f, 0.35f), box(0.65f, 0.65f, line(0.1f, 0.2f, 0.55f, 0.2f)), round(0.2f)),
    "room.kitchen" to listOf(counter, table, stove, sink),
    "room.bedroom" to listOf(bed, box(1.2f, 0.45f, line(0.6f, 0.05f, 0.6f, 0.4f)), box(0.35f, 0.35f)),
    "room.bathroom" to listOf(tub, sink, round(0.2f)),
    "room.office" to listOf(desk, shortShelves, box(0.45f, 0.45f)),
    "room.break_room" to listOf(table, counter, sink),
    "room.storeroom" to listOf(shelves, shelves, crate, shortShelves, crate),
    "room.stairwell" to listOf(stairs),
    "room.shop_floor" to listOf(shelves, shelves, shelves, counter, shelves, shelves),
    "room.pharmacy_counter" to listOf(counter, shelves, shortShelves, shortShelves),
    "room.workshop" to listOf(counter, box(0.5f, 0.9f), crate, shortShelves),
    "room.dining_room" to listOf(booth, booth, counter, table, booth),
    "room.waiting_room" to listOf(chairs, desk, chairs, round(0.2f)),
    "room.hallway" to listOf(box(1.1f, 0.3f), box(0.8f, 0.3f), round(0.17f)),
    "room.exam_room" to listOf(couch, sink, round(0.16f), shortShelves),
    "room.ward" to listOf(bed, bed, bed, bed, box(0.35f, 0.35f)),
    "room.classroom" to listOf(schoolDesks, desk, schoolDesks, schoolDesks, shortShelves),
    "room.gym" to listOf(box(1.2f, 0.7f, line(0.6f, 0.05f, 0.6f, 0.65f)), chairs, crate, chairs),
    "room.front_desk" to listOf(counter, chairs, desk, chairs),
    "room.squad_room" to listOf(desk, desk, shortShelves, desk),
    "room.cells" to listOf(bars, bars, bunk),
    "room.evidence_room" to listOf(shelves, crate, shelves, shortShelves),
    "room.nave" to listOf(pews, chairs, chairs, round(0.2f), round(0.2f)),
    "room.chapel" to listOf(altar, chairs, round(0.17f)),
    "room.vestry" to listOf(box(1.2f, 0.45f, line(0.6f, 0.05f, 0.6f, 0.4f)), box(0.6f, 0.4f), round(0.17f)),
)

/** Furniture against the walls, clear of every door and window. Measured in squares of the whole plan. */
internal fun furnish(room: PlanRoom, ways: List<WallSpot>): List<Shape> {
    val area = room.area.run { Rect(Offset(x.toFloat(), y.toFloat()), Size(width.toFloat(), height.toFloat())) }
    val hand = Random(room.area.hashCode())
    // The square on this side of each way stays free. A way belongs to the room on one of its two sides.
    val taken = ways.flatMap { listOf(it.square(), it.squareBeyond()) }.filter { area.contains(it.center) }.toMutableList()
    var space = area.width * area.height * 0.4f
    val shapes = mutableListOf<Shape>()
    for (piece in furniture[room.type.value].orEmpty()) {
        if (piece.width * piece.depth > space) continue
        val place = places(piece, area, hand).firstOrNull { place ->
            val needs = place.area(piece).inflate(0.08f)
            taken.none(needs::overlaps)
        } ?: continue
        taken += place.area(piece)
        space -= piece.width * piece.depth
        shapes += piece.shapes.map(place::put)
    }
    return shapes
}

private fun places(piece: Piece, area: Rect, hand: Random): List<Place> {
    if (piece.center) {
        val corner = area.center - Offset(piece.width / 2, piece.depth / 2)
        return if (minOf(area.width, area.height) < 3f) emptyList() else listOf(Place(corner, Side.TOP))
    }
    val gap = 0.16f
    return Side.entries.shuffled(hand).flatMap { wall ->
        val across = wall == Side.LEFT || wall == Side.RIGHT
        val length = if (across) area.height else area.width
        val room = if (across) area.width else area.height
        val last = length - gap - piece.width
        if (last < gap || room < piece.depth + 2 * gap) return@flatMap emptyList()
        // From one corner to the other, because furniture is seldom in the middle of a wall.
        val steps = generateSequence(gap) { it + 0.25f }.takeWhile { it < last }.toList() + last
        (if (hand.nextBoolean()) steps else steps.asReversed()).map { along ->
            when (wall) {
                Side.TOP -> Place(Offset(area.left + along, area.top + gap), wall)
                Side.BOTTOM -> Place(Offset(area.left + along, area.bottom - gap), wall)
                Side.LEFT -> Place(Offset(area.left + gap, area.top + along), wall)
                Side.RIGHT -> Place(Offset(area.right - gap, area.top + along), wall)
            }
        }
    }
}

/** Where the start of a piece touches its wall. */
private class Place(private val at: Offset, private val wall: Side) {
    private fun point(local: Offset) = at + when (wall) {
        Side.TOP -> local
        Side.BOTTOM -> Offset(local.x, -local.y)
        Side.LEFT -> Offset(local.y, local.x)
        Side.RIGHT -> Offset(-local.y, local.x)
    }

    private fun turned(local: Rect): Rect {
        val (one, other) = point(local.topLeft) to point(local.bottomRight)
        return Rect(minOf(one.x, other.x), minOf(one.y, other.y), maxOf(one.x, other.x), maxOf(one.y, other.y))
    }

    fun area(piece: Piece) = turned(Rect(0f, 0f, piece.width, piece.depth))

    fun put(shape: Shape): Shape = when (shape) {
        is Shape.Block -> Shape.Block(turned(shape.area))
        is Shape.Round -> Shape.Round(point(shape.center), shape.radius)
        is Shape.Line -> Shape.Line(point(shape.from), point(shape.to))
    }
}

private fun WallSpot.square() = Rect(Offset(x.toFloat(), y.toFloat()), Size(1f, 1f))

private fun WallSpot.squareBeyond() = square().translate(
    when (side) {
        Side.TOP -> Offset(0f, -1f)
        Side.BOTTOM -> Offset(0f, 1f)
        Side.LEFT -> Offset(-1f, 0f)
        Side.RIGHT -> Offset(1f, 0f)
    },
)
