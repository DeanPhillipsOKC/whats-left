package dev.whatsleft.app.raid

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import dev.whatsleft.model.Area
import dev.whatsleft.model.SearchState
import dev.whatsleft.model.Side
import dev.whatsleft.model.WallSpot
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The building from above, in the Wash style. [now] is the moment of [motion] to show. It is only read while drawing,
 * so a frame draws the people again and nothing else: the plan itself is kept as two pictures. [pack] is where loot goes,
 * from the corner of the plan.
 */
@Composable
fun FloorPlan(plan: PlanView, traces: Traces, motion: Motion?, now: () -> Int, modifier: Modifier = Modifier, pack: () -> Offset? = { null }, onPick: (Pick) -> Unit = {}) {
    // Enough for every name in every size the layout tries, so a tap measures almost nothing.
    val text = rememberTextMeasurer(cacheSize = 128)
    val resources = LocalResources.current
    val album = remember(resources) { Album(resources) }
    val here = plan.rooms.first { it.here }.name
    val spilled = remember { mutableMapOf<Pair<Stain, Size>, Offset>() }
    // Taps are worked out from the layout that was drawn last.
    val drawn = remember { arrayOfNulls<PlanLayout>(1) }
    val picked by rememberUpdatedState(onPick)
    Spacer(
        modifier.pointerInput(Unit) { detectTapGestures { at -> drawn[0]?.pickAt(at)?.let(picked) } }.graphicsLayer().semantics { contentDescription = when (plan.fate) {
        Fate.INSIDE -> "Floor plan. You are in the $here."
        Fate.OUT -> "Floor plan. You got out."
        Fate.DEAD -> "Floor plan. You lie in the $here, in the dark."
    } }.drawWithCache {
            val measure = Measure { name, size, bold -> text.measure(name, nameStyle(size, bold)).size.let { Size(it.width.toFloat(), it.height.toFloat()) } }
            fun pictures(plan: PlanView): Pair<PlanLayout, List<GraphicsLayer>> {
                val layout = PlanLayout(plan, size, density, measure)
                val whole = IntSize(size.width.toInt(), size.height.toInt())
                fun picture(draw: PlanPen.() -> Unit) =
                    obtainGraphicsLayer().apply { record(this@drawWithCache, layoutDirection, whole) { PlanPen(this, text, layout, inks).draw() } }
                return layout to listOf(picture { ground(plan) }, picture { over(plan) })
            }
            val (layout, after) = pictures(plan)
            drawn[0] = layout
            val (layoutBefore, before) = if (motion == null || motion.before == plan) layout to after else pictures(motion.before)
            fun place(stain: Stain) = spilled.getOrPut(stain to size) {
                val then = if (stain.plan == plan) layout else if (stain.plan == motion?.before) layoutBefore else PlanLayout(stain.plan, size, density, measure)
                val target = then.dead.firstOrNull { it.enemy.id == stain.enemy }
                // On the far side of whoever was hit.
                if (target == null) then.survivor.first + Offset(0.15f, 0.25f) * then.square else target.at + (target.at - then.survivor.first).unit() * (target.radius * 0.6f)
            }
            val stains = traces.stains.map { it to place(it) }
            val dry = obtainGraphicsLayer().apply {
                val old = motion?.tracesBefore?.stains?.size ?: stains.size
                record(this@drawWithCache, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                    for ((stain, at) in stains.take(old)) stain(stain, at, layout.square, 1f, inks)
                }
            }
            val stage = Stage(layoutBefore, layout, traces, motion, density)
            onDrawBehind { Cast(this, text, layout, stage, inks, album).draw(before, after, dry, stains, motion, now(), pack()) }
        },
    )
}

private fun nameStyle(size: Int, bold: Boolean) = TextStyle(
    fontSize = size.sp,
    lineHeight = size.sp,
    fontFamily = Newsreader,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
    fontStyle = if (bold) FontStyle.Normal else FontStyle.Italic,
    textAlign = TextAlign.Center,
)

