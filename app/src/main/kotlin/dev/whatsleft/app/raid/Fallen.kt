package dev.whatsleft.app.raid

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.whatsleft.app.people.Gallery
import dev.whatsleft.app.people.person
import kotlin.math.PI

/** Your own person after a fall: on the floor where it happened, or over the shoulders of whoever gets them home. */
@Composable
internal fun FallenPicture(fall: Fall, modifier: Modifier) {
    val gallery = remember { Gallery() }
    Canvas(modifier.clipToBounds().semantics { contentDescription = if (fall.helper == null) "You, on the floor" else "You, carried home" }) {
        if (fall.helper == null) left(gallery, fall) else carried(gallery, fall)
    }
}

/** What is left of the light lies next to them, and those who did it walk away. */
private fun DrawScope.left(gallery: Gallery, fall: Fall) {
    val (wide, high) = size
    val wall = high * 0.34f
    val hand = Hand(fall.title.hashCode())
    val tall = minOf(wide * 0.74f, high * 0.95f)
    // Whoever lies with the head to the left needs as much room on that side.
    val at = Offset(wide * (0.5f - fall.you.falls * 0.09f), high * 0.74f)
    drawRect(Brush.verticalGradient(listOf(rgb(0x15171E), rgb(0x2B2A2E)), 0f, wall), size = Size(wide, wall))
    drawRect(rgb(0x5D4C3A), Offset(0f, wall), Size(wide, high - wall))
    // Boards, wider the nearer they are.
    var line = wall
    var deep = high * 0.045f
    while (line < high) {
        repeat(5) { drawRect(Color.Black, Offset((it + hand.share() * 0.3f) * wide / 4 - wide * 0.1f, line), Size(wide * 0.25f, deep), hand.share() * 0.16f) }
        drawLine(rgb(0x1E1712), Offset(0f, line), Offset(wide, line), 1.2f * density, alpha = 0.7f)
        line += deep
        deep *= 1.16f
    }
    drawRect(rgb(0x121318), Offset(0f, wall - high * 0.02f), Size(wide, high * 0.02f))
    val lamp = Offset(wide * 0.52f, high * 0.5f)
    drawCircle(Brush.radialGradient(listOf(Color(0x99FFC65A), Color(0x33FFB040), Color(0x00FFB040)), lamp, wide * 0.85f), wide * 0.85f, lamp)
    // The way out, and who is going through it.
    val door = Rect(Offset(wide * 0.62f, wall - high * 0.29f), Size(wide * 0.22f, high * 0.29f))
    drawRect(rgb(0x3E434E), door.topLeft, door.size)
    for ((x, size) in listOf(0.675f to 1f, 0.755f to 0.86f)) walker(wide * x, wall + high * 0.012f, high * 0.0078f * size)
    for ((x, size) in listOf(0.2f to 0.24f, 0f to 0.19f, -0.16f to 0.1f)) blot(hand, ring(at + Offset(x * wide * fall.you.falls, tall * 0.1f), size * wide).map { Offset(it.x, at.y + tall * 0.1f + (it.y - at.y - tall * 0.1f) * 0.42f) }, rgb(0x6E1713), 0.85f)
    person(gallery, fall.you, at, tall, PI.toFloat() / 2, lies = 1f)
    drawCircle(rgb(0x26282E), wide * 0.028f, lamp)
    drawCircle(rgb(0xFFE3A0), wide * 0.017f, lamp)
    edges()
}

/** Down the street in the dark, over somebody's shoulders. */
private fun DrawScope.carried(gallery: Gallery, fall: Fall) {
    val (wide, high) = size
    sky(Hand(fall.title.hashCode()), moon = 0.84f)
    val tall = minOf(high * 0.62f, wide * 0.72f)
    val feet = Offset(wide * 0.5f, high * 0.93f)
    drawCircle(Brush.radialGradient(listOf(Color(0x80FFC65A), Color(0x2EFFB040), Color(0x00FFB040)), feet - Offset(0f, tall * 0.4f), wide * 0.6f), wide * 0.6f, feet - Offset(0f, tall * 0.4f))
    for ((x, size) in listOf(0.08f to 1f, 0.17f to 0.8f)) walker(wide * x, high * 0.815f, high * 0.0075f * size)
    person(gallery, checkNotNull(fall.helper).copy(holds = null), feet, tall, 0.25f * PI.toFloat(), step = 1)
    // Over both shoulders, below the chin, and the arms and legs hang down in front.
    withTransform({ rotate(if (fall.you.falls > 0) 10f else -10f, feet - Offset(0f, tall * 0.5f)) }) {
        person(gallery, fall.you.copy(holds = null), feet - Offset(0f, tall * 0.41f), tall * 0.9f, PI.toFloat() / 2, lies = 1f)
    }
    edges()
}

/** Darker toward the corners. */
private fun DrawScope.edges() = drawRect(Brush.radialGradient(0.55f to Color.Transparent, 1f to Color(0xB0080A0F), center = center, radius = size.maxDimension * 0.66f))
