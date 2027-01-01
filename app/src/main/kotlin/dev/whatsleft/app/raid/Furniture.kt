package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import dev.whatsleft.model.POINTS_PER_SQUARE
import dev.whatsleft.model.Side
import kotlin.random.Random

/**
 * How furniture is drawn, measured in squares. Where it stands comes from the building, and never from what is hidden in it, so it
 * can't hint at loot. Colors are RGB.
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
private class Piece(val width: Float, val depth: Float, val draw: Parts.() -> Unit)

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
private val island = Piece(1.35f, 0.68f) {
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
private val table = Piece(1.64f, 1.64f) {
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

private fun pews(rows: Int) = Piece(2.7f, rows * 0.72f - 0.3f) {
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

/** Two desks back to back, with a low screen between them. */
private fun cubicles(width: Float) = Piece(width, 1f) {
    box(0f, 0.26f, width, 0.48f, 0x8D8674)
    line(0f, 0.5f, width, 0.5f, 0x4E5C6D, 4f)
    val seats = (width / 0.9f).toInt().coerceAtLeast(1)
    for (index in 0 until seats) {
        val x = (index + 0.5f) * width / seats
        screen(x - 0.23f, 0.56f)
        disc(x, 0.87f, 0.13f, 0x3B4654)
        disc(x + 0.06f, 0.13f, 0.13f, 0x3B4654)
        if (hand.nextBoolean()) papers(x - 0.35f, 0.29f) else dot(x - 0.2f, 0.36f, 0.05f, PAPER)
    }
}

private val longTable = Piece(2.5f, 1.1f) {
    for (index in 0..3) for (y in listOf(0.14f, 0.96f)) disc(0.45f + index * 0.54f, y, 0.14f, 0x3B4654)
    box(0.1f, 0.24f, 2.3f, 0.62f, DARK_WOOD, 0.28f)
    line(0.4f, 0.55f, 2.1f, 0.55f, 0x8A6238)
    papers(0.55f, 0.36f)
    papers(1.5f, 0.4f)
    dot(1.25f, 0.5f, 0.09f, 0x5A6068)
}
private val tellers = Piece(3.75f, 0.62f) {
    box(0f, 0f, 3.75f, 0.62f, 0x6A4A32)
    flat(0.05f, 0.05f, 3.65f, 0.22f, 0x8A6238)
    line(0f, 0.34f, 3.75f, 0.34f, 0x9FB4BC, 4f)
    for (index in 0..4) {
        line(index * 0.935f, 0.1f, index * 0.935f, 0.6f, 0xB8893A, 3f)
        if (index < 4) flat(index * 0.935f + 0.32f, 0.38f, 0.3f, 0.16f, 0xD9C7A3)
    }
}
private val ropePosts = Piece(1.75f, 0.25f) {
    line(0.12f, 0.13f, 1.63f, 0.13f, 0x8C2F2A, 5f)
    for (x in listOf(0.12f, 0.87f, 1.63f)) disc(x, 0.13f, 0.1f, 0xB8893A)
}

/** Little doors, and some of them hang open. */
private fun depositBoxes(width: Float) = Piece(width, 0.5f) {
    box(0f, 0f, width, 0.5f, 0x7F898D)
    for (index in 0 until (width / 0.2f).toInt()) {
        flat(index * 0.2f + 0.03f, 0.26f, 0.14f, 0.18f, if (hand.nextFloat() < 0.25f) LINE else 0xB8B089)
        dot(index * 0.2f + 0.1f, 0.37f, 0.02f, LINE)
    }
}

private val moneyCart = Piece(0.85f, 0.5f) {
    box(0f, 0f, 0.85f, 0.5f, STEEL)
    for (index in 0..2) for (y in listOf(0.07f, 0.27f)) if (hand.nextFloat() > 0.25f) flat(0.08f + index * 0.25f, y, 0.19f, 0.15f, 0x7F9468)
}
private val suitcases = Piece(0.75f, 0.5f) {
    box(0f, 0.04f, 0.46f, 0.4f, 0x8A4A32)
    line(0.1f, 0.04f, 0.1f, 0.44f, 0x4A2A1A, 2f)
    line(0.36f, 0.04f, 0.36f, 0.44f, 0x4A2A1A, 2f)
    box(0.5f, 0f, 0.24f, 0.36f, 0x3E5C76)
    line(0.56f, 0.18f, 0.68f, 0.18f)
}
private val laundryCart = Piece(0.85f, 0.6f) {
    box(0f, 0f, 0.85f, 0.6f, 0x8D8674, 0.1f)
    for ((x, y) in listOf(0.22f to 0.2f, 0.5f to 0.3f, 0.66f to 0.18f, 0.3f to 0.42f)) dot(x, y, 0.15f, if (hand.nextBoolean()) PAPER else WHITE)
}
private val CLOTHES = intArrayOf(0x7C4038, 0x3E5C76, 0xC9B38A, 0x4F6B5A, 0x5E4A66, 0xB0813A, 0x30343B)

