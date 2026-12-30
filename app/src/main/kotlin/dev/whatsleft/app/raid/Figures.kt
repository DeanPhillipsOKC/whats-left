package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import dev.whatsleft.model.EnemyKind
import kotlin.math.PI
import kotlin.math.sin

/** People seen from above, facing right before they are turned. The numbers are in units of a fourteenth of their radius. */
private const val UNITS = 14f

private val EDGE = rgb(0x17181D)
private val SKIN = rgb(0xD9A982)
private val COAT = rgb(0x4A6480)
private val SLEEVE = rgb(0x3F556E)
private val HAIR = rgb(0x4B3120)
private val BLOODY = rgb(0x8E1F12)

/** Torn clothes, a different color for each of the dead in a row. */
private val RAGS = listOf(0x8A4A40, 0x76805F, 0x8B6A86, 0x6F8294).map(::rgb)

/** What shows of the armor that somebody wears. */
enum class Outfit { COAT, JACKET, VEST, BOARDS }

/** In a coat, with a backpack, and the lamp in the right hand. */
internal fun DrawScope.survivorFigure(pose: Pose, outfit: Outfit = Outfit.COAT) = figure(pose) {
    val sleeve = if (outfit == Outfit.JACKET) rgb(0x54341F) else SLEEVE
    // Both hands are in it, one after the other.
    val digs = if (pose.dig > 0f) sin(pose.dig * 22) else 0f
    val bent = if (pose.dig > 0f) 5f else 0f
    arm(-11f, 8f, -15f, 13 + bent + digs * 6, -8 + digs * 2, sleeve, SKIN)
    arm(11f, 8f, 14f, 14 + pose.reach + bent * 0.4f - digs * 4, 9f, sleeve, SKIN)
    oval(-9f, 0f, 7.5f, 9.5f, rgb(0x8A6238))
    for (y in listOf(-3f, 3f)) drawLine(EDGE, Offset(-13f, y), Offset(-5f, y), 1.8f)
    oval(0f, 0f, 8.5f, 14.5f, if (outfit == Outfit.JACKET) rgb(0x6E4528) else COAT)
    when (outfit) {
        Outfit.COAT -> {}
        // A collar and two seams.
        Outfit.JACKET -> for (y in listOf(-10f, 10f)) drawLine(rgb(0xA0704A), Offset(-3f, y), Offset(5f, y * 0.9f), 1.8f, StrokeCap.Round)
        Outfit.VEST -> {
            plate(Rect(-6.5f, -10f, 7f, 10f), rgb(0x23272F))
            drawRect(Color.White, Offset(-4.6f, -8f), Size(2.6f, 16f))
        }
        Outfit.BOARDS -> for (y in listOf(-12.5f, -7f, 2.4f, 8f)) plate(Rect(-7.5f, y, 8f, y + 4.8f), rgb(0xC49A66))
    }
    oval(1.5f, 0f, 7.5f, 7.5f, HAIR)
    drawCircle(rgb(0x64452E), 3.5f, Offset(-0.5f, -2f))
    val lamp = Offset(17 + pose.reach + bent * 0.4f - digs * 4, 8f)
    drawCircle(Brush.radialGradient(listOf(Color(0xCCFFC65A), Color(0x00FFC65A)), lamp, 13f), 13f, lamp)
    drawCircle(rgb(0xFFE3A0), 4f, lamp)
    drawCircle(EDGE, 4f, lamp, style = Stroke(1.5f))
}

