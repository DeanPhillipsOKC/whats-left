package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot
import kotlin.random.Random

/**
 * Decoration for the floor plan, measured in squares. It depends only on the type and shape of the room and on where its
 * doors are, all of which the player can see. So it can never hint at loot, and stays the same all raid. Colors are RGB.
 */
internal sealed interface Shape {
    /** Something [raised] stands on the floor and throws a shadow. The rest lies on top of the last thing that does. */
    data class Block(val area: Rect, val fill: Int, val corner: Float, val raised: Boolean) : Shape
    data class Round(val center: Offset, val radius: Float, val fill: Int, val raised: Boolean) : Shape

    /** [width] is in dp. */
    data class Line(val from: Offset, val to: Offset, val color: Int, val width: Float) : Shape
}

/** One thing in the room, and what it covers. */
internal data class Furnished(val area: Rect, val shapes: List<Shape>)

/** [width] runs along the wall and [depth] into the room. The shapes are drawn as if the wall were at the top. */
private class Piece(val width: Float, val depth: Float, val center: Boolean = false, val draw: Parts.() -> Unit)

private class Parts(val hand: Random) {
    val shapes = mutableListOf<Shape>()

    fun box(x: Float, y: Float, width: Float, height: Float, fill: Int, corner: Float = 0.06f) = block(x, y, width, height, fill, corner, true)

    fun flat(x: Float, y: Float, width: Float, height: Float, fill: Int, corner: Float = 0.03f) = block(x, y, width, height, fill, corner, false)

    private fun block(x: Float, y: Float, width: Float, height: Float, fill: Int, corner: Float, raised: Boolean) {
        shapes += Shape.Block(Rect(Offset(x, y), Size(width, height)), fill, corner, raised)
    }

    fun disc(x: Float, y: Float, radius: Float, fill: Int) {
        shapes += Shape.Round(Offset(x, y), radius, fill, true)
    }

    fun dot(x: Float, y: Float, radius: Float, fill: Int) {
        shapes += Shape.Round(Offset(x, y), radius, fill, false)
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int = LINE, width: Float = 1.2f) {
        shapes += Shape.Line(Offset(x1, y1), Offset(x2, y2), color, width)
    }

    /** Things in a row, with a gap here and there. */
    fun goods(x: Float, y: Float, width: Float, height: Float, colors: IntArray = GOODS) {
        for (index in 0 until (width / 0.24f).toInt()) {
            if (hand.nextFloat() > 0.18f) flat(x + index * 0.24f, y, 0.17f, height, colors[hand.nextInt(colors.size)])
        }
    }

    fun papers(x: Float, y: Float) {
        flat(x, y, 0.2f, 0.26f, PAPER, 0.01f)
        flat(x + 0.12f, y + 0.05f, 0.2f, 0.26f, 0xE2DAC4, 0.01f)
        line(x + 0.16f, y + 0.12f, x + 0.27f, y + 0.12f, 0x8D8674, 0.8f)
        line(x + 0.16f, y + 0.18f, x + 0.27f, y + 0.18f, 0x8D8674, 0.8f)
    }

    fun screen(x: Float, y: Float) {
        flat(x, y, 0.46f, 0.1f, 0x30343B)
        flat(x + 0.03f, y + 0.15f, 0.4f, 0.13f, 0x5A6068)
    }

    fun plate(x: Float, y: Float) {
        dot(x, y, 0.12f, PAPER)
        dot(x, y, 0.07f, 0xD8CFBB)
    }
}

private const val LINE = 0x25252A
private const val WOOD = 0x7A5B3E
private const val LIGHT_WOOD = 0xC9A878
private const val DARK_WOOD = 0x6B5140
private const val PAPER = 0xF0EBDD
private const val STEEL = 0xAEB5B7
private const val WHITE = 0xD5DADB
private const val CLOTH = 0x3F6F6C
private const val DARK = 0x3A3D42

private val GOODS = intArrayOf(0xC9B38A, 0x7E9A94, 0xB78A58, 0xD9D2BF, 0x8D7F9A, 0x6F8060)
private val PILLS = intArrayOf(0xF0EBDD, 0xB9D0CF, 0xD9D2BF, 0x9DB8A0, 0xC98F4E)
private val BOOKS = intArrayOf(0x4F6B7A, 0x6F8060, 0x8D7F9A, 0x7A5B3E, 0xC9B38A)

