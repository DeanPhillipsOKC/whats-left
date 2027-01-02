package dev.whatsleft.app.raid

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import dev.whatsleft.model.BuildingTypeId

/** What the sky over a front looks like, in the same steps as the map gets dark. */
enum class Daylight(val top: Color, val low: Color, val cloud: Color, val houses: Color, val road: Color, val curb: Color, val smoke: Color) {
    DAY(rgb(0x8C989C), rgb(0xCFC3A2), Color(0x66E6E0D0), rgb(0x77766E), rgb(0x66635B), rgb(0x8A867B), rgb(0x6E6552)),
    EVENING(rgb(0x4B4A58), rgb(0xD08A4E), Color(0x664A3B40), rgb(0x3A343A), rgb(0x38353A), rgb(0x55504E), rgb(0x3E2C1C)),
    NIGHT(rgb(0x33353A), rgb(0x7D684E), Color(0x5E141822), rgb(0x1A1D26), rgb(0x23252C), rgb(0x34353B), rgb(0x241D14)),
    ;

    companion object {
        /** With so many hours of light [left]. The map starts to get dark at the same time. */
        fun of(left: Int) = if (left <= 0) NIGHT else if (left <= LATE) EVENING else DAY

        private const val LATE = 2
    }
}

/**
 * What a building looks like from the street at this hour. A painted picture can take the place of one of these: show it here
 * for its type, and nothing else has to change.
 */
@Composable
internal fun FrontOf(type: BuildingTypeId, dead: Int, light: Daylight, modifier: Modifier) {
    val text = rememberTextMeasurer()
    val letters = LocalDensity.current.fontScale
    val kept = rememberGraphicsLayer()
    Painted(kept, modifier) {
        val hand = Hand(type.value.hashCode())
        sky(hand, moon = if (type.value.length % 2 == 0) 0.84f else 0.16f, light = light)
        // The front has to fit, also in a narrow picture, and a tall one in a low picture.
        val kind = type.value.removePrefix("building.")
        val u = minOf(size.height / 100, size.width / 146, size.height * 0.8f / (TALL[kind] ?: 0f).coerceAtLeast(80f))
        street(Hand(type.value.hashCode() + 1), size.height * 0.8f, u, light)
        Front(this, text, letters, center.x, size.height * 0.8f, u, light).drawRuined(kind)
        crowd(dead, hand, size.height * 0.8f, u)
    }
}

/** How high the picture has to be over the street for those that are taller than a picture is wide. */
private val TALL = mapOf("offices" to 102f, "bank" to 136f, "hotel" to 122f)

/** Painted once, and then shown as one picture for as long as it is there. */
@Composable
private fun Painted(kept: GraphicsLayer, modifier: Modifier, draw: DrawScope.() -> Unit) = Spacer(
    modifier.clipToBounds().drawWithCache {
        kept.compositingStrategy = CompositingStrategy.Offscreen
        kept.record { draw() }
        onDrawBehind { drawLayer(kept) }
    },
)

/** The name of the game stands over this: one street, and somebody with a lamp on it. */
@Composable
internal fun NightScene(modifier: Modifier) {
    val text = rememberTextMeasurer()
    val letters = LocalDensity.current.fontScale
    val kept = rememberGraphicsLayer()
    Painted(kept, modifier) {
        val base = size.height * 0.8f
        val u = size.width / 200
        sky(Hand(4), moon = 0.82f, height = 0.36f)
        for ((kind, at, scale) in listOf(Triple("clinic", 0.12f, 0.75f), Triple("church", 0.5f, 1.05f), Triple("house", 0.93f, 0.85f))) {
            Front(this, text, letters, size.width * at, base, u * scale).drawRuined(kind)
        }
        street(Hand(9), base, u)
        for ((x, scale) in listOf(18f to 0.8f, 40f to 0.7f, 171f to 0.85f, 186f to 0.72f)) walker(x * u, base + 6 * u, u * scale)
        // The dark comes down the walls, and the lamp holds it off for a few steps.
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA0D0F14)), base - 60 * u, base))
        val lamp = Offset(size.width * 0.5f + 8 * u, base + 7 * u)
        drawCircle(Brush.radialGradient(listOf(Color(0xB0FFC65A), Color(0x40FFB040), Color(0x00FFB040)), lamp, 52 * u), 52 * u, lamp)
        survivor(size.width * 0.5f, base + 20 * u, u * 1.25f)
        drawCircle(rgb(0xFFE3A0), 2.2f * u, lamp)
    }
}

private val LINE = rgb(0x15161B)
private val GLASS = rgb(0x1D212A)
private val LIT = rgb(0xF0B451)
private val SHADE = rgb(0x0F1118)

internal fun DrawScope.sky(hand: Hand, moon: Float, height: Float = 0.2f, light: Daylight = Daylight.NIGHT) {
    val (wide, high) = size
    val base = high * 0.8f
    drawRect(Brush.verticalGradient(0f to light.top, 0.72f to light.low, 1f to rgb(0x1E1C1A), startY = 0f, endY = high))
    if (light == Daylight.NIGHT) drawCircle(rgb(0xF3E3BC), minOf(high * 0.075f, wide * 0.06f), Offset(wide * moon, high * height), 0.75f)
    // The sun is low behind the houses, and by day it is behind the clouds.
    if (light == Daylight.EVENING) Offset(wide * moon, base - high * 0.2f).let { sun -> drawCircle(Brush.radialGradient(listOf(Color(0xCCFFC078), Color(0x00FFA050)), sun, wide * 0.5f), wide * 0.5f, sun) }
    val puff = wide * 0.2f
    repeat(9) {
        val at = Offset(hand.share() * wide, hand.share() * high * 0.5f)
        drawCircle(Brush.radialGradient(listOf(light.cloud, light.cloud.copy(alpha = 0f)), at, puff), puff, at)
    }
    for (index in 0 until 14) {
        val tall = (12 + hand.share() * 22) * minOf(high, wide) / 100
        drawRect(light.houses, Offset(index / 13f * wide - wide * 0.04f, base - tall), Size(wide * (0.08f + hand.share() * 0.05f), tall))
    }
    drawRect(light.road, Offset(0f, base), Size(wide, high - base))
    drawRect(light.curb, Offset(0f, base), Size(wide, high * 0.012f))
    // Smoke that never quite went away.
    dirt(Rect(Offset.Zero, Size(wide, base)), light.smoke, if (light == Daylight.DAY) 0.3f else 0.55f, wide * 0.9f)
}