/** Every kind has a shape of its own, because in the dark there is little color. The [number] picks its clothes. One that [lies] sleeps, or was knocked down. */
internal fun DrawScope.deadFigure(pose: Pose, kind: EnemyKind, number: Int, lies: Boolean = false) = figure(pose) {
    val rags = RAGS[number % RAGS.size]
    val side = if (number % 2 == 0) 1f else -1f
    val out = pose.reach
    when {
        lies -> curledUp(rags)
        // Lean, bent forward, with long steps.
        kind == EnemyKind.RUNNER -> {
            leg(-5f, 5f * side, -21f, 6f * side)
            leg(-3f, -4f * side, -11f, -10f * side)
            arm(-7f, 13f, -9f, 23 + out, -4f, rags, ROT, 5f)
            arm(7f, 13f, 9f, 20 + out, 5f, rags, ROT, 5f)
            oval(0f, 0f, 10f, 8.5f, rags)
            blood(-3f, 3f)
            head(9f, 0f, 6f)
        }
        // The blanket it slept under still hangs on it.
        kind == EnemyKind.SLEEPER -> {
            val blanket = Path().apply {
                moveTo(2f, -13f); lineTo(-13f, -17f); lineTo(-20f, -8f); lineTo(-16f, 0f); lineTo(-21f, 9f); lineTo(-12f, 17f); lineTo(2f, 13f); close()
            }
            drawPath(blanket, rgb(0xB9B4A2))
            drawPath(blanket, EDGE, style = Stroke(1.8f))
            for (y in listOf(-8f, 1f, 9f)) drawLine(rgb(0x8D8876), Offset(-15f, y), Offset(-3f, y * 0.8f), 1.6f)
            arm(-9f, 9f, -11f, 15 + out, -4f, PALE, PALE)
            arm(9f, 7f, 14f, 12 + out, 10f, PALE, PALE)
            oval(0f, 0f, 6.5f, 11.5f, PALE)
            head(3f, 1.5f * side, 6.5f)
        }
        // Thin, with the head thrown back and the mouth wide open. Both hands are at its face.
        kind == EnemyKind.SCREAMER -> {
            arm(-8f, 14f, -15f, 13 + out, -6f, PALE, PALE, 4.5f)
            arm(8f, 14f, 15f, 13 + out, 6f, PALE, PALE, 4.5f)
            oval(0f, 0f, 6.5f, 10f, rgb(0xC9BFA6))
            blood(-2f, 4f)
            oval(6f, 0f, 7f, 7f, ROT)
            // Long hair hangs down the back.
            for (y in listOf(-6f, -3f, 0f, 3f, 6f)) drawLine(rgb(0x2B2620), Offset(3f, y * 0.8f), Offset(-9f, y * 1.4f), 2.6f, StrokeCap.Round)
            oval(9.5f, 0f, 3.4f, 4.2f, rgb(0x3A0A08), 1.4f)
        }
        // Black plates, a helmet with a visor, and what is left of a shield.
        kind == EnemyKind.RIOT_DEAD -> {
            arm(-12f, 10f, -17f, 17 + out, -9f, rgb(0x2B313B), rgb(0x1C2027), 8f)
            arm(12f, 9f, 17f, 16 + out, 9f, rgb(0x2B313B), rgb(0x1C2027), 8f)
            oval(0f, 0f, 10.5f, 16.5f, rgb(0x343C48))
            plate(Rect(-6f, -9f, 5f, 9f), rgb(0x4A5464))
            for (side in listOf(-1f, 1f)) oval(-1f, 13f * side, 6f, 4.5f, rgb(0x56616F))
            plate(Rect(17f + out, -15f, 20.5f + out, 4f), rgb(0x8FA3B5))
            oval(3f, 0f, 8.5f, 8.5f, rgb(0x20252D))
            drawArc(rgb(0xA8C4D8), -55f, 110f, false, Offset(-3.5f, -6.5f), Size(13f, 13f), style = Stroke(3f))
        }
        // Mostly belly, stretched and full of boils.
        kind == EnemyKind.BLOATER -> {
            arm(-14f, 8f, -21f, 13 + out, -14f, rgb(0x8F9A6A), ROT, 7f)
            arm(14f, 8f, 21f, 12 + out, 14f, rgb(0x8F9A6A), ROT, 7f)
            oval(0f, 0f, 17f, 18.5f, rgb(0x9DA873))
            oval(1f, 1f, 12f, 13f, rgb(0xB9BE82), 0.8f)
            for ((x, y, size) in listOf(Triple(-9f, -8f, 3.2f), Triple(-10f, 6f, 2.6f), Triple(5f, 12f, 3f), Triple(6f, -11f, 2.4f), Triple(-3f, 0f, 2.8f))) {
                oval(x, y, size, size, rgb(0xC98C5A), 1.2f)
                drawCircle(rgb(0xF0D9A0), size * 0.4f, Offset(x, y))
            }
            head(9f, 1.5f * side, 5.5f)
        }
        // Flat on the floor. It pulls itself along, and has no legs.
        kind == EnemyKind.CRAWLER -> {
            for ((y, far) in listOf(-3f to -20f, 2f to -23f)) drawLine(BLOODY, Offset(-9f, y), Offset(far, y * 2.4f), 4f, StrokeCap.Round)
            oval(-5f, 0f, 9f, 7f, rags)
            blood(-11f, 1f)
            arm(-6f, 12f, -11f, 21 + out, -5f * side, rags, ROT, 5f)
            arm(6f, 9f, 11f, 13 + out, 8f * side, rags, ROT, 5f)
            head(6f, 0f, 6.5f)
        }
        // Wide, with both arms out.
        else -> {
            arm(-11f, 10f, -18f, 20 + out, -8f, rags, ROT, 7.5f)
            arm(11f, 9f, 17f, 18 + out, 7f, rags, ROT, 7.5f)
            oval(0f, 0f, 9.5f, 16f, rags)
            blood(3f, 7f)
            blood(-3f, -8f)
            head(3f, 1.5f * side, 7f)
        }
    }
}