private val clothesRack = Piece(3f, 0.5f) {
    val width = 3f
    box(0f, 0.19f, width, 0.12f, 0x5D676C)
    for (index in 0 until (width / 0.13f).toInt()) if (hand.nextFloat() > 0.15f) flat(0.04f + index * 0.13f, hand.nextFloat() * 0.06f, 0.1f, 0.42f, CLOTHES[hand.nextInt(CLOTHES.size)], 0.04f)
    line(0f, 0.25f, width, 0.25f, STEEL, 2f)
}

private val mannequin = Piece(0.38f, 0.38f) {
    disc(0.19f, 0.19f, 0.18f, CLOTHES[hand.nextInt(CLOTHES.size)])
    dot(0.19f, 0.17f, 0.09f, 0xE2D2BC)
}

private fun fittingBooths(count: Int) = Piece(count * 1.06f, 0.75f) {
    for (index in 0 until count) {
        val x = index * 1.06f
        box(x, 0f, 1f, 0.66f, 0x6B5140)
        flat(x + 0.07f, 0.07f, 0.86f, 0.56f, 0xA08A76)
        val drawn = if (hand.nextBoolean()) 0.86f else 0.3f
        flat(x + 0.07f, 0.6f, drawn, 0.11f, 0x7C4038)
        for (fold in 1 until (drawn / 0.12f).toInt()) line(x + 0.07f + fold * 0.12f, 0.6f, x + 0.07f + fold * 0.12f, 0.71f, 0x4E2520)
    }
}

private val mirror = Piece(0.85f, 0.2f) {
    box(0f, 0f, 0.85f, 0.18f, 0xB8893A)
    flat(0.05f, 0.05f, 0.75f, 0.09f, 0xC4D6DC)
    line(0.3f, 0.05f, 0.42f, 0.14f, WHITE, 2f)
}
private val craneDesk = Piece(1.1f, 0.6f) {
    box(0f, 0f, 1.1f, 0.6f, 0xC99A2E)
    for (index in 0..4) line(index * 0.24f, 0.6f, index * 0.24f + 0.12f, 0.48f, LINE, 4f)
    flat(0.12f, 0.08f, 0.5f, 0.3f, DARK)
    dot(0.25f, 0.23f, 0.07f, 0xB4311F)
    dot(0.48f, 0.23f, 0.07f, 0x6F8060)
    line(0.85f, 0.34f, 0.85f, 0.1f, STEEL, 5f)
    dot(0.85f, 0.1f, 0.08f, 0xB4311F)
}

private fun container(width: Float, depth: Float) = Piece(width, depth) {
    val (color, rib) = listOf(0x8C4A32 to 0x5E2F1F, 0x3E5C76 to 0x263C50, 0x5D6F5C to 0x3C4A3B)[hand.nextInt(3)]
    box(0f, 0f, width, depth, color, 0.02f)
    for (index in 1 until (width / 0.14f).toInt()) line(index * 0.14f, 0.05f, index * 0.14f, depth - 0.05f, rib, 1.6f)
    line(0f, 0.04f, width, 0.04f, rib, 3f)
    line(0f, depth - 0.04f, width, depth - 0.04f, rib, 3f)
}