private class PlanPen(
    private val scope: DrawScope,
    private val text: TextMeasurer,
    private val layout: PlanLayout,
    private val inks: Inks,
) {
    private val dp = scope.density

    /** What the lamp shines on. */
    fun ground(plan: PlanView) {
        unseen(Area(0, 0, plan.width, plan.height))
        plan.rooms.forEach(::floor)
    }

    /** What stands on the ground. */
    fun over(plan: PlanView) {
        for (room in plan.rooms) furniture(room, furnish(room, plan.ways.map(PlanWay::spot)))
        walls(plan)
        plan.ways.forEach(::way)
        layout.alarms.forEach(::alarm)
        layout.names.forEach(::pointer)
        for (letter in layout.letters) {
            scope.shape(ring(letter.at, layout.letterRadius), inks.ink)
            scope.letter(text, letter.label, letter.at, inks.paper)
        }
        layout.names.forEach(::name)
    }

    /** The whole building can be seen from the street, but not what is in it. */
    private fun unseen(building: Area) = with(scope) {
        val hand = Hand(building.hashCode())
        val area = layout.screen(building)
        blot(hand, area.corners(), inks.sink, 0.34f, 3 * dp)
        inside(area) { repeat(12) { pool(hand.pointIn(area), (15 + hand.share() * 35) * dp, inks.sink, 0.35f) } }
        brush(hand, area.corners() + area.topLeft, 1.2f * dp, inks.tone, 0.6f, ends = 1f)
    }

    private fun floor(room: PlanRoom) = with(scope) {
        val hand = Hand(room.area.hashCode())
        val area = layout.screen(room.area)
        drawRect(inks.floor, area.topLeft, area.size)
        inside(area) {
            if (room.search != SearchState.UNTOUCHED) {
                val careful = room.search == SearchState.SEARCHED_CAREFULLY
                blot(hand, area.corners(), inks.sink, if (careful) 0.44f else 0.2f)
                repeat(5) { pool(hand.pointIn(area), (14 + hand.share() * 22) * dp, inks.sink, if (careful) 0.3f else 0.16f) }
            }
        }
    }

    private fun furniture(room: PlanRoom, shapes: List<Shape>) = with(scope) {
        val hand = Hand(room.area.hashCode() + 1)
        fun Offset.place() = layout.corner + this * layout.square
        for (shape in shapes) {
            when (shape) {
                is Shape.Block -> {
                    val area = Rect(shape.area.topLeft.place(), shape.area.bottomRight.place())
                    shape(hand.shake(area.corners(), 0.5f * dp, 9 * dp, closed = true), inks.tone, 0.5f)
                    brush(hand, listOf(area.topRight, area.bottomRight, area.bottomLeft), 1.3f * dp, inks.ink, 0.65f)
                }
                is Shape.Round -> {
                    val edge = ring(shape.center.place(), shape.radius * layout.square, 12)
                    shape(edge, inks.tone, 0.5f)
                    brush(hand, edge.take(8), 1.2f * dp, inks.ink, 0.65f, ends = 0.3f)
                }
                is Shape.Line -> brush(hand, listOf(shape.from.place(), shape.to.place()), 1.2f * dp, inks.ink, 0.6f)
            }
        }
    }

    /**
     * Every edge of a seen room once, broken where a way is. The brush swells by place along the wall and not in the
     * order of drawing, so a wall that gets longer when a room is found keeps the shape it had.
     */
    private fun walls(plan: PlanView) {
        val edges = mutableMapOf<WallLine, MutableSet<Int>>()
        for (room in plan.rooms.map { it.area }) {
            for (x in room.x until room.x + room.width) {
                for (y in listOf(room.y, room.y + room.height)) edges.getOrPut(WallLine(true, y)) { sortedSetOf() } += x
            }
            for (y in room.y until room.y + room.height) {
                for (x in listOf(room.x, room.x + room.width)) edges.getOrPut(WallLine(false, x)) { sortedSetOf() } += y
            }
        }
        val gaps = plan.ways.map { it.spot.edge() }.toSet()
        for ((line, squares) in edges) {
            var from: Int? = null
            for (square in squares) {
                from = from ?: (square * PARTS)
                if (line to square in gaps) {
                    wall(line, from, square * PARTS + GAP_START)
                    from = square * PARTS + GAP_END
                }
                if (square + 1 !in squares) {
                    wall(line, from, (square + 1) * PARTS)
                    from = null
                }
            }
        }
    }

    private fun wall(line: WallLine, from: Int, to: Int) = with(scope) {
        fun place(part: Int): Offset {
            val along = part * layout.square / PARTS
            val across = line.at * layout.square
            return layout.corner + if (line.level) Offset(along, across) else Offset(across, along)
        }
        val parts = (listOf(from) + ((from / STEP + 1) * STEP until to step STEP) + to)
        fun random(index: Int) = Random((line.hashCode() * 31 + parts[index]) * 31)
        val points = parts.map(::place)
        stroke(points, inks.tone, 0.26f) { index -> random(index).run { swell(7f, 0.4f) to swell(7f, 0.4f) } }
        // Round off the ends, so that corners meet.
        for (end in listOf(points.first(), points.last())) drawCircle(inks.ink, 1.5f * dp, end)
        stroke(points, inks.ink) { index ->
            random(index).run {
                repeat(2) { nextFloat() }
                swell(3.7f, 0.35f) to swell(3.7f, 0.35f)
            }
        }
    }

    private fun Random.swell(width: Float, rough: Float) = width * dp * (1 + (nextFloat() - 0.5f) * 2 * rough)

    private fun way(way: PlanWay) = with(scope) {
        // Not hashCode: that of an enum such as the side changes every time the app starts.
        val hand = Hand(way.spot.run { (x * 31 + y) * 31 + side.ordinal })
        val (start, end) = layout.gap(way.spot)
        val across = way.spot.inward() * (4 * dp)
        fun bar(from: Offset, to: Offset, width: Float, color: Color) {
            brush(hand, listOf(from, to), width * dp + minOf(width * 1.2f, 4f) * dp, color, 0.25f, rough = 0.3f)
            brush(hand, listOf(from, to), width * dp, color)
        }
        when (way.look) {
            WayLook.OPEN_DOOR -> for (post in listOf(start, end)) bar(post - across, post + across, 2.6f, inks.ink)
            WayLook.LOCKED_DOOR -> {
                bar(start, end, 6.5f, inks.ink)
                keyhole(between(start, end, 0.5f), way.spot)
            }
            WayLook.BRACED_DOOR -> {
                bar(start, end, 6.5f, inks.ink)
                bar(start - across * 1.6f, end + across * 1.6f, 2.4f, inks.ink)
                bar(start + across * 1.6f, end - across * 1.6f, 2.4f, inks.ink)
            }
            // Planks nailed across an open doorway. In ink, because the survivor can take them down.
            WayLook.BOARDED_DOOR -> {
                for (post in listOf(start, end)) bar(post - across, post + across, 2.6f, inks.ink)
                bar(start - across * 1.3f, end + across * 1.3f, 3f, inks.ink)
                bar(start + across * 1.3f, end - across * 1.3f, 3f, inks.ink)
            }
            // What is left of the door hangs into the room from both sides.
            WayLook.BROKEN_DOOR -> {
                bar(start, between(start, end, 0.25f) + across * 1.3f, 2.6f, inks.ink)
                bar(end, between(end, start, 0.25f) - across * 1.3f, 2.6f, inks.ink)
            }
            WayLook.WINDOW -> for (side in listOf(-0.5f, 0.5f)) bar(start + across * side, end + across * side, 1.2f, inks.ink)
            WayLook.BROKEN_WINDOW -> for ((from, to, side) in SHARDS) {
                bar(between(start, end, from), between(start, end, to) + across * side, 1.7f, inks.ink)
            }
        }
    }

    /** Upright on the wall, whichever way that runs. */
    private fun keyhole(at: Offset, spot: WallSpot) = with(scope) {
        val down = if (spot.side == Side.TOP || spot.side == Side.BOTTOM) Offset(0f, 1f) else Offset(1f, 0f)
        drawCircle(inks.paper, 1.8f * dp, at - down * (0.8f * dp))
        drawLine(inks.paper, at - down * (0.8f * dp), at + down * (2.6f * dp), 1.5f * dp)
    }

    private fun alarm(spot: AlarmSpot) = with(scope) {
        val along = (spot.tip - spot.back).unit()
        val side = along.sideways()
        val neck = spot.tip - along * (7 * dp)
        shape(
            listOf(
                spot.tip, neck + side * (6.5f * dp), neck + side * (2.4f * dp), spot.back + side * (2.4f * dp),
                spot.back - side * (2.4f * dp), neck - side * (2.4f * dp), neck - side * (6.5f * dp),
            ),
            inks.danger,
        )
        spot.alarm.turns?.let { letter(text, "$it", spot.number, inks.danger, size = 14) }
    }

    private fun pointer(name: NameSpot) = with(scope) {
        val (from, to) = name.pointer ?: return@with
        drawLine(inks.paper, from, to, 3 * dp, alpha = 0.7f)
        brush(Hand(name.room.area.hashCode()), listOf(from, to), 1.2f * dp, inks.ink, 0.9f)
        drawCircle(inks.ink, 2 * dp, to)
    }

    private fun name(name: NameSpot) = with(scope) {
        val drawn = text.measure(name.text, nameStyle(name.size, name.room.here))
        // Paper around the letters keeps them readable on gray and over furniture.
        if (name.pointer == null) {
            drawText(drawn, inks.floor, name.area.topLeft, alpha = 0.85f, drawStyle = haloStroke(4 * dp))
        }
        // Without a style of its own, it would keep the one of the halo.
        drawText(drawn, inks.ink, name.area.topLeft, drawStyle = Fill)
    }

    private companion object {
        /** Walls are measured in twentieths of a square, so that the ends of a gap fall on a whole number. */
        const val PARTS = 20
        const val GAP_START = (PlanLayout.GAP_START * PARTS).toInt()
        const val GAP_END = (PlanLayout.GAP_END * PARTS).toInt()
        const val STEP = 5

        /** Along the window from and to, and how far each piece of glass sticks out. */
        val SHARDS = listOf(Triple(0f, 0.22f, 0.5f), Triple(0.36f, 0.5f, -0.7f), Triple(0.62f, 0.7f, 0.7f), Triple(0.84f, 1f, -0.5f))
    }
}

