package dev.whatsleft.app.raid

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.whatsleft.app.R
import dev.whatsleft.model.Area
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot

/** The building from above. A rough drawing until the ink style is chosen in W-10. */
@Composable
fun FloorPlan(plan: PlanView, modifier: Modifier = Modifier) {
    val text = rememberTextMeasurer()
    val ink = colorResource(R.color.ink)
    val paper = colorResource(R.color.paper)
    val lit = colorResource(R.color.paper_lit)
    val danger = colorResource(R.color.danger)
    val here = plan.rooms.first { it.here }.name
    Canvas(modifier.semantics { contentDescription = "Floor plan. You are in the $here." }) {
        val square = minOf(size.width / plan.width, size.height / plan.height)
        val corner = Offset((size.width - square * plan.width) / 2, (size.height - square * plan.height) / 2)
        val pen = PlanPen(this, text, square, corner, ink, paper, lit, danger)
        pen.outline(plan)
        plan.rooms.forEach(pen::room)
        plan.ways.forEach(pen::way)
        for (room in plan.rooms) {
            pen.occupants(room, plan.enemies.filter { it.room == room.area })
        }
        // Last, so nothing covers the letters that the buttons use.
        plan.ways.forEach(pen::label)
    }
}

private class PlanPen(
    private val scope: DrawScope,
    private val text: TextMeasurer,
    private val square: Float,
    private val corner: Offset,
    private val ink: Color,
    private val paper: Color,
    private val lit: Color,
    private val danger: Color,
) {
    private val wall = with(scope) { 3.dp.toPx() }
    private val thin = with(scope) { 1.dp.toPx() }
    private val badge = with(scope) { 10.dp.toPx() }

    fun outline(plan: PlanView) = with(scope) {
        val dashes = PathEffect.dashPathEffect(floatArrayOf(wall * 2, wall * 2))
        val area = Area(0, 0, plan.width, plan.height).onScreen()
        drawRect(ink.copy(alpha = 0.4f), area.topLeft, area.size, style = Stroke(thin, pathEffect = dashes))
    }

    fun room(room: PlanRoom) = with(scope) {
        val area = room.area.onScreen()
        drawRect(if (room.here) lit else paper, area.topLeft, area.size)
        if (room.search != SearchState.UNTOUCHED) hatch(area, sparse = room.search == SearchState.SEARCHED_FAST)
        drawRect(ink, area.topLeft, area.size, style = Stroke(wall))
        val style = TextStyle(
            color = ink,
            fontSize = 12.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = if (room.here) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
        )
        val widest = (area.width - 2 * wall).toInt()
        // A second line would end up under the survivor, so a long name gets a little smaller first.
        val fitting = listOf(12.sp, 11.sp, 10.sp).map { style.copy(fontSize = it) }
            .firstOrNull { text.measure(room.name, it).size.width <= widest } ?: style
        val name = text.measure(room.name, fitting, constraints = Constraints(maxWidth = widest))
        val at = Offset(area.center.x - name.size.width / 2, area.top + badge * 2.4f)
        drawRect(if (room.here) lit else paper, at, Size(name.size.width.toFloat(), name.size.height.toFloat()))
        drawText(name, topLeft = at)
    }

    /** Slanted lines, as on a map that has been crossed off. */
    private fun hatch(area: Rect, sparse: Boolean) = with(scope) {
        val gap = badge * if (sparse) 2f else 1f
        clipRect(area.left, area.top, area.right, area.bottom) {
            var x = area.left - area.height
            while (x < area.right) {
                drawLine(ink.copy(alpha = 0.18f), Offset(x, area.bottom), Offset(x + area.height, area.top), thin)
                x += gap
            }
        }
    }

    fun way(way: PlanWay) = with(scope) {
        val (start, end) = way.spot.gap()
        val across = way.spot.inward() * (wall * 1.6f)
        // Rub out the wall first.
        drawLine(lit, start, end, wall * 1.6f)
        when (way.look) {
            WayLook.OPEN_DOOR -> {
                drawLine(ink, start - across, start + across, wall)
                drawLine(ink, end - across, end + across, wall)
            }
            WayLook.LOCKED_DOOR -> drawLine(danger, start, end, wall * 1.6f)
            WayLook.BRACED_DOOR -> {
                drawLine(danger, start, end, wall * 1.6f)
                drawLine(danger, start - across, end + across, wall)
                drawLine(danger, start + across, end - across, wall)
            }
            WayLook.BROKEN_DOOR -> {
                drawLine(ink, start, start + (end - start) * 0.2f + across, wall)
                drawLine(ink, end, end - (end - start) * 0.2f - across, wall)
            }
            WayLook.WINDOW -> {
                drawLine(ink, start + across * 0.4f, end + across * 0.4f, thin)
                drawLine(ink, start - across * 0.4f, end - across * 0.4f, thin)
            }
            WayLook.BROKEN_WINDOW -> {
                val shards = PathEffect.dashPathEffect(floatArrayOf(wall, wall * 1.5f))
                drawLine(ink, start, end, wall, pathEffect = shards)
            }
        }
    }

    /** The survivor and the dead stand in a row below the room's name, away from the doors. */
    fun occupants(room: PlanRoom, dead: List<PlanEnemy>) = with(scope) {
        val area = room.area.onScreen()
        val standing = dead.size + if (room.here) 1 else 0
        val step = minOf(badge * 2.3f, (area.width - 4 * badge) / standing.coerceAtLeast(1))
        val first = Offset(area.center.x - step * (standing - 1) / 2, area.top + area.height * 0.62f)
        if (room.here) {
            drawCircle(ink, badge * 0.8f, first, style = Stroke(wall))
            drawCircle(ink, badge * 0.3f, first)
        }
        dead.forEachIndexed { index, enemy ->
            val at = first + Offset(step * (index + if (room.here) 1 else 0), 0f)
            enemy.heading?.let { heading ->
                val (start, end) = heading.gap()
                val dashes = PathEffect.dashPathEffect(floatArrayOf(wall, wall))
                drawLine(danger, at, (start + end) / 2f, thin * 2, StrokeCap.Round, dashes)
            }
            if (enemy.awake) {
                drawCircle(danger, badge, at)
            } else {
                drawCircle(paper, badge, at)
                drawCircle(danger, badge, at, style = Stroke(thin * 1.5f))
            }
            letter(enemy.label, at, if (enemy.awake) paper else danger)
        }
    }

    /** Sits just inside the survivor's room, close enough to the wall that two in a corner do not touch. */
    fun label(way: PlanWay) = with(scope) {
        val label = way.label ?: return@with
        val (start, end) = way.spot.gap()
        val at = (start + end) / 2f + (if (way.labelInside) way.spot.inward() else way.spot.inward() * -1f) * (badge * 0.95f)
        drawCircle(ink, badge * 0.8f, at)
        letter(label, at, paper)
    }

    private fun letter(letter: String, at: Offset, color: Color) = with(scope) {
        val style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        val drawn = text.measure(letter, style)
        drawText(drawn, topLeft = at - Offset(drawn.size.width / 2f, drawn.size.height / 2f))
    }

    private fun Area.onScreen() =
        Rect(corner + Offset(x * square, y * square), Size(width * square, height * square))

    /** The two ends of the opening. */
    private fun WallSpot.gap(): Pair<Offset, Offset> {
        val near = 0.2f
        val far = 0.8f
        val (start, end) = when (side) {
            Side.TOP -> Offset(near, 0f) to Offset(far, 0f)
            Side.BOTTOM -> Offset(near, 1f) to Offset(far, 1f)
            Side.LEFT -> Offset(0f, near) to Offset(0f, far)
            Side.RIGHT -> Offset(1f, near) to Offset(1f, far)
        }
        val origin = corner + Offset(x * square, y * square)
        return origin + start * square to origin + end * square
    }

    /** One step from the wall into the square that the spot belongs to. */
    private fun WallSpot.inward() = when (side) {
        Side.TOP -> Offset(0f, 1f)
        Side.BOTTOM -> Offset(0f, -1f)
        Side.LEFT -> Offset(1f, 0f)
        Side.RIGHT -> Offset(-1f, 0f)
    }
}