private val tractor = Piece(1.38f, 2f) {
    for (x in listOf(0f, 1.08f)) box(x, 0.06f, 0.3f, 0.8f, DARK, 0.1f)
    for (x in listOf(0.14f, 1.02f)) box(x, 1.44f, 0.22f, 0.46f, DARK, 0.08f)
    box(0.32f, 0.2f, 0.74f, 0.66f, 0x9A3A2A)
    box(0.4f, 0.86f, 0.58f, 1.08f, 0xB0483A)
    line(0.69f, 0.95f, 0.69f, 1.85f, 0x6E261C, 2f)
    dot(0.69f, 0.42f, 0.16f, LINE)
    dot(0.69f, 0.74f, 0.1f, 0x6D767A)
    dot(0.82f, 1.2f, 0.05f, LINE)
}
private val hayBales = Piece(1.38f, 0.75f) {
    for ((x, y, wide) in listOf(Triple(0f, 0f, 0.67f), Triple(0.7f, 0.04f, 0.67f), Triple(0.3f, 0.36f, 0.72f))) {
        box(x, y, wide, 0.37f, 0xC9A94E)
        repeat(7) { val at = x + 0.05f + hand.nextFloat() * (wide - 0.2f); val down = y + 0.05f + hand.nextFloat() * 0.27f; line(at, down, at + 0.12f, down + 0.02f, if (it % 2 == 0) 0xE0C878 else 0x9A7C30, 1f) }
        for (string in listOf(0.25f, 0.72f)) line(x + wide * string, y, x + wide * string, y + 0.37f, 0x7A5B3E, 1.4f)
    }
}
private val stall = Piece(1.75f, 1.25f) {
    flat(0.06f, 0.06f, 1.63f, 1.1f, 0xB8984C)
    repeat(16) { val (x, y) = 0.12f + hand.nextFloat() * 1.4f to 0.12f + hand.nextFloat() * 0.95f; line(x, y, x + 0.12f, y + hand.nextFloat() * 0.06f, 0xE0C878, 1f) }
    for (x in listOf(0f, 1.66f)) box(x, 0f, 0.09f, 1.25f, WOOD, 0.02f)
    box(0f, 1.14f, 0.9f, 0.09f, WOOD, 0.02f)
}
private val trough = Piece(1.5f, 0.38f) {
    box(0f, 0f, 1.5f, 0.38f, WOOD)
    flat(0.07f, 0.07f, 1.36f, 0.24f, 0x4E6468)
    line(0.3f, 0.16f, 0.7f, 0.16f, 0x8FA6A0)
}
private val saddles = Piece(1.5f, 0.5f) {
    box(0f, 0.18f, 1.5f, 0.1f, WOOD)
    for (x in listOf(0.27f, 0.75f, 1.23f)) {
        disc(x, 0.23f, 0.2f, 0x6E3F22)
        dot(x, 0.25f, 0.11f, 0x4A2A16)
        dot(x, 0.06f, 0.05f, 0xB8893A)
    }
}

/** How each thing in the content is drawn. */
private val drawings: Map<String, Piece> = mapOf(
    "furniture.shelves_huge" to shelves(2.2f),
    "furniture.shelves_long" to shelves(2f),
    "furniture.shelves" to shelves(1.7f),
    "furniture.shelves_half" to shelves(1.2f),
    "furniture.shelves_small" to shelves(1.1f),
    "furniture.pill_shelves" to shelves(1.7f, PILLS),
    "furniture.pill_shelves_small" to shelves(1.1f, PILLS),
    "furniture.bookshelf" to books,
    "furniture.crate" to crate,
    "furniture.boxes" to boxes,
    "furniture.barrel" to barrel,
    "furniture.bar_counter" to barCounter,
    "furniture.till" to till,
    "furniture.kitchen_counter" to kitchenCounter,
    "furniture.stove" to stove,
    "furniture.fridge" to fridge,
    "furniture.island" to island,
    "furniture.coffee_corner" to coffee,
    "furniture.vending_machine" to vending,
    "furniture.table" to table,
    "furniture.booth" to booth,
    "furniture.bed" to bed(0x66788A),
    "furniture.ward_bed" to bed(0x8FB0A6, STEEL),
    "furniture.wardrobe" to wardrobe,
    "furniture.nightstand" to nightstand,
    "furniture.sofa" to sofa,
    "furniture.armchair" to armchair,
    "furniture.television" to television,
    "furniture.plant" to plant,
    "furniture.tub" to tub,
    "furniture.sink" to sink,
    "furniture.toilet" to toilet,
    "furniture.desk" to desk,
    "furniture.desk_small" to smallDesk,
    "furniture.cabinet" to cabinet,
    "furniture.drawers" to drawers,
    "furniture.stairs" to stairs,
    "furniture.workbench" to workbench,
    "furniture.workbench_small" to shortBench,
    "furniture.tool_chest" to toolChest,
    "furniture.seats_4" to seats(4),
    "furniture.seats_3" to seats(3),
    "furniture.reception" to reception,
    "furniture.couch" to couch,
    "furniture.trolley" to trolley,
    "furniture.pupils_3" to pupils(3),
    "furniture.pupils_2" to pupils(2),
    "furniture.lockers_4" to lockers(4),
    "furniture.lockers_3" to lockers(3),
    "furniture.bench" to bench,
    "furniture.mats" to mats,
    "furniture.balls" to balls,
    "furniture.cell" to cell,
    "furniture.bunk" to bunk,
    "furniture.pews_4" to pews(4),
    "furniture.pews_3" to pews(3),
    "furniture.pews_2" to pews(2),
    "furniture.altar" to altar,
    "furniture.candles" to candles,
    "furniture.chest" to chest,
    "furniture.cubicles" to cubicles(1.9f),
    "furniture.cubicles_few" to cubicles(1.5f),
    "furniture.long_table" to longTable,
    "furniture.tellers" to tellers,
    "furniture.rope_posts" to ropePosts,
    "furniture.deposit_boxes" to depositBoxes(2f),
    "furniture.deposit_boxes_few" to depositBoxes(1.12f),
    "furniture.money_cart" to moneyCart,
    "furniture.suitcases" to suitcases,
    "furniture.laundry_cart" to laundryCart,
    "furniture.clothes_racks" to clothesRack,
    "furniture.mannequin" to mannequin,
    "furniture.booths" to fittingBooths(2),
    "furniture.booths_few" to fittingBooths(1),
    "furniture.mirror" to mirror,
    "furniture.crane_desk" to craneDesk,
    "furniture.containers" to container(2f, 1.12f),
    "furniture.containers_few" to container(1.5f, 1f),
    "furniture.tractor" to tractor,
    "furniture.hay_bales" to hayBales,
    "furniture.stall" to stall,
    "furniture.trough" to trough,
    "furniture.saddles" to saddles,
)