/** Cracks in the road, with what grows in them, and what blew onto it. */
private fun DrawScope.street(hand: Hand, base: Float, u: Float, light: Daylight = Daylight.NIGHT) {
    val road = Rect(0f, base, size.width, size.height)
    dirt(road, if (light == Daylight.DAY) rgb(0x54492F) else rgb(0x3A2F20), 0.7f, 60 * u)
    repeat(3) {
        val at = Offset(hand.share() * size.width, base + (5 + hand.share() * 8) * u)
        crack(hand, at, hand.off(0.25f), 40 * u, rgb(0x0E0D0C), 0.7f * u)
        repeat(3) { weed(hand, at + Offset(it * 9 * u, 0.5f * u), (3 + hand.share() * 3) * u) }
    }
    repeat(7) { paper(hand, hand.pointIn(road), (1.6f + hand.share()) * u) }
}

private fun DrawScope.crowd(dead: Int, hand: Hand, base: Float, u: Float) {
    val places = listOf(-60f, 60f, -84f, 84f, 34f, -36f, 10f)
    for (x in places.take(dead)) walker(center.x + (x + hand.off(5f)) * u, base + 5 * u, u * (0.95f + hand.off(0.1f)))
}

/** One of the dead, all in shadow, with its arms out. */
internal fun DrawScope.walker(x: Float, y: Float, z: Float) {
    drawCircle(SHADE, 2.7f * z, Offset(x + 1.5f * z, y - 20 * z))
    val body = listOf(-3.5f to 16f, 4f to 17f, 9f to 12f, 8.5f to 10.5f, 3.5f to 13f, 4.5f to 0f, 1.8f to 0f, 0.5f to 7f, -2f to 0f, -5f to 0f, -3f to 8f)
    drawPath(Path().apply { body.forEachIndexed { index, (right, up) -> if (index == 0) moveTo(x + right * z, y - up * z) else lineTo(x + right * z, y - up * z) }; close() }, SHADE)
}

/** From behind, with the lamp held out to the right. */
private fun DrawScope.survivor(x: Float, y: Float, z: Float) {
    fun line(fromX: Float, fromY: Float, toX: Float, toY: Float, wide: Float, color: Color) =
        drawLine(color, Offset(x + fromX * z, y - fromY * z), Offset(x + toX * z, y - toY * z), wide * z, StrokeCap.Round)
    line(-1.6f, 9f, -2.2f, 0.6f, 2.6f, rgb(0x2A2C33))
    line(1.6f, 9f, 2.4f, 0.6f, 2.6f, rgb(0x2A2C33))
    line(3f, 16f, 6.2f, 11.5f, 2.4f, rgb(0x3F556E))
    line(-3f, 16f, -4.4f, 9.5f, 2.4f, rgb(0x3F556E))
    drawRoundRect(rgb(0x4A6480), Offset(x - 4 * z, y - 18 * z), Size(8 * z, 10.5f * z), CornerRadius(2.4f * z))
    drawRoundRect(rgb(0x8A6238), Offset(x - 3 * z, y - 17 * z), Size(6 * z, 7.5f * z), CornerRadius(1.6f * z))
    drawCircle(rgb(0x4B3120), 2.7f * z, Offset(x, y - 20.5f * z))
}

/** Measures go from the middle of the front to the right, and up from the street. The picture is 100 high. */
private class Front(val scope: DrawScope, val text: TextMeasurer, val letters: Float, val middle: Float, val base: Float, val u: Float, val light: Daylight = Daylight.NIGHT) {
    private val hand = Hand(middle.toInt())

    /** For what came later, so that the rest stays as it was. */
    private val years = Hand(middle.toInt() + 77)

    private fun at(x: Float, y: Float) = Offset(middle + x * u, base - y * u)

    fun box(x: Float, y: Float, wide: Float, high: Float, fill: Color, edge: Boolean = true) = with(scope) {
        drawRect(fill, at(x, y + high), Size(wide * u, high * u))
        if (edge) drawRect(LINE, at(x, y + high), Size(wide * u, high * u), style = Stroke(0.7f * u))
    }