private fun shelves(width: Float, goods: IntArray = GOODS) = Piece(width, 0.46f) {
    box(0f, 0f, width, 0.46f, 0x75593B)
    goods(0.06f, 0.06f, width - 0.08f, 0.32f, goods)
}

private val crate = Piece(0.62f, 0.62f) {
    box(0f, 0f, 0.62f, 0.62f, 0xB08B5B)
    line(0f, 0f, 0.62f, 0.62f)
    line(0.62f, 0f, 0f, 0.62f)
}
private val boxes = Piece(0.85f, 0.6f) {
    box(0f, 0.05f, 0.45f, 0.45f, 0xB99A6B)
    line(0f, 0.27f, 0.45f, 0.27f, 0x8A6C44)
    box(0.45f, 0f, 0.38f, 0.34f, 0xA98658)
    line(0.64f, 0f, 0.64f, 0.34f, 0x7C5F3B)
}
private val barrel = Piece(0.5f, 0.5f) {
    disc(0.25f, 0.25f, 0.25f, 0x5D6F5C)
    dot(0.25f, 0.25f, 0.17f, 0x6D806B)
    dot(0.32f, 0.2f, 0.04f, DARK)
}
private val barCounter = Piece(1.9f, 0.95f) {
    box(0f, 0f, 1.9f, 0.5f, WOOD)
    flat(0.07f, 0.07f, 1.76f, 0.36f, 0xD9C7A3)
    flat(0.2f, 0.1f, 0.36f, 0.3f, 0x4B5058)
    plate(1f, 0.25f)
    dot(1.5f, 0.2f, 0.06f, 0x6F8060)
    for (index in 0..2) disc(0.45f + index * 0.5f, 0.77f, 0.15f, 0x9AA3A8)
}
private val till = Piece(1.6f, 0.56f) {
    box(0f, 0f, 1.6f, 0.56f, WOOD)
    flat(0.06f, 0.06f, 1.48f, 0.44f, 0xA98658)
    flat(0.2f, 0.12f, 0.4f, 0.32f, 0x4B5058)
    flat(0.25f, 0.16f, 0.3f, 0.1f, 0x8FA6A0)
    papers(1f, 0.12f)
}
private val shortTill = Piece(1f, 0.5f) {
    box(0f, 0f, 1f, 0.5f, WOOD)
    flat(0.12f, 0.1f, 0.38f, 0.3f, 0x4B5058)
    flat(0.17f, 0.14f, 0.28f, 0.1f, 0x8FA6A0)
}

private fun Parts.burners(x: Float, y: Float) {
    flat(x, y, 0.62f, 0.46f, DARK)
    for ((right, down) in listOf(0.15f to 0.13f, 0.47f to 0.13f, 0.15f to 0.34f, 0.47f to 0.34f)) dot(x + right, y + down, 0.075f, 0x7D8488)
    dot(x + 0.47f, y + 0.13f, 0.12f, LINE)
    line(x + 0.55f, y + 0.22f, x + 0.7f, y + 0.36f, LINE, 3f)
}

private fun Parts.basin(x: Float, y: Float) {
    flat(x, y, 0.58f, 0.38f, 0x7F898D)
    flat(x + 0.06f, y + 0.06f, 0.46f, 0.26f, 0x5D676C)
    line(x + 0.29f, y, x + 0.29f, y + 0.14f, WHITE, 3f)
}

