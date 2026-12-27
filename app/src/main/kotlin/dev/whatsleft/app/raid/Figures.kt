package dev.whatsleft.app.raid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI

/** People seen from above, facing right before they are turned. The numbers are in units of a thirteenth of their radius. */
private const val UNITS = 13f

internal fun DrawScope.survivorFigure(pose: Pose, inks: Inks) = figure(pose, inks) {
    fun arms(color: Color, width: Float) = limbs(
        color, width, curve(1f, 8.5f, 7f, 9f, 9 + pose.reach, 4f), curve(1f, -8.5f, 5f, -9f, 7f, -5f),
    )
    body(inks.ink, inks.paper, ::arms)
    dot(Offset(1.5f, 0f), 5.3f, inks.paper, inks.ink, 2f)
    // The lamp is in the right hand.
    dot(Offset(10 + pose.reach, 4f), 2.4f, inks.lamp, inks.ink, 1.2f)
}

/** Those awake are filled in, with a thin rim that stands out on the lamp. Those asleep are only an outline, lying down. */
internal fun DrawScope.deadFigure(pose: Pose, awake: Boolean, inks: Inks) = figure(pose, inks) {
    if (awake) {
        fun arms(color: Color, width: Float) = limbs(
            color, width, curve(1f, 8.5f, 9f, 11f, 14 + pose.reach, 5.5f), curve(1f, -8.5f, 8f, -9f, 11 + pose.reach, -7.5f),
        )
        body(inks.danger, inks.paper, ::arms)
        dot(Offset(1.5f, 0f), 5.3f, inks.danger, inks.paper, 1.6f)
    } else {
        lying(inks.danger, inks.paper)
    }
}

/** The survivor, after the last hit. Filled in and without a light. */
internal fun DrawScope.fallenFigure(pose: Pose, inks: Inks) = figure(pose, inks) { lying(inks.paper, inks.ink) }

private fun DrawScope.lying(line: Color, fill: Color) {
    val limbs = Path().apply {
        for ((from, to) in LYING) {
            moveTo(from.x, from.y)
            lineTo(to.x, to.y)
        }
    }
    limbs(line, 5.6f, limbs)
    limbs(fill, 2.6f, limbs)
    drawOval(fill, BODY, BODY_SIZE)
    drawOval(line, BODY, BODY_SIZE, style = Stroke(1.7f))
    dot(Offset(6f, 0f), 5f, fill, line, 1.7f)
}

private val BODY = Offset(-5.4f, -10.5f)
private val BODY_SIZE = Size(10.8f, 21f)

/** Arms and legs of somebody lying down. */
private val LYING = listOf(
    Offset(-5f, 4f) to Offset(-17f, 7f), Offset(-5f, -4f) to Offset(-18f, -3f),
    Offset(2f, 9f) to Offset(10f, 12f), Offset(1f, -9f) to Offset(-4f, -15f),
)

private fun DrawScope.figure(pose: Pose, inks: Inks, draw: DrawScope.() -> Unit) {
    if (pose.alpha <= 0f) return
    val scale = pose.radius / UNITS
    val degrees = pose.angle * 180 / PI.toFloat()
    // The shadow falls the same way whichever way they face.
    for ((shift, drawn) in listOf<Pair<Offset, DrawScope.() -> Unit>>(
        Offset(2.5f, 3f) * scale to { drawOval(inks.tone, Offset(-8f, -13f), Size(16f, 26f), alpha = 0.28f * pose.alpha) },
        Offset.Zero to { if (pose.alpha == 1f) draw() else faded(pose.alpha, draw) },
    )) {
        withTransform({
            translate(pose.at.x + shift.x, pose.at.y + shift.y)
            rotate(degrees, Offset.Zero)
            scale(scale, scale, Offset.Zero)
        }) { drawn() }
    }
}

/** As one picture, so that what lies underneath does not show through. */
private fun DrawScope.faded(alpha: Float, draw: DrawScope.() -> Unit) {
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(Offset.Zero, 26f), Paint().apply { this.alpha = alpha })
    draw()
    canvas.restore()
}

private fun DrawScope.body(color: Color, rim: Color, arms: (Color, Float) -> Unit) {
    arms(rim, 7f)
    drawOval(rim, BODY, BODY_SIZE, style = Stroke(2.6f))
    arms(color, 4.4f)
    drawOval(color, BODY, BODY_SIZE)
}

private fun DrawScope.dot(at: Offset, radius: Float, fill: Color, edge: Color, width: Float) {
    drawCircle(fill, radius, at)
    drawCircle(edge, radius, at, style = Stroke(width))
}

private fun curve(fromX: Float, fromY: Float, byX: Float, byY: Float, toX: Float, toY: Float) = Path().apply {
    moveTo(fromX, fromY)
    quadraticTo(byX, byY, toX, toY)
}

private fun DrawScope.limbs(color: Color, width: Float, vararg paths: Path) =
    paths.forEach { drawPath(it, color, style = Stroke(width, cap = StrokeCap.Round)) }
