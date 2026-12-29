package dev.whatsleft.model

import kotlinx.serialization.Serializable

/**
 * Places inside a building are counted in points, from its upper left corner. A square is two steps wide, and a step has
 * four points. They are whole numbers, so that the same moves end in the same place on every phone.
 */
const val POINTS_PER_SQUARE = 8

const val POINTS_PER_STEP = 4

/** How much of a room the wall takes on each side, in points. */
const val WALL = 1

/** How much room somebody needs on each side of their middle, in points. */
const val BODY = 1

/** Where the middle of somebody is, in points. The cellar lies [below] the room above it, at the same [x] and [y]. */
@Serializable
data class Place(val x: Int, val y: Int, val below: Boolean = false)

/** A rectangle of points, which goes from [x] to [x] + [width]. */
@Serializable
data class Box(val x: Int, val y: Int, val width: Int, val height: Int) {
    val right: Int get() = x + width
    val bottom: Int get() = y + height
}

/** Two that only touch don't. */
fun Box.overlaps(other: Box): Boolean = x < other.right && other.x < right && y < other.bottom && other.y < bottom

fun Area.box(): Box = Box(x * POINTS_PER_SQUARE, y * POINTS_PER_SQUARE, width * POINTS_PER_SQUARE, height * POINTS_PER_SQUARE)

/** The whole square inside of the wall. */
fun WallSpot.square(): Box = Area(x, y, 1, 1).box()

/** Where somebody stands who is right in front of the middle of it. */
fun Furniture.front(): Place = when (back) {
    Side.TOP -> Place(box.x + box.width / 2, box.bottom + BODY)
    Side.BOTTOM -> Place(box.x + box.width / 2, box.y - BODY)
    Side.LEFT -> Place(box.right + BODY, box.y + box.height / 2)
    Side.RIGHT -> Place(box.x - BODY, box.y + box.height / 2)
}

/** Where somebody stands who has just come in here. */
fun WallSpot.doorstep(): Place = square().let {
    val middle = POINTS_PER_SQUARE / 2
    when (side) {
        Side.TOP -> Place(it.x + middle, it.y + WALL + BODY)
        Side.BOTTOM -> Place(it.x + middle, it.bottom - WALL - BODY)
        Side.LEFT -> Place(it.x + WALL + BODY, it.y + middle)
        Side.RIGHT -> Place(it.right - WALL - BODY, it.y + middle)
    }
}