private val kitchenCounter = Piece(2.7f, 0.56f) {
    box(0f, 0f, 2.7f, 0.56f, STEEL)
    burners(0.12f, 0.05f)
    basin(1.05f, 0.09f)
    flat(1.95f, 0.08f, 0.5f, 0.38f, 0xC49A66)
    line(2.03f, 0.36f, 2.33f, 0.18f, WHITE, 3f)
}
private val stove = Piece(0.7f, 0.56f) {
    box(0f, 0f, 0.7f, 0.56f, STEEL)
    burners(0.04f, 0.05f)
}
private val fridge = Piece(0.85f, 0.62f) {
    box(0f, 0f, 0.85f, 0.62f, WHITE)
    line(0.42f, 0f, 0.42f, 0.62f)
    line(0.36f, 0.54f, 0.14f, 0.54f, 0x555555, 2f)
}
private val island = Piece(1.35f, 0.68f, center = true) {
    box(0f, 0f, 1.35f, 0.68f, 0xB9C0C2)
    dot(0.35f, 0.33f, 0.17f, 0x8A9296)
    dot(0.9f, 0.35f, 0.11f, 0xC98F4E)
    dot(1.06f, 0.25f, 0.09f, 0x7D9A5B)
}
private val coffee = Piece(1.5f, 0.5f) {
    box(0f, 0f, 1.5f, 0.5f, 0x9C8460)
    basin(0.1f, 0.06f)
    flat(0.95f, 0.08f, 0.28f, 0.32f, DARK)
    dot(1.09f, 0.3f, 0.07f, 0x8FA6A0)
    dot(1.36f, 0.2f, 0.06f, PAPER)
}
private val vending = Piece(0.85f, 0.6f) {
    box(0f, 0f, 0.85f, 0.6f, 0x3E5C76)
    flat(0.06f, 0.4f, 0.56f, 0.14f, 0x9FB4BC)
    flat(0.68f, 0.38f, 0.1f, 0.16f, DARK)
}
private val table = Piece(1.64f, 1.64f, center = true) {
    for ((x, y) in listOf(0.2f to 0.82f, 1.44f to 0.82f, 0.82f to 0.2f, 0.82f to 1.44f)) disc(x, y, 0.17f, DARK_WOOD)
    disc(0.82f, 0.82f, 0.43f, LIGHT_WOOD)
    dot(0.7f, 0.74f, 0.12f, PAPER)
    dot(0.99f, 0.93f, 0.06f, PAPER)
}
private val booth = Piece(1.6f, 1.3f) {
    for (x in listOf(0f, 1.18f)) {
        box(x, 0f, 0.42f, 1.3f, CLOTH, 0.12f)
        for (index in 1..3) line(x + 0.06f, index * 0.325f, x + 0.36f, index * 0.325f, 0x1F4643)
    }
    box(0.5f, 0.08f, 0.6f, 1.14f, LIGHT_WOOD)
    plate(0.8f, 0.42f)
    dot(0.72f, 0.9f, 0.06f, 0x8C6239)
}

private fun bed(blanket: Int, frame: Int = DARK_WOOD) = Piece(1f, 1.6f) {
    box(0f, 0f, 1f, 1.6f, frame)
    flat(0.06f, 0.08f, 0.88f, 1.46f, WHITE, 0.05f)
    flat(0.16f, 0.12f, 0.68f, 0.32f, PAPER, 0.1f)
    flat(0.06f, 0.6f, 0.88f, 0.94f, blanket, 0.05f)
    flat(0.06f, 0.6f, 0.88f, 0.16f, 0xC9CFD3, 0.02f)
}

private val wardrobe = Piece(1.25f, 0.5f) {
    box(0f, 0f, 1.25f, 0.5f, WOOD)
    line(0.62f, 0f, 0.62f, 0.5f)
    dot(0.55f, 0.42f, 0.03f, LIGHT_WOOD)
    dot(0.7f, 0.42f, 0.03f, LIGHT_WOOD)
}
private val nightstand = Piece(0.42f, 0.42f) {
    box(0f, 0f, 0.42f, 0.42f, WOOD)
    dot(0.21f, 0.19f, 0.13f, 0xE6D3A8)
    dot(0.21f, 0.19f, 0.05f, PAPER)
}

private fun Parts.sofa(width: Float, seats: Int, color: Int, seam: Int) {
    box(0f, 0f, width, 0.72f, color, 0.12f)
    line(0.14f, 0.24f, width - 0.14f, 0.24f, seam)
    val wide = (width - 0.28f) / seats
    for (index in 0..seats) line(0.14f + index * wide, 0.24f, 0.14f + index * wide, 0.7f, seam)
}