/** Everybody on the plan and the light they carry, at one moment. */
private class Cast(
    private val scope: DrawScope,
    private val text: TextMeasurer,
    private val layout: PlanLayout,
    private val stage: Stage,
    private val inks: Inks,
    private val album: Album,
) {
    private val dp = scope.density

    fun draw(before: List<GraphicsLayer>, after: List<GraphicsLayer>, dry: GraphicsLayer, stains: List<Pair<Stain, Offset>>, motion: Motion?, now: Int, pack: Offset?) {
        val shaken = stage.shake(now)
        scope.translate(shaken.x, shaken.y) { drawAll(before, after, dry, stains, motion, now) }
        stage.loot(now)?.let { (loot, up, away) -> loot(loot, up, away, pack) }
    }

    private fun drawAll(before: List<GraphicsLayer>, after: List<GraphicsLayer>, dry: GraphicsLayer, stains: List<Pair<Stain, Offset>>, motion: Motion?, now: Int) {
        val opened = motion?.opened
        val survivor = stage.survivor(now)
        val soaked = stage.soaked(now)
        soak(before[0], after[0], opened, soaked)
        // The lamp shines on top of the gray of a searched room, so the room you are in always stands out.
        for ((room, bright) in stage.lamp(now)) lamp(room, survivor.at, bright, now)
        scope.drawLayer(dry)
        val old = motion?.tracesBefore?.stains?.size ?: stains.size
        val wet = stage.stained(stains.size, now)
        for (index in old until stains.size) if (wet[index] > 0f) stains[index].let { (stain, at) -> scope.stain(stain, at, layout.square, wet[index], inks) }
        for (print in stage.prints) print(print, now)
        for ((dread, share) in stage.dread(now)) edge(dread, share)
        soak(before[1], after[1], opened, soaked)
        for ((ripple, at) in stage.ripples(now)) ripple(ripple, at, now)
        if (motion == null || now >= motion.busy) layout.dead.forEach(::heading)
        val dead = stage.dead(now)
        for ((enemy, pose) in dead) scope.deadFigure(pose, enemy.awake, inks)
        val night = stage.night(now)
        scope.survivorFigure(survivor.copy(alpha = survivor.alpha * (1 - night)), inks)
        scope.fallenFigure(survivor.copy(alpha = survivor.alpha * night), inks)
        if (motion != null && motion.working && now < motion.strokes.last().end) turns(survivor, motion.strokes.size, motion.drawn(now))
        for ((enemy, pose) in dead) number(enemy, pose)
        if (night > 0f) {
            // The darker of the two, by day and by night.
            val dark = if (inks.ink.luminance() < 0.5f) inks.ink else inks.sink
            scope.shape(Hand(8).shake(layout.whole.inflate(4 * dp).corners(), 1.5f * dp, 12 * dp, closed = true), dark, 0.55f * night)
        }
        stage.slashes(now).forEach(::slash)
        stage.rising(now).forEach(::rise)
    }

    /** The noise has drawn others, and the walls close in. */
    private fun edge(dread: Dread, share: Float) = with(scope) {
        if (dread == Dread.CALM || share <= 0f) return@with
        val color = if (dread == Dread.SWARM) inks.danger else inks.sink
        val area = layout.whole
        val deep = 38 * dp
        val colors = listOf(color.copy(alpha = 0.75f), color.copy(alpha = 0f))
        drawRect(Brush.verticalGradient(colors, area.top, area.top + deep), area.topLeft, Size(area.width, deep), share)
        drawRect(Brush.verticalGradient(colors, area.bottom, area.bottom - deep), Offset(area.left, area.bottom - deep), Size(area.width, deep), share)
        drawRect(Brush.horizontalGradient(colors, area.left, area.left + deep), area.topLeft, Size(deep, area.height), share)
        drawRect(Brush.horizontalGradient(colors, area.right, area.right - deep), Offset(area.right - deep, area.top), Size(deep, area.height), share)
    }

    /** Two rings, one behind the other. Louder is wider. */
    private fun ripple(ripple: Ripple, at: Offset, now: Int) = with(scope) {
        val passed = share(now, ripple.at, Ms.RING)
        inside(Rect(Offset.Zero, size)) {
            for (behind in listOf(0f, 0.22f)) {
                val out = passed - behind
                if (out <= 0f) continue
                val edge = ring(at, ((14 + ripple.noise * 7) * sqrt(out) + 8) * dp, 30)
                brush(Hand(9), edge + edge.first(), (5 - 4 * out) * dp, if (ripple.noise >= LOUD) inks.danger else inks.tone, (1 - passed) * 0.7f, rough = 0.4f, ends = 1f)
            }
        }
    }

    /** Thick and red when it hits, and thin and gray when it does not. */
    private fun slash(slash: Slash) = with(scope) {
        val way = slash.to - slash.from
        val angle = atan2(way.y, way.x)
        val color = if (slash.hits) inks.danger else inks.ink
        val alpha = (1 - slash.passed) * if (slash.hits) 1f else 0.55f
        if (slash.shot) drawLine(inks.ink, slash.from + way.unit() * (14 * dp), slash.to, 1.5f * dp, alpha = (1 - slash.passed) * 0.6f)
        val middle = slash.to - way.unit() * (27 * dp)
        val far = 2.2f * (slash.passed * 1.8f).coerceAtMost(1f)
        val points = List(9) { step -> (angle - 1.1f + far * step / 8).let { middle + Offset(cos(it), sin(it)) * (21 * dp) } }
        if (far <= 0f) return@with
        // Paper around it, or red would be lost on red.
        if (slash.hits) brush(Hand(3), points, 11 * dp, inks.paper, alpha, ends = 0.3f, step = 5 * dp)
        brush(Hand(3), points, (if (slash.hits) 7 else 3) * dp, color, alpha, ends = 0.1f, step = 5 * dp)
    }

    /** Its icon and name rise from the survivor, and then drop into the pack. */
    private fun loot(loot: Loot, up: Float, away: Float, pack: Offset?) = with(scope) {
        val side = 26 * dp
        val drawn = text.measure(loot.name, nameStyle(18, bold = true))
        val wide = side + 6 * dp + drawn.size.width
        val from = stage.survivor(AT_REST).at - Offset(0f, (30 + 34 * (up * 2.2f).coerceAtMost(1f)) * dp)
        val least = wide / 2 + 8 * dp
        // Slow at first, like something that falls.
        val middle = between(from, pack ?: from, away * away).let { it.copy(x = it.x.coerceIn(least, maxOf(size.width - least, least))) }
        val alpha = (up * 5).coerceAtMost(1f) * (1 - (if (pack == null) 1f else 0.5f) * away * away)
        val corner = middle - Offset(wide / 2, side / 2)
        val words = corner + Offset(side + 6 * dp, (side - drawn.size.height) / 2)
        shape(Hand(4).shake(Rect(corner, Size(wide, side)).inflate(7 * dp).corners(), 1f * dp, 10 * dp, closed = true), inks.floor, 0.9f * alpha)
        Art.of(loot.item)?.let { picture ->
            val image = album[picture]
            drawImage(image, dstOffset = IntOffset(corner.x.toInt(), corner.y.toInt()), dstSize = IntSize(side.toInt(), side.toInt()), alpha = alpha, filterQuality = FilterQuality.High)
        }
        drawText(drawn, inks.ink, words, alpha, drawStyle = Fill)
    }

    private fun rise(rising: Rising) = with(scope) {
        val style = nameStyle(22, bold = true)
        val drawn = text.measure(rising.text, style)
        val at = rising.from + Offset(-drawn.size.width / 2f, -(34 + 24 * rising.passed) * dp)
        val alpha = 1 - (rising.passed - 0.5f).coerceAtLeast(0f) * 2
        drawText(drawn, inks.floor, at, alpha, drawStyle = haloStroke(5 * dp))
        drawText(drawn, if (rising.danger) inks.danger else inks.ink, at, alpha, drawStyle = Fill)
    }

    private companion object {
        /** From this much noise on, the ring is red. */
        const val LOUD = 15
    }

    /** The new plan spreads through the paper from the door, over the old one. */
    private fun soak(before: GraphicsLayer, after: GraphicsLayer, opened: WallSpot?, soaked: Float) = with(scope) {
        if (soaked >= 1f) return@with drawLayer(after)
        if (soaked <= 0f || opened == null) return@with drawLayer(before)
        val door = layout.middle(opened)
        val farthest = Rect(Offset.Zero, size).corners().maxOf { (it - door).getDistance() }
        val wet = Path().apply { addOval(Rect(door, farthest * soaked)) }
        clipPath(wet, ClipOp.Difference) { drawLayer(before) }
        clipPath(wet) { drawLayer(after) }
    }

    private fun lamp(room: Area, at: Offset, bright: Float, now: Int) = with(scope) {
        if (bright <= 0f) return@with
        val area = layout.screen(room)
        inside(area) { pool(at, maxOf(area.width, area.height) * 0.82f * stage.lampSize(now), inks.lamp, 0.95f * bright) }
    }

    /** A ring with a part for each turn. */
    private fun turns(around: Pose, count: Int, drawn: Float) = with(scope) {
        val radius = around.radius + 9 * dp
        val area = Rect(around.at, radius)
        val gap = if (count == 1) 0f else 14f
        val part = 360f / count
        fun arc(index: Int, share: Float, alpha: Float) = drawArc(
            inks.ink, -90 + index * part + gap / 2, (part - gap) * share, false, area.topLeft, area.size, alpha, Stroke(4.5f * dp, cap = StrokeCap.Round),
        )
        for (index in 0 until count) {
            arc(index, 1f, 0.18f)
            (drawn - index).coerceIn(0f, 1f).let { if (it > 0f) arc(index, it, 1f) }
        }
    }

    private fun print(print: Print, now: Int) = with(scope) {
        val age = (now.toLong() - print.time).toFloat() / Ms.PRINT
        if (age < 0f || age >= 1f) return@with
        val side = Offset(cos(print.angle), sin(print.angle)).sideways() * ((if (print.left) -3.6f else 3.6f) * dp)
        withTransform({
            translate(print.at.x + side.x, print.at.y + side.y)
            rotate(print.angle * 180 / PI.toFloat(), Offset.Zero)
        }) { drawOval(inks.ink, Offset(-3.4f, -1.7f) * dp, Size(6.8f, 3.4f) * dp, alpha = 0.4f * (1 - age)) }
    }

    private fun heading(dead: DeadSpot) = with(scope) {
        val door = layout.middle(dead.enemy.heading ?: return@with)
        val along = (door - dead.at).unit()
        val from = dead.at + along * (dead.radius * 1.4f)
        val tip = door + along * (3 * dp)
        dashes(from, tip - along * (5 * dp), 2 * dp, inks.danger, 4 * dp, 3 * dp)
        val back = tip - along * (7 * dp)
        shape(listOf(tip, back + along.sideways() * (4 * dp), back - along.sideways() * (4 * dp)), inks.danger)
    }

    /** Only when there are two or more, and beside the figure if there is space. */
    private fun number(enemy: PlanEnemy, pose: Pose) = with(scope) {
        val spot = layout.dead.firstOrNull { it.enemy.id == enemy.id } ?: return@with
        if (layout.dead.size < 2) return@with
        if (spot.number == null) {
            return@with letter(text, enemy.label, pose.at, if (enemy.awake) inks.paper else inks.danger, size = if (pose.radius < 6.5f * dp) 9 else 11, alpha = pose.alpha)
        }
        val at = pose.at + (spot.number - spot.at)
        letter(text, enemy.label, at, inks.floor, alpha = pose.alpha, halo = haloStroke(4 * dp))
        letter(text, enemy.label, at, inks.danger, alpha = pose.alpha)
    }
}