private val ROT = rgb(0xC3CC9E)
private val PALE = rgb(0xAEB59B)

/** On its side with the knees drawn up. */
private fun DrawScope.curledUp(rags: Color) {
    leg(-7f, 5f, 6f, 10f, 7f)
    leg(6f, 10f, -4f, 13f, 6f)
    oval(-3f, 0f, 9f, 11.5f, rags)
    arm(-6f, 9f, -9f, 12f, 1f, rags, ROT)
    head(7f, -6f, 6f)
}

/** The survivor, after the last hit. The lamp lies beside them, and is out. */
internal fun DrawScope.fallenFigure(pose: Pose, outfit: Outfit = Outfit.COAT) = figure(pose) {
    for ((from, to) in LYING) leg(from.x, from.y, to.x, to.y)
    oval(-9f, 1f, 6f, 8.5f, rgb(0x8A6238))
    oval(0f, 0f, 8f, 13f, if (outfit == Outfit.JACKET) rgb(0x6E4528) else COAT)
    oval(8f, 1f, 6.5f, 6.5f, HAIR)
    oval(16f, 11f, 3.4f, 3.4f, rgb(0x5D5A50))
}

/** Arms and legs of somebody lying down. */
private val LYING = listOf(
    Offset(-5f, 4f) to Offset(-19f, 8f), Offset(-5f, -4f) to Offset(-20f, -4f), Offset(2f, 9f) to Offset(12f, 13f), Offset(1f, -9f) to Offset(-4f, -17f),
)

private fun DrawScope.figure(pose: Pose, draw: DrawScope.() -> Unit) {
    if (pose.alpha <= 0f) return
    val scale = pose.radius / UNITS
    // The shadow falls the same way whichever way they face.
    withTransform({
        translate(pose.at.x + 2.5f * scale, pose.at.y + 5f * scale)
        scale(scale, scale, Offset.Zero)
    }) { drawOval(Color(0xFF08080C), Offset(-17f, -14f), Size(34f, 28f), alpha = 0.42f * pose.alpha) }
    withTransform({
        translate(pose.at.x, pose.at.y)
        rotate(pose.angle * 180 / PI.toFloat(), Offset.Zero)
        scale(scale, scale, Offset.Zero)
    }) { if (pose.alpha == 1f) draw() else faded(pose.alpha, draw) }
}

/** As one picture, so that what lies underneath does not show through. */
private fun DrawScope.faded(alpha: Float, draw: DrawScope.() -> Unit) {
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(Offset.Zero, 32f), Paint().apply { this.alpha = alpha })
    draw()
    canvas.restore()
}

private fun DrawScope.oval(x: Float, y: Float, wide: Float, high: Float, fill: Color, edge: Float = 1.8f) {
    drawOval(fill, Offset(x - wide, y - high), Size(2 * wide, 2 * high))
    drawOval(EDGE, Offset(x - wide, y - high), Size(2 * wide, 2 * high), style = Stroke(edge))
}

private fun DrawScope.plate(area: Rect, fill: Color) {
    drawRect(fill, area.topLeft, area.size)
    drawRect(EDGE, area.topLeft, area.size, style = Stroke(1.4f))
}

/** From the shoulder at [y], past an elbow, to a hand. */
private fun DrawScope.arm(y: Float, elbowX: Float, elbowY: Float, handX: Float, handY: Float, sleeve: Color, hand: Color, width: Float = 6.5f) {
    val path = Path().apply {
        moveTo(0f, y)
        quadraticTo(elbowX, elbowY, handX, handY)
    }
    drawPath(path, EDGE, style = Stroke(width + 3, cap = StrokeCap.Round))
    drawPath(path, sleeve, style = Stroke(width, cap = StrokeCap.Round))
    oval(handX + 1, handY, 3.6f, 3.2f, hand, 1.5f)
}

private fun DrawScope.leg(x: Float, y: Float, toX: Float, toY: Float, width: Float = 5f) {
    drawLine(EDGE, Offset(x, y), Offset(toX, toY), width + 3, StrokeCap.Round)
    drawLine(rgb(0x4A463D), Offset(x, y), Offset(toX, toY), width, StrokeCap.Round)
}

private fun DrawScope.head(x: Float, y: Float, radius: Float) {
    oval(x, y, radius, radius, ROT)
    drawOval(rgb(0x3B3A30), Offset(x - radius * 1.1f, y - radius * 0.8f), Size(radius * 1.25f, radius * 1.6f))
    drawCircle(BLOODY, radius * 0.24f, Offset(x + radius * 0.7f, y))
}

private fun DrawScope.blood(x: Float, y: Float) = drawOval(BLOODY, Offset(x - 3, y - 2.2f), Size(6f, 4.4f))