private val sofa = Piece(1.75f, 0.72f) { sofa(1.75f, 2, 0x66788A, 0x3B4957) }
private val armchair = Piece(0.8f, 0.72f) { sofa(0.8f, 1, 0x8A7550, 0x54452B) }
private val television = Piece(1.3f, 0.42f) {
    box(0f, 0f, 1.3f, 0.42f, DARK_WOOD)
    flat(0.2f, 0.14f, 0.9f, 0.12f, 0x1F2228)
    line(0.24f, 0.27f, 1.06f, 0.27f, 0x6D7F92, 2f)
}
private val plant = Piece(0.5f, 0.5f) {
    disc(0.25f, 0.25f, 0.17f, 0xA8714A)
    for ((x, y) in listOf(0.14f to 0.17f, 0.36f to 0.16f, 0.4f to 0.32f, 0.12f to 0.34f, 0.26f to 0.4f)) dot(x, y, 0.1f, 0x5F7C4C)
    dot(0.25f, 0.25f, 0.1f, 0x7D9A5B)
}
private val tub = Piece(1.45f, 0.68f) {
    box(0f, 0f, 1.45f, 0.68f, WHITE, 0.14f)
    flat(0.1f, 0.1f, 1.25f, 0.48f, 0xA9BCC2, 0.2f)
    dot(0.3f, 0.34f, 0.04f, 0x5D676C)
    line(0f, 0.34f, 0.18f, 0.34f, 0x8A9296, 3f)
}
private val sink = Piece(0.6f, 0.45f) {
    box(0f, 0f, 0.6f, 0.45f, WHITE)
    flat(0.09f, 0.1f, 0.42f, 0.27f, 0xA9BCC2, 0.12f)
    line(0.3f, 0f, 0.3f, 0.16f, 0x8A9296, 3f)
}
private val toilet = Piece(0.44f, 0.68f) {
    box(0f, 0f, 0.44f, 0.2f, WHITE)
    disc(0.22f, 0.43f, 0.21f, WHITE)
    dot(0.22f, 0.44f, 0.12f, 0xA9BCC2)
}

private fun Parts.desk(width: Float) {
    box(0f, 0f, width, 0.56f, 0x7B5638)
    screen(width / 2 - 0.23f, 0.07f)
    papers(0.08f, 0.12f)
    disc(width / 2, 0.84f, 0.2f, 0x3B4654)
    dot(width / 2, 0.86f, 0.12f, 0x4E5C6D)
}

private val desk = Piece(1.5f, 1.05f) {
    desk(1.5f)
    dot(1.3f, 0.18f, 0.07f, 0x6F8060)
}
private val smallDesk = Piece(1.1f, 1.05f) { desk(1.1f) }
private val cabinet = Piece(0.5f, 0.5f) {
    box(0f, 0f, 0.5f, 0.5f, 0x7F898D)
    line(0f, 0.4f, 0.5f, 0.4f)
    line(0.18f, 0.45f, 0.32f, 0.45f, WHITE, 2f)
}
private val drawers = Piece(1.1f, 0.42f) {
    box(0f, 0f, 1.1f, 0.42f, 0x8F6B47)
    line(0.37f, 0f, 0.37f, 0.42f)
    line(0.73f, 0f, 0.73f, 0.42f)
    for (x in listOf(0.18f, 0.55f, 0.91f)) dot(x, 0.35f, 0.03f, LIGHT_WOOD)
}
private val stairs = Piece(1.2f, 1.3f) {
    box(0f, 0f, 1.2f, 1.3f, 0x77736A)
    for (step in 1..6) flat(0.05f, step * 0.18f, 1.1f, 0.14f, 0x8D887C + step * 0x080808, 0.01f)
    line(0.03f, 0f, 0.03f, 1.3f, 0xC39A64, 3f)
    line(1.17f, 0f, 1.17f, 1.3f, 0xC39A64, 3f)
}
private val workbench = Piece(1.9f, 0.58f) {
    box(0f, 0f, 1.9f, 0.58f, 0x9C7346)
    for (y in listOf(0.2f, 0.4f)) line(0f, y, 1.9f, y, 0x6E4F2D, 1f)
    flat(0.12f, 0.16f, 0.3f, 0.26f, 0x5D676C)
    line(0.27f, 0.1f, 0.27f, 0.5f, STEEL, 3f)
    line(0.75f, 0.14f, 1.05f, 0.34f, 0xC39A64, 3f)
    flat(1f, 0.28f, 0.16f, 0.12f, DARK)
    line(1.3f, 0.4f, 1.7f, 0.22f, STEEL, 3f)
}
private val shortBench = Piece(1.1f, 0.55f) {
    box(0f, 0f, 1.1f, 0.55f, 0x9C7346)
    line(0f, 0.27f, 1.1f, 0.27f, 0x6E4F2D, 1f)
    line(0.2f, 0.12f, 0.5f, 0.36f, 0xC39A64, 3f)
    flat(0.7f, 0.12f, 0.26f, 0.26f, 0x5D676C)
}
private val toolChest = Piece(0.9f, 0.5f) {
    box(0f, 0f, 0.9f, 0.5f, 0x3E5C76)
    for (index in 1..2) line(index * 0.3f, 0f, index * 0.3f, 0.5f)
    line(0.05f, 0.42f, 0.85f, 0.42f, STEEL, 2f)
}