/** The furniture of this [room]. Measured in squares of the whole plan. */
internal fun furnish(room: PlanRoom): List<Furnished> = room.furniture.map { thing ->
    val piece = drawings.getValue(thing.type.value)
    val area = thing.box.run { Rect(Offset(x.toFloat(), y.toFloat()) / POINTS, Size(width.toFloat(), height.toFloat()) / POINTS) }
    // The same thing in the same place always looks the same.
    if (thing.fallen) return@map fallen(area, thing.back, piece)
    Furnished(area, Parts(Random(thing.box.hashCode())).apply(piece.draw).shapes.map(Place(area, thing.back, piece)::put))
}

/** It lies on its face in front of its place, with all that was in it on the floor. */
private fun fallen(area: Rect, back: Side, piece: Piece): Furnished {
    val across = back == Side.LEFT || back == Side.RIGHT
    val deep = 0.8f
    val lies = when (back) {
        Side.TOP -> Rect(area.left, area.bottom - 0.1f, area.right, area.bottom + deep)
        Side.BOTTOM -> Rect(area.left, area.top - deep, area.right, area.top + 0.1f)
        Side.LEFT -> Rect(area.right - 0.1f, area.top, area.right + deep, area.bottom)
        Side.RIGHT -> Rect(area.left - deep, area.top, area.left + 0.1f, area.bottom)
    }
    val hand = Random(area.hashCode())
    val boards = List(4) { index ->
        val (start, end) = index / 4f + 0.02f to (index + 1) / 4f - 0.01f
        val shift = (hand.nextFloat() - 0.5f) * 0.12f
        val board = if (across) Rect(lies.left + lies.width * start, lies.top + shift, lies.left + lies.width * end, lies.bottom + shift) else Rect(lies.left + shift, lies.top + lies.height * start, lies.right + shift, lies.top + lies.height * end)
        Shape.Block(board, if (index % 2 == 0) WOOD else DARK_WOOD, 0.02f, raised = true)
    }
    val goods = List((piece.width * 6).toInt()) {
        val at = lies.topLeft + Offset(hand.nextFloat() * (lies.width - 0.12f), hand.nextFloat() * (lies.height - 0.12f))
        Shape.Block(Rect(at, Size(0.11f, 0.11f)), GOODS[hand.nextInt(GOODS.size)], 0.02f, raised = false)
    }
    return Furnished(lies, boards + goods)
}

private const val POINTS = POINTS_PER_SQUARE.toFloat()

/** Turns a drawing to the side of its wall, and fits it to the place that the thing takes. */
private class Place(private val area: Rect, private val wall: Side, piece: Piece) {
    private val across = wall == Side.LEFT || wall == Side.RIGHT
    private val along = (if (across) area.height else area.width) / piece.width
    private val deep = (if (across) area.width else area.height) / piece.depth

    private fun point(local: Offset): Offset {
        val (x, y) = local.x * along to local.y * deep
        return when (wall) {
            Side.TOP -> Offset(area.left + x, area.top + y)
            Side.BOTTOM -> Offset(area.left + x, area.bottom - y)
            Side.LEFT -> Offset(area.left + y, area.top + x)
            Side.RIGHT -> Offset(area.right - y, area.top + x)
        }
    }

    private fun turned(local: Rect): Rect {
        val (one, other) = point(local.topLeft) to point(local.bottomRight)
        return Rect(minOf(one.x, other.x), minOf(one.y, other.y), maxOf(one.x, other.x), maxOf(one.y, other.y))
    }

    fun put(shape: Shape): Shape = when (shape) {
        is Shape.Block -> shape.copy(area = turned(shape.area))
        is Shape.Round -> shape.copy(center = point(shape.center), radius = shape.radius * minOf(along, deep))
        is Shape.Line -> shape.copy(from = point(shape.from), to = point(shape.to))
    }
}