    fun shape(fill: Color, vararg points: Pair<Float, Float>) = with(scope) {
        val path = Path().apply {
            points.forEachIndexed { index, (x, y) -> at(x, y).let { if (index == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
            close()
        }
        drawPath(path, fill)
        drawPath(path, LINE, style = Stroke(0.7f * u))
    }

    fun bar(fromX: Float, fromY: Float, toX: Float, toY: Float, wide: Float, color: Color) = scope.drawLine(color, at(fromX, fromY), at(toX, toY), wide * u)

    fun round(x: Float, y: Float, radius: Float, fill: Color) = with(scope) {
        drawCircle(fill, radius * u, at(x, y))
        drawCircle(LINE, radius * u, at(x, y), style = Stroke(0.7f * u))
    }

    /** Every window there is, for what runs down from it. */
    private val sills = mutableListOf<Triple<Float, Float, Float>>()

    fun window(x: Float, y: Float, wide: Float, high: Float, lit: Boolean = false, panes: Int = 2) {
        sills += Triple(x, y, wide)
        if (lit) glow(x + wide / 2, y + high / 2, wide * 1.7f)
        box(x, y, wide, high, if (lit) LIT else GLASS)
        for (pane in 1 until panes) bar(x + wide * pane / panes, y, x + wide * pane / panes, y + high, 0.8f, LINE)
        bar(x, y + high / 2, x + wide, y + high / 2, 0.8f, LINE)
        if (lit) return
        // Broken, or nailed up, or only blind from the dust.
        when ((years.share() * 5).toInt()) {
            0, 1 -> shape(rgb(0x07080A), x + 1 to y + 1, x + wide * 0.2f to y + high * 0.75f, x + wide * 0.45f to y + high * 0.55f, x + wide * 0.62f to y + high * 0.94f, x + wide * 0.8f to y + high * 0.4f, x + wide * 0.55f to y + high * 0.12f)
            2, 3 -> for (row in 0..2) plank(x + wide / 2, y + high * (0.2f + row * 0.3f), wide * 1.2f, years.off(7f), 2.3f)
            else -> with(scope) { dirt(Rect(at(x, y + high), Size(wide * u, high * u)), rgb(0x8A8068), 0.5f, 20 * u) }
        }
    }

    fun glow(x: Float, y: Float, radius: Float, color: Color = LIT) = with(scope) {
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = if (light == Daylight.DAY) 0.12f else 0.4f), color.copy(alpha = 0f)), at(x, y), radius * u), radius * u, at(x, y))
    }

    /** An arch on top of a door or a window. */
    fun arch(x: Float, y: Float, wide: Float, high: Float, fill: Color) = with(scope) {
        val top = Rect(at(x, y + high + wide / 2), Size(wide * u, wide * u))
        val path = Path().apply {
            moveTo(at(x, y).x, base - y * u)
            lineTo(at(x, y).x, base - (y + high) * u)
            arcTo(top, 180f, 180f, false)
            lineTo(at(x + wide, y).x, base - y * u)
            close()
        }
        drawPath(path, fill)
        drawPath(path, LINE, style = Stroke(0.7f * u))
    }

    fun bricks(x: Float, y: Float, wide: Float, high: Float) = repeat(60) {
        box(x + hand.share() * (wide - 6), y + hand.share() * (high - 2), 6f, 2f, Color(0xFF141212).copy(alpha = hand.share() * 0.18f), edge = false)
    }

    fun boards(x: Float, y: Float, wide: Float, high: Float, step: Float = 4f) {
        var up = y + step
        while (up < y + high) {
            bar(x, up, x + wide, up, 0.5f, Color(0x38140F0F))
            up += step
        }
    }

    /** A plank nailed over something. */
    fun plank(x: Float, y: Float, wide: Float, tilt: Float, high: Float = 3.6f) = scope.rotate(tilt, at(x, y)) { box(x - wide / 2, y - high / 2, wide, high, rgb(0x7D6140)) }

    fun cross(x: Float, y: Float, half: Float, thick: Float, color: Color) {
        box(x - thick / 2, y - half, thick, 2 * half, color, edge = false)
        box(x - half, y - thick / 2, 2 * half, thick, color, edge = false)
    }

    fun sign(words: String, x: Float, y: Float, wide: Float, high: Float, back: Color, ink: Color = rgb(0xF1EBDD), size: Float = high * 0.74f) = with(scope) {
        box(x - wide / 2, y, wide, high, back)
        val drawn = text.measure(words, TextStyle(ink, (size * u / letters).toSp(), FontWeight.Bold, fontFamily = Newsreader))
        val corner = at(x, y + high / 2) - Offset(drawn.size.width / 2f, drawn.size.height / 2f)
        drawText(drawn, topLeft = corner)
    }

    /** Everything is put on the building itself and nothing beside it. */
    fun drawRuined(kind: String) = with(scope) {
        drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint())
        draw(kind)
        ruin(kind)
        drawContext.canvas.restore()
        when (kind) {
            "house" -> growing(-44f, 24f, 9f)
            "church" -> growing(-58f, 52f, 9f)
            "school" -> growing(70f, 30f, 8f)
            else -> {}
        }
        for (x in listOf(-58f, -36f, 30f, 62f)) repeat(2) { weed(years, at(x + years.off(8f), -1f), (4 + years.share() * 4) * u) }
    }

    /** Ivy from the ground up to [high], with [wide] of it at the bottom. */
    private fun growing(x: Float, high: Float, wide: Float) = scope.ivy(years, at(x, 0f), at(x + 3, high), wide * u, 1.9f * u, 110)

    /** From left to right, and how high the wall is. */
    private fun ruin(kind: String) = with(scope) {
        val (left, right, top) = when (kind) {
            "house" -> Triple(-38f, 50f, 34f)
            "police_station" -> Triple(-62f, 62f, 40f)
            "church" -> Triple(-56f, 60f, 32f)
            "school" -> Triple(-74f, 74f, 44f)
            "pharmacy" -> Triple(-52f, 52f, 62f)
            "hardware_store" -> Triple(-60f, 60f, 36f)
            "diner" -> Triple(-66f, 46f, 29f)
            "offices" -> Triple(-44f, 44f, 88f)
            "bank" -> Triple(-46f, 46f, 124f)
            "hotel" -> Triple(-52f, 52f, 111f)
            "department_store" -> Triple(-72f, 72f, 56f)
            "freight_hall" -> Triple(-72f, 72f, 38f)
            "barn" -> Triple(-40f, 40f, 34f)
            else -> Triple(-56f, 56f, 54f)
        }
        val wall = Rect(at(left, top), at(right, 0f))
        val all = Rect(at(-100f, maxOf(92f, top + 12)), at(100f, 0f))
        val (dirt, thick) = Ruin.of(kind).run { dirt to thick }
        val on = BlendMode.SrcAtop
        drawRect(dirt, all.topLeft, all.size, 0.1f, blendMode = on)
        dirt(all, dirt, thick + 0.05f, 70 * u, on)
        dirt(all, MUD, 0.3f, 22 * u, on)
        fun streak(x: Float, y: Float, long: Float, wide: Float, color: Color, alpha: Float) =
            drawRect(Brush.verticalGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)), at(x, y).y, at(x, y - long).y), at(x, y), Size(wide * u, long * u), blendMode = on)
        for ((x, y, wide) in sills) repeat(5) { streak(x + years.share() * wide, y - 0.6f, 3 + years.share() * 7, 0.5f + years.share() * 0.9f, MUD, 0.75f) }
        repeat(((right - left) / 13).toInt()) { streak(left + years.share() * (right - left), top, 8 + years.share() * top * 0.6f, 0.9f + years.share() * 2f, if (kind == "church" || kind == "house") MUD else RUST, 0.62f) }
        // Plaster came off, and the bricks show.
        if (kind != "hardware_store" && kind != "diner" && kind != "house" && kind !in listOf("offices", "freight_hall", "barn")) repeat(9) {
            val (x, y) = left + 4 + years.share() * (right - left - 16) to 3 + years.share() * (top - 14)
            val edge = listOf(0f to 2f, 3f to 7f, 8f to 7.5f, 11f to 4f, 9f to 0f, 4f to 0.5f).map { (dx, dy) -> at(x + dx + years.off(1f), y + dy + years.off(0.8f)) }
            val path = Path().apply { edge.forEachIndexed { index, to -> if (index == 0) moveTo(to.x, to.y) else lineTo(to.x, to.y) }; close() }
            val inTheWay = kind == "pharmacy" && y < 42 || x + 11 > -23 && x < 23 && kind != "pharmacy"
            if (inTheWay || sills.any { (from, low, wide) -> x + 11 > from && x < from + wide && y + 8 > low && y < low + 15 }) return@repeat
            drawPath(path, rgb(0x5F3325), blendMode = on)
            clipPath(path) {
                for (row in 0..4) {
                    drawLine(MUD, at(x - 2, y + row * 1.8f), at(x + 13, y + row * 1.8f), 0.35f * u, blendMode = on)
                    for (column in 0..4) (x + (column + row % 2 * 0.5f) * 3f).let { drawLine(MUD, at(it, y + row * 1.8f), at(it, y + (row + 1) * 1.8f), 0.35f * u, blendMode = on) }
                }
            }
            drawPath(path, MUD, 0.8f, Stroke(0.5f * u), blendMode = on)
        }
        repeat(3) { crack(years, at(left + years.share() * (right - left), top * (0.5f + years.share() * 0.5f)), 1.6f + years.off(0.5f), top * 0.5f * u, rgb(0x0E0D0C), 0.55f * u, blend = on) }
        when (kind) {
            "police_station" -> for (x in listOf(-48f, 44f)) pool(at(x, 30f), 15 * u, Color.Black, 0.75f)
            "diner" -> repeat(6) { streak(left + years.share() * (right - left), 9f, 9f, 3f, rgb(0x1D130A), 0.7f) }
            "pharmacy" -> repeat(5) { streak(left + years.share() * (right - left), 62f, 40f, 3f, rgb(0x33462F), 0.6f) }
            "school" -> painted("NO ONE LEFT", -44f, 22.5f, 7.5f, -2f)
            "clinic" -> painted("FULL", 38f, 25.5f, 10f, -5f)
            "bank" -> painted("TAKE IT", 0f, 31f, 7f, 3f)
            "department_store" -> painted("STAY OUT", 36f, 26f, 8f, -4f)
            else -> {}
        }
        // Darker where the rain splashes up.
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x9912100C)), at(0f, 14f).y, base), at(-100f, 14f), Size(200 * u, 14 * u), blendMode = on)
    }

    /** Somebody wrote it in a hurry, and it ran down. */
    private fun painted(words: String, x: Float, y: Float, size: Float, tilt: Float) = with(scope) {
        val red = rgb(0x8E2A1E)
        val drawn = text.measure(words, TextStyle(red, (size * u / letters).toSp(), FontWeight.Bold, fontFamily = Newsreader))
        val corner = at(x, y) - Offset(drawn.size.width / 2f, drawn.size.height / 2f)
        rotate(tilt, at(x, y)) {
            drawText(drawn, topLeft = corner, alpha = 0.9f)
            repeat(words.length / 2 + 1) { (corner.x + years.share() * drawn.size.width).let { drop -> drawLine(red, Offset(drop, at(x, y).y + size * 0.2f * u), Offset(drop, at(x, y).y + size * (0.4f + years.share() * 0.4f) * u), 0.5f * u, alpha = 0.8f) } }
        }
    }

    fun draw(kind: String) = when (kind) {
        "house" -> house()
        "police_station" -> police()
        "church" -> church()
        "school" -> school()
        "pharmacy" -> pharmacy()
        "hardware_store" -> hardware()
        "diner" -> diner()
        "offices" -> offices()
        "bank" -> bank()
        "hotel" -> hotel()
        "department_store" -> departmentStore()
        "freight_hall" -> freightHall()
        "barn" -> barn()
        else -> clinic()
    }

    private fun house() {
        box(-38f, 0f, 64f, 36f, rgb(0xA39C8A))
        boards(-38f, 0f, 64f, 36f)
        box(12f, 46f, 7f, 17f, rgb(0x6B4A42))
        shape(rgb(0x3B3740), -46f to 35f, -8f to 62f, 34f to 35f)
        box(26f, 0f, 24f, 24f, rgb(0x8C8676))
        shape(rgb(0x332F38), 24f to 24f, 38f to 34f, 54f to 24f)
        box(-12f, 0f, 12f, 22f, rgb(0x4B3529))
        window(-31f, 12f, 12f, 13f, lit = true)
        window(6f, 12f, 12f, 13f)
        box(30f, 3f, 16f, 16f, rgb(0x6D685C))
        plank(12f, 18f, 18f, -10f)
        for (x in -90..90 step 5) if (hand.share() > 0.15f && x !in -12..2) bar(x.toFloat(), -4f, x + hand.off(1f), 7f, 1f, rgb(0xC9C2AE))
    }

    private fun police() {
        box(-62f, 0f, 124f, 40f, rgb(0x77716A))
        bricks(-62f, 0f, 124f, 40f)
        box(-66f, 40f, 132f, 5f, rgb(0x55504C))
        box(-16f, 0f, 32f, 48f, rgb(0x8B847A))
        box(-20f, 48f, 40f, 5f, rgb(0x55504C))
        box(-9f, 0f, 18f, 24f, rgb(0x23262E))
        bar(0f, 0f, 0f, 24f, 0.9f, LINE)
        sign("POLICE", 0f, 29f, 28f, 8f, rgb(0x2F4A6B))
        for (x in listOf(-54f, -38f, 22f, 38f)) {
            if (x == 22f) glow(28f, 21f, 20f, rgb(0xE08C3A))
            box(x, 14f, 12f, 14f, if (x == 22f) rgb(0xE08C3A) else GLASS)
            for (bar in 1..3) bar(x + bar * 3, 14f, x + bar * 3, 28f, 0.7f, rgb(0x0E0F13))
        }
        box(44f, 0f, 30f, 9f, rgb(0x2B3140))
        box(50f, 9f, 16f, 6f, rgb(0x3E4A60))
        box(55f, 15f, 3f, 2f, rgb(0xB4311F), edge = false)
        box(58.5f, 15f, 3f, 2f, rgb(0x3E6FB0), edge = false)
        for (x in listOf(49f, 68f)) round(x, 0f, 3.4f, rgb(0x0E0F13))
    }

    private fun church() {
        // The side of the nave, then the front, then the tower.
        box(14f, 0f, 46f, 30f, rgb(0x857E74))
        shape(rgb(0x37343C), 10f to 30f, 14f to 50f, 56f to 50f, 64f to 30f)
        for (x in listOf(30f, 44f)) arch(x, 9f, 7f, 10f, GLASS)
        shape(rgb(0x9A9387), -34f to 0f, -34f to 34f, -9f to 58f, 16f to 34f, 16f to 0f)
        bricks(-32f, 0f, 46f, 32f)
        glow(-9f, 38f, 18f)
        round(-9f, 38f, 6.5f, LIT)
        cross(-9f, 38f, 6.5f, 0.9f, LINE)
        arch(-17f, 0f, 16f, 15f, rgb(0x4B3529))
        bar(-9f, 0f, -9f, 23f, 0.9f, LINE)
        for (x in listOf(-29f, 5f)) arch(x, 10f, 6f, 10f, GLASS)
        box(-56f, 0f, 22f, 58f, rgb(0x8C857A))
        bricks(-56f, 0f, 22f, 58f)
        arch(-50f, 40f, 10f, 7f, SHADE)
        shape(rgb(0x6E5A34), -48f to 41f, -47f to 46f, -45f to 48f, -43f to 46f, -42f to 41f)
        shape(rgb(0x37343C), -59f to 58f, -45f to 82f, -31f to 58f)
        cross(-45f, 87f, 5f, 1.5f, rgb(0xC9C2AE))
        for (x in listOf(-78f, -70f, 72f, 82f)) arch(x, -3f, 5f, 5f, rgb(0x6D6A66))
    }

    private fun school() {
        box(-74f, 0f, 148f, 44f, rgb(0x7D4F43))
        bricks(-74f, 0f, 148f, 44f)
        box(-77f, 44f, 154f, 4f, rgb(0xA79E8C))
        for (row in 0..1) for (column in 0..7) {
            val x = -69f + column * 12 + if (column > 3) 44 else 0
            window(x, 7f + row * 19, 8.5f, 12f, lit = row == 1 && column == 6)
        }
        shape(rgb(0x8C5A4C), -21f to 0f, -21f to 52f, 0f to 66f, 21f to 52f, 21f to 0f)
        round(0f, 53f, 5f, rgb(0xEDE5D2))
        bar(0f, 53f, 0f, 56.5f, 0.8f, LINE)
        bar(0f, 53f, 2.6f, 52f, 0.8f, LINE)
        sign("SCHOOL", 0f, 32f, 36f, 9f, rgb(0xA79E8C), rgb(0x2A2622))
        box(-11f, 0f, 22f, 24f, rgb(0x2C3A33))
        bar(0f, 0f, 0f, 24f, 0.9f, LINE)
        for (x in listOf(-9f, 2.5f)) box(x, 11f, 6.5f, 9f, GLASS)
        bar(86f, 0f, 86f, 74f, 1.2f, rgb(0xA8A59C))
        shape(rgb(0x6B3B36), 86f to 73f, 99f to 69f, 96f to 66f, 100f to 61f, 86f to 63f)
    }

    private fun pharmacy() {
        box(-52f, 0f, 104f, 62f, rgb(0x6C6470))
        bricks(-52f, 36f, 104f, 26f)
        box(-55f, 62f, 110f, 4f, rgb(0x4A4650))
        for (x in listOf(-42f, -20f, 8f, 30f)) window(x, 45f, 12f, 12f, lit = x == 30f)
        sign("PHARMACY", 0f, 31f, 98f, 10f, rgb(0x2F5A48))
        box(-47f, 4f, 38f, 24f, rgb(0x2B3A44))
        box(-47f, 4f, 38f, 24f, Color(0x2EBFE8D0), edge = false)
        for (shelf in listOf(11f, 19f)) {
            bar(-46f, shelf, -10f, shelf, 0.8f, LINE)
            for (x in -44..-14 step 5) box(x.toFloat(), shelf, 2.6f, 2.5f + hand.share() * 2.5f, listOf(rgb(0xC9C2AE), rgb(0x9C5B4C), rgb(0x6F93A8))[(x + 44) / 5 % 3], edge = false)
        }
        box(-4f, 0f, 14f, 27f, rgb(0x23322C))
        box(-1.5f, 9f, 9f, 15f, GLASS)
        // Half of the shutter came down.
        box(15f, 4f, 32f, 24f, GLASS)
        box(15f, 13f, 32f, 15f, rgb(0x8A8780))
        boards(15f, 13f, 32f, 15f, 2.5f)
        shape(rgb(0xB9B29F), -50f to 31f, -53f to 26f, 53f to 26f, 50f to 31f)
        glow(64f, 48f, 24f, rgb(0x5BE08E))
        box(52f, 47f, 8f, 1.6f, LINE, edge = false)
        cross(64f, 48f, 8f, 5.4f, rgb(0x5BE08E))
    }

    private fun hardware() {
        box(-60f, 0f, 120f, 36f, rgb(0x7F6A4E))
        for (x in -56..56 step 5) bar(x.toFloat(), 0f, x.toFloat(), 36f, 0.5f, Color(0x44140F0F))
        shape(rgb(0x8C7556), -50f to 36f, -50f to 54f, -34f to 54f, -34f to 62f, 34f to 62f, 34f to 54f, 50f to 54f, 50f to 36f)
        sign("HARDWARE", 0f, 43f, 76f, 12f, rgb(0x33302B), rgb(0xE9C27A))
        shape(rgb(0x45403A), -64f to 36f, -60f to 41f, 60f to 41f, 64f to 36f)
        box(-54f, 0f, 34f, 28f, rgb(0x6A6D70))
        boards(-54f, 0f, 34f, 28f, 3.5f)
        box(-12f, 0f, 15f, 27f, rgb(0x5A2F26))
        window(-9f, 13f, 9f, 10f)
        window(11f, 9f, 40f, 18f, lit = true, panes = 4)
        plank(24f, 18f, 30f, 8f)
        plank(39f, 17f, 26f, -12f)
        // A ladder and some timber against the wall.
        for (x in listOf(60f, 67f)) bar(x, 0f, x + 5, 44f, 1.2f, rgb(0xB99258))
        for (step in 1..7) bar(60 + step * 0.6f, step * 5.5f, 67 + step * 0.6f, step * 5.5f, 1f, rgb(0xB99258))
        for (index in 0..3) bar(-82f + index * 4, 0f, -66f + index * 2, 40f, 2f, listOf(rgb(0x9A7446), rgb(0x7F5E38))[index % 2])
    }

    private fun diner() {
        box(-66f, 0f, 112f, 34f, rgb(0x9DA3A6))
        box(-66f, 0f, 112f, 9f, rgb(0x8E3A32))
        box(-66f, 29f, 112f, 5f, rgb(0x8E3A32))
        shape(rgb(0x4B4F55), -70f to 34f, -64f to 41f, 44f to 41f, 50f to 34f)
        for (index in 0..5) {
            val x = -61f + index * 18
            if (index == 3) continue
            window(x, 11f, 15f, 16f, lit = index in 1..2)
            // Somebody still sits at the counter.
            if (index == 2) {
                round(x + 8, 18f, 2.4f, SHADE)
                box(x + 4.5f, 11f, 7f, 5f, SHADE, edge = false)
            }
        }
        box(-7f, 0f, 15f, 28f, rgb(0x5E6468))
        box(-4f, 4f, 9f, 20f, GLASS)
        for (x in listOf(50f, 55f)) bar(x, 0f, x, 52f, 1.6f, rgb(0x55585E))
        glow(48f, 62f, 34f, rgb(0xFF7A5C))
        sign("DINER", 48f, 52f, 40f, 15f, rgb(0x5B2230), rgb(0xFFB59C))
        shape(rgb(0xF0B451), 28f to 67f, 58f to 75f, 55f to 70f, 68f to 67f)
    }

    private fun clinic() {
        box(-56f, 0f, 112f, 54f, rgb(0xA9ABA6))
        boards(-56f, 0f, 112f, 54f, 9f)
        box(-59f, 54f, 118f, 4f, rgb(0x6A6F74))
        for (row in 0..1) for (x in listOf(-50f, -34f, 23f, 39f)) window(x, 8f + row * 22, 12f, 13f, lit = row == 1 && x == -34f)
        box(-17f, 0f, 34f, 62f, rgb(0xC4C5BE))
        box(-7f, 45f, 14f, 14f, rgb(0xF1EBDD))
        cross(0f, 52f, 5f, 3.4f, rgb(0xB4311F))
        sign("CLINIC", 0f, 32f, 31f, 9f, rgb(0x3D6B72))
        box(-12f, 0f, 24f, 24f, rgb(0x2A3338))
        bar(0f, 0f, 0f, 24f, 0.9f, LINE)
        shape(rgb(0x6A6F74), -22f to 26f, -19f to 30f, 19f to 30f, 22f to 26f)
        // An ambulance that never left.
        box(54f, 3f, 27f, 18f, rgb(0xD8D5CB))
        shape(rgb(0xD8D5CB), 81f to 3f, 81f to 16f, 87f to 14f, 92f to 9f, 92f to 3f)
        box(54f, 9f, 27f, 2.4f, rgb(0xB4311F), edge = false)
        cross(63f, 16f, 3f, 2f, rgb(0xB4311F))
        for (x in listOf(61f, 84f)) round(x, 2f, 3.6f, rgb(0x0E0F13))
    }

    /** Glass from the street up to the roof, and much of it is gone. */
    private fun offices() {
        box(-44f, 0f, 88f, 90f, rgb(0x4E565E))
        for (row in 0..5) for (column in 0..6) {
            val (x, y) = -41f + column * 12 to 19f + row * 11.5f
            val dark = hand.share()
            if (row == 4 && column == 5) glow(x + 5, y + 4, 16f)
            box(x, y, 10.5f, 9.5f, if (row == 4 && column == 5) LIT else if (dark < 0.3f) rgb(0x07080A) else if (dark < 0.65f) rgb(0x2B3A44) else rgb(0x3C4F5A))
            if (dark >= 0.65f) bar(x + 1.5f, y + 2f, x + 6f, y + 8.5f, 0.8f, Color(0x40C4D6DC))
        }
        box(-44f, 0f, 88f, 16f, rgb(0x31363C))
        box(-16f, 0f, 32f, 14f, rgb(0x1D2A30))
        for (x in listOf(-8f, 0f, 8f)) bar(x, 0f, x, 14f, 0.8f, LINE)
        sign("OFFICES", 0f, 14.5f, 34f, 6f, rgb(0x23262E))
        box(-30f, 90f, 18f, 4f, rgb(0x3A4046))
        bar(24f, 90f, 24f, 99f, 0.9f, LINE)
    }

    private fun bank() {
        // Nine floors, as on the map, and the door of a temple in front of them.
        box(-46f, 0f, 92f, 124f, rgb(0x7C8588))
        box(-49f, 122f, 98f, 4.5f, rgb(0x6A7073))
        box(-30f, 126.5f, 18f, 5f, rgb(0x5A5F62))
        for (row in 0..7) for (column in 0..5) window(-41.5f + column * 14.8f, 49f + row * 9.1f, 8.5f, 6.4f, lit = row == 5 && column == 4)
        box(-56f, 0f, 112f, 44f, rgb(0x918A7C))
        box(-60f, 0f, 120f, 5f, rgb(0x6E685E))
        box(-36f, 5f, 72f, 32f, rgb(0x4A463F))
        box(-10f, 5f, 20f, 25f, rgb(0x3E4A44))
        bar(0f, 5f, 0f, 30f, 0.9f, LINE)
        round(-3.5f, 17f, 1.2f, rgb(0xB8893A))
        for (x in listOf(-34f, -20f, 13f, 27f)) {
            box(x, 7f, 7f, 29f, rgb(0xB5AD9C))
            for (groove in 1..2) bar(x + groove * 2.3f, 8f, x + groove * 2.3f, 35f, 0.5f, Color(0x50140F0F))
            box(x - 1.5f, 5f, 10f, 2.5f, rgb(0xA39B8A))
            box(x - 1.5f, 35f, 10f, 2.5f, rgb(0xA39B8A))
        }
        box(-42f, 37f, 84f, 9f, rgb(0xA39B8A))
        sign("FIRST BANK", 0f, 38f, 56f, 7f, rgb(0xA39B8A), rgb(0x2A2622))
        shape(rgb(0x989080), -45f to 46f, 0f to 63f, 45f to 46f)
        round(0f, 52f, 4.5f, rgb(0xB8893A))
        // No windows that anybody could climb through.
        for (x in listOf(-51f, 42f)) for (slit in 0..1) box(x + slit * 5f, 18f, 2.4f, 13f, GLASS)
    }

    private fun hotel() {
        box(-52f, 0f, 104f, 113f, rgb(0x74453A))
        bricks(-52f, 20f, 104f, 92f)
        box(-56f, 111f, 112f, 5f, rgb(0xA79E8C))
        for (row in 0..6) for (column in 0..5) {
            val x = -47f + column * 16.5f + if (column > 2) 3f else 0f
            window(x, 25f + row * 12.2f, 9f, 8.4f, lit = row == 4 && column == 1)
            box(x - 1, 23.6f + row * 12.2f, 11f, 1.4f, rgb(0xA79E8C), edge = false)
        }
        box(-52f, 0f, 104f, 20f, rgb(0x8C8272))
        for (x in listOf(-45f, 26f)) window(x, 4f, 19f, 12f, panes = 3)
        arch(-9f, 0f, 18f, 10f, rgb(0x3A2420))
        shape(rgb(0x7C2F2A), -18f to 21f, -23f to 15f, 23f to 15f, 18f to 21f)
        // The letters hang down the corner, and one of them has gone out.
        glow(61f, 52f, 26f, rgb(0xFF7A5C))
        box(55f, 27f, 12f, 52f, rgb(0x2A1A1E))
        "HOTEL".forEachIndexed { index, letter -> sign(letter.toString(), 61f, 68.5f - index * 10f, 10f, 9f, rgb(0x2A1A1E), if (index == 3) rgb(0x5A3A36) else rgb(0xFFB59C)) }
    }

    private fun departmentStore() {
        box(-72f, 0f, 144f, 58f, rgb(0x8A7E70))
        for (x in listOf(-72f, -38f, 31f, 65f)) box(x, 0f, 7f, 62f, rgb(0x9C9080))
        for (row in 0..1) for (x in listOf(-62f, -50f, 41f, 53f)) window(x, 29f + row * 14, 9f, 10f, lit = row == 1 && x == 41f)
        box(-31f, 27f, 62f, 31f, rgb(0x746A5E))
        sign("HALE’S", 0f, 35f, 52f, 17f, rgb(0x3A2F38), rgb(0xE9C27A))
        shape(rgb(0x9C9080), -34f to 58f, 0f to 70f, 34f to 58f)
        // Whoever stands in the windows has stood there all along.
        for ((x, wide) in listOf(-63f to 48f, 15f to 48f)) {
            box(x, 3f, wide, 20f, rgb(0x202A30))
            for (index in 0..3) {
                val at = x + 7 + index * 11.5f
                round(at, 17.5f, 1.7f, rgb(0xB8AC98))
                shape(listOf(rgb(0x7C4038), rgb(0x3E5C76), rgb(0x8A7A4A), rgb(0x5E4A66))[index], at - 3f to 4f, at - 2.4f to 15f, at + 2.4f to 15f, at + 3f to 4f)
            }
            shape(rgb(0x7C2F2A), x - 2 to 23f, x + 1 to 27f, x + wide - 1 to 27f, x + wide + 2 to 23f)
        }
        box(-12f, 0f, 24f, 22f, rgb(0x2A2420))
        for (x in listOf(-6f, 0f, 6f)) bar(x, 0f, x, 22f, 0.8f, LINE)
    }

    private fun freightHall() {
        box(-72f, 0f, 144f, 38f, rgb(0x6B5A4A))
        for (x in -70..70 step 4) bar(x.toFloat(), 6f, x.toFloat(), 38f, 0.5f, Color(0x44140F0F))
        for (index in 0..3) shape(rgb(0x45403A), -74f + index * 37 to 38f, -74f + index * 37 to 55f, -37f + index * 37 to 38f)
        for (index in 0..3) shape(GLASS, -72.6f + index * 37 to 41f, -72.6f + index * 37 to 52f, -71f + index * 37 to 51f, -71f + index * 37 to 41f)
        box(-76f, 0f, 152f, 6f, rgb(0x55524C))
        for ((x, open) in listOf(-64f to 0f, -20f to 9f, 24f to 0f)) {
            box(x, 6f, 38f, 25f, rgb(0x0C0D10))
            if (open == 0f) {
                box(x, 6f, 38f, 25f, rgb(0x6A6D70))
                boards(x, 6f, 38f, 25f, 3f)
            } else {
                box(x, 6f + open, 38f, 25f - open, rgb(0x6A6D70))
                boards(x, 6f + open, 38f, 25f - open, 3f)
            }
        }
        sign("FREIGHT", 0f, 31.5f, 46f, 7f, rgb(0x33302B), rgb(0xE9C27A))
        // The arm of the crane looks out over the roof.
        bar(38f, 44f, 88f, 84f, 2f, rgb(0xB8893A))
        bar(44f, 42f, 90f, 80f, 1f, rgb(0x8A6A2A))
        bar(87f, 83f, 87f, 52f, 0.7f, LINE)
        box(80f, 42f, 14f, 10f, rgb(0x8C4A32))
        // A rail and the last car on it.
        bar(-100f, 1f, 100f, 1f, 1f, rgb(0x8A8780))
    }

    private fun barn() {
        val red = rgb(0x7A2F26)
        shape(red, -40f to 0f, -40f to 34f, -28f to 54f, 0f to 66f, 28f to 54f, 40f to 34f, 40f to 0f)
        for (x in -36..36 step 4) bar(x.toFloat(), 0f, x.toFloat(), 34f, 0.5f, Color(0x50140F0F))
        for ((from, to) in listOf((-43f to 32f) to (-28.5f to 54.8f), (-28.5f to 54.8f) to (0f to 67f), (0f to 67f) to (28.5f to 54.8f), (28.5f to 54.8f) to (43f to 32f))) bar(from.first, from.second, to.first, to.second, 3f, rgb(0x39353A))
        val white = rgb(0xC9C2AE)
        for (x in listOf(-19f, 0f)) {
            box(x, 0f, 19f, 28f, rgb(0x66261F))
            for ((one, other) in listOf((x to 0f) to (x + 19 to 28f), (x to 28f) to (x + 19 to 0f), (x to 28f) to (x + 19 to 28f), (x to 0f) to (x to 28f), (x + 19 to 0f) to (x + 19 to 28f))) bar(one.first, one.second, other.first, other.second, 1.3f, white)
        }
        // The way out for whoever is brave enough.
        glow(0f, 46f, 20f)
        box(-7f, 39f, 14f, 14f, rgb(0x120E0A))
        box(-6f, 39f, 12f, 5f, rgb(0xC9A94E))
        bar(0f, 60f, 0f, 53f, 0.8f, LINE)
        for ((x, wide) in listOf(-7f to 14f)) box(x - 1, 53f, wide + 2, 1.6f, white, edge = false)
        // A silo, and a fence that holds nothing in.
        box(50f, 0f, 20f, 56f, rgb(0x8A8780))
        boards(50f, 0f, 20f, 56f, 6f)
        arch(50f, 50f, 20f, 6f, rgb(0x6A6D70))
        for (x in -90..-46 step 11) bar(x.toFloat(), -2f, x + hand.off(1.5f), 11f, 1.6f, rgb(0x8A7A5E))
        for (y in listOf(4f, 8.5f)) bar(-92f, y, -44f, y + hand.off(1f), 1.2f, rgb(0x8A7A5E))
    }
}