private fun seats(count: Int, color: Int = 0x4F6B7A) = Piece(count * 0.45f, 0.45f) {
    for (index in 0 until count) {
        box(index * 0.45f + 0.02f, 0f, 0.4f, 0.42f, color, 0.08f)
        line(index * 0.45f + 0.07f, 0.11f, index * 0.45f + 0.37f, 0.11f)
    }
}

private val reception = Piece(1.9f, 0.95f) {
    box(0f, 0.35f, 1.9f, 0.55f, WOOD)
    box(0f, 0f, 0.42f, 0.6f, WOOD)
    flat(0.06f, 0.41f, 1.78f, 0.43f, 0xB08B5B)
    screen(0.6f, 0.46f)
    papers(1.25f, 0.48f)
    dot(1.75f, 0.62f, 0.06f, 0xF2B84B)
}
private val couch = Piece(1.6f, 0.68f) {
    box(0f, 0f, 1.6f, 0.68f, 0x8FB0A6, 0.08f)
    flat(0.06f, 0.14f, 1.48f, 0.4f, PAPER, 0.02f)
    flat(0.08f, 0.1f, 0.34f, 0.48f, WHITE, 0.08f)
}
private val trolley = Piece(0.7f, 0.42f) {
    box(0f, 0f, 0.7f, 0.42f, STEEL)
    flat(0.06f, 0.06f, 0.26f, 0.3f, PAPER)
    dot(0.45f, 0.14f, 0.05f, 0x9DB8A0)
    dot(0.56f, 0.26f, 0.05f, 0xC98F4E)
}

private fun pupils(count: Int) = Piece(count * 0.75f - 0.1f, 0.85f) {
    for (index in 0 until count) {
        val left = index * 0.75f
        disc(left + 0.32f, 0.68f, 0.15f, 0x4F6B7A)
        box(left, 0f, 0.64f, 0.46f, LIGHT_WOOD)
        if (hand.nextBoolean()) papers(left + 0.1f, 0.08f)
    }
}

private fun lockers(count: Int) = Piece(count * 0.36f, 0.4f) {
    box(0f, 0f, count * 0.36f, 0.4f, 0x6F8294)
    for (index in 0 until count) {
        if (index > 0) line(index * 0.36f, 0f, index * 0.36f, 0.4f)
        line(index * 0.36f + 0.1f, 0.33f, index * 0.36f + 0.26f, 0.33f, 0x3B4654, 1f)
    }
}