private fun DrawScope.letter(
    text: TextMeasurer,
    letter: String,
    at: Offset,
    color: Color,
    size: Int = 11,
    alpha: Float = 1f,
    halo: Stroke? = null,
) {
    val style = TextStyle(fontSize = size.sp, fontWeight = FontWeight.Bold)
    val drawn = text.measure(letter, style)
    drawText(drawn, color, at - Offset(drawn.size.width / 2f, drawn.size.height / 2f), alpha, drawStyle = halo ?: Fill)
}

/** A blot with splashes around it. [wet] is how far it has soaked in. */
private fun DrawScope.stain(stain: Stain, at: Offset, square: Float, wet: Float, inks: Inks) {
    val hand = Hand(stain.seed * 7 + 1)
    val radius = stain.size * square * wet
    blot(hand, ring(at, radius, 12), inks.danger, 0.5f, 2 * density)
    repeat(6) {
        val angle = hand.share() * 6.3f
        val out = radius * (1.1f + hand.share() * 0.9f)
        drawCircle(inks.danger, (1 + hand.share() * 2) * wet * density, at + Offset(cos(angle), sin(angle)) * out, 0.6f)
    }
}

/** A line of the grid that walls can be on. */
private data class WallLine(val level: Boolean, val at: Int)

private fun WallSpot.edge(): Pair<WallLine, Int> = when (side) {
    Side.TOP -> WallLine(true, y) to x
    Side.BOTTOM -> WallLine(true, y + 1) to x
    Side.LEFT -> WallLine(false, x) to y
    Side.RIGHT -> WallLine(false, x + 1) to y
}