private val bench = Piece(1.2f, 0.34f) {
    box(0f, 0f, 1.2f, 0.34f, 0x9C7346)
    line(0f, 0.17f, 1.2f, 0.17f, 0x6E4F2D)
}
private val mats = Piece(1.5f, 0.9f) {
    box(0f, 0f, 1.5f, 0.9f, 0x4A6480, 0.03f)
    line(0.75f, 0f, 0.75f, 0.9f)
    line(0.05f, 0.45f, 1.45f, 0.45f, 0x36495E)
}
private val balls = Piece(1.2f, 0.45f) {
    box(0f, 0f, 1.2f, 0.45f, 0x5D676C)
    for (index in 0..3) dot(0.17f + index * 0.285f, 0.22f, 0.13f, if (index == 2) PAPER else 0xC4793A)
}
private val cell = Piece(1.8f, 1.15f) {
    box(0.1f, 0f, 1.5f, 0.62f, 0x5D676C)
    flat(0.14f, 0.05f, 1.42f, 0.52f, 0x8A9296, 0.05f)
    flat(0.18f, 0.1f, 0.3f, 0.42f, WHITE, 0.08f)
    line(0f, 1.1f, 1.8f, 1.1f, DARK, 4f)
    for (index in 0..9) dot(index * 0.2f, 1.1f, 0.045f, STEEL)
}
private val bunk = Piece(1.6f, 0.68f) {
    box(0f, 0f, 1.6f, 0.68f, 0x5D676C)
    flat(0.05f, 0.05f, 1.5f, 0.58f, 0x8A9296, 0.05f)
    flat(0.09f, 0.11f, 0.32f, 0.46f, WHITE, 0.08f)
}

private fun pews(rows: Int) = Piece(2.7f, rows * 0.72f - 0.3f, center = true) {
    for (row in 0 until rows) for (x in listOf(0f, 1.55f)) {
        box(x, row * 0.72f, 1.15f, 0.4f, 0x8A6238)
        line(x + 0.03f, row * 0.72f + 0.29f, x + 1.12f, row * 0.72f + 0.29f, 0x553A1E)
    }
}

private val altar = Piece(1.5f, 0.6f) {
    box(0f, 0f, 1.5f, 0.6f, PAPER)
    flat(0.5f, 0f, 0.5f, 0.6f, 0xD8CFBB, 0.01f)
    line(0.75f, 0.12f, 0.75f, 0.48f, 0xB8893A, 3f)
    line(0.63f, 0.24f, 0.87f, 0.24f, 0xB8893A, 3f)
    for (x in listOf(0.2f, 1.3f)) dot(x, 0.25f, 0.07f, 0xE6D3A8)
}
private val candles = Piece(0.6f, 0.4f) {
    box(0f, 0f, 0.6f, 0.4f, DARK_WOOD)
    for ((x, y) in listOf(0.13f to 0.13f, 0.3f to 0.13f, 0.47f to 0.13f, 0.2f to 0.28f, 0.4f to 0.28f)) dot(x, y, 0.05f, PAPER)
}
private val chest = Piece(0.8f, 0.5f) {
    box(0f, 0f, 0.8f, 0.5f, 0x8A6238)
    line(0.15f, 0f, 0.15f, 0.5f, 0x4A3420, 2f)
    line(0.65f, 0f, 0.65f, 0.5f, 0x4A3420, 2f)
    dot(0.4f, 0.43f, 0.05f, 0xB8893A)
}
private val books = shelves(1.3f, BOOKS)

/** The most telling thing first, because a small room only has space for that. Of the pieces in one list, the first that fits is used. */
private val furniture: Map<String, List<List<Piece>>> = mapOf(
    "room.entry_hall" to listOf(listOf(drawers), listOf(bench), listOf(plant)),
    "room.living_room" to listOf(listOf(sofa, armchair), listOf(television), listOf(armchair), listOf(plant), listOf(books)),
    "room.kitchen" to listOf(listOf(kitchenCounter, stove), listOf(fridge), listOf(island), listOf(shelves(1.1f)), listOf(sink)),
    "room.bedroom" to listOf(listOf(bed(0x66788A)), listOf(wardrobe, drawers), listOf(nightstand), listOf(drawers)),
    "room.bathroom" to listOf(listOf(tub, toilet), listOf(sink), listOf(toilet)),
    "room.office" to listOf(listOf(desk, smallDesk), listOf(books, cabinet), listOf(cabinet), listOf(plant)),
    "room.break_room" to listOf(listOf(coffee, sink), listOf(table), listOf(vending), listOf(seats(3))),
    "room.storeroom" to listOf(listOf(shelves(2.2f), shelves(1.2f)), listOf(shelves(1.7f), crate), listOf(crate), listOf(boxes), listOf(shelves(1.2f))),
    "room.cellar" to listOf(listOf(shelves(2.2f), shelves(1.2f)), listOf(barrel), listOf(crate), listOf(boxes), listOf(shelves(1.2f))),
    "room.stairwell" to listOf(listOf(stairs), listOf(boxes)),
    "room.shop_floor" to listOf(listOf(till, shortTill)) + List(5) { listOf(shelves(2f), shelves(1.2f)) } + listOf(listOf(crate)),
    "room.pharmacy_counter" to listOf(listOf(till, shortTill)) + List(3) { listOf(shelves(1.7f, PILLS), shelves(1f, PILLS)) },
    "room.workshop" to listOf(listOf(workbench, shortBench), listOf(toolChest), listOf(shelves(1.3f)), listOf(crate), listOf(barrel)),
    "room.dining_room" to listOf(listOf(booth), listOf(booth), listOf(barCounter, coffee), listOf(table), listOf(booth), listOf(plant)),
    "room.waiting_room" to listOf(listOf(seats(4), seats(3)), listOf(reception, smallDesk), listOf(seats(4), seats(3)), listOf(plant), listOf(plant)),
    "room.hallway" to listOf(listOf(lockers(4)), listOf(bench), listOf(plant), listOf(lockers(3))),
    "room.exam_room" to listOf(listOf(couch), listOf(sink), listOf(trolley), listOf(shelves(1.1f, PILLS))),
    "room.ward" to List(4) { listOf(bed(0x8FB0A6, STEEL)) } + listOf(listOf(trolley), listOf(cabinet)),
    "room.classroom" to listOf(listOf(pupils(3), pupils(2)), listOf(desk, smallDesk), listOf(pupils(3), pupils(2)), listOf(pupils(3)), listOf(books)),
    "room.gym" to listOf(listOf(mats), listOf(balls), listOf(bench), listOf(mats), listOf(bench)),
    "room.front_desk" to listOf(listOf(reception, smallDesk), listOf(seats(4), seats(3)), listOf(cabinet), listOf(plant), listOf(seats(3))),
    "room.squad_room" to listOf(listOf(desk, smallDesk), listOf(desk), listOf(cabinet), listOf(lockers(4)), listOf(smallDesk)),
    "room.cells" to listOf(listOf(cell, bunk), listOf(cell), listOf(toilet), listOf(bench)),
    "room.evidence_room" to listOf(listOf(shelves(2.2f), shelves(1.2f)), listOf(boxes), listOf(shelves(1.7f)), listOf(crate), listOf(cabinet)),
    "room.nave" to listOf(listOf(pews(4), pews(3), pews(2), bench), listOf(candles), listOf(candles), listOf(bench), listOf(plant)),
    "room.chapel" to listOf(listOf(altar), listOf(bench), listOf(candles), listOf(bench)),
    "room.vestry" to listOf(listOf(wardrobe), listOf(chest), listOf(candles), listOf(drawers)),
)

/** Furniture against the walls, clear of every door and window. Measured in squares of the whole plan. */
internal fun furnish(room: PlanRoom, ways: List<WallSpot>): List<Furnished> {
    val area = room.area.run { Rect(Offset(x.toFloat(), y.toFloat()), Size(width.toFloat(), height.toFloat())) }
    val hand = Random(room.area.hashCode())
    // The square on this side of each way stays free. A way belongs to the room on one of its two sides.
    val taken = ways.flatMap { listOf(it.square(), it.squareBeyond()) }.filter { area.contains(it.center) }.toMutableList()
    var space = area.width * area.height * 0.42f
    val things = mutableListOf<Furnished>()
    for (choice in furniture[room.type.value].orEmpty()) {
        val (piece, place) = choice.filter { it.width * it.depth <= space }.firstNotNullOfOrNull { piece ->
            places(piece, area, hand).firstOrNull { place ->
                val needs = place.area(piece).inflate(0.08f)
                taken.none(needs::overlaps)
            }?.let { piece to it }
        } ?: continue
        taken += place.area(piece)
        space -= piece.width * piece.depth
        things += Furnished(place.area(piece), Parts(Random(hand.nextInt())).apply(piece.draw).shapes.map(place::put))
    }
    return things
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
        is Shape.Block -> shape.copy(area = turned(shape.area))
        is Shape.Round -> shape.copy(center = point(shape.center))
        is Shape.Line -> shape.copy(from = point(shape.from), to = point(shape.to))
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
