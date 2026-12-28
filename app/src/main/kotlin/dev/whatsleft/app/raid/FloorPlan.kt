package dev.whatsleft.app.raid

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.whatsleft.app.R
import dev.whatsleft.model.WallSpot
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** What was painted last into one of the layers that are kept from turn to turn. */
private class Canvas(val layer: GraphicsLayer) {
    var of: Any? = null
}

/** Everything about the plan that stands still. While it is the same, so is the picture. */
private fun PlanView.still(size: Size, area: Rect) = listOf(size, area, width, height, rooms.map { Triple(it.type, it.area, it.search) }, ways.map { it.spot to it.look }, below)

/**
 * The building from above, at night. [now] is the moment of [motion] to show. It is only read while drawing, so a frame
 * draws the light and the people again and nothing else: the building itself is painted once, and again only when
 * something in it changes. [top] and [bottom] stay free of the building. [pack] is where loot goes, from the corner of the plan.
 */
@Composable
fun FloorPlan(
    plan: PlanView, traces: Traces, motion: Motion?, now: () -> Int, modifier: Modifier = Modifier, top: Dp = 0.dp, bottom: Dp = 0.dp,
    chosen: Pick? = null, pack: () -> Offset? = { null }, onPick: (Pick) -> Unit = {},
) {
    // Enough for every name in every size the layout tries, so a tap measures almost nothing.
    val text = rememberTextMeasurer(cacheSize = 128)
    val resources = LocalResources.current
    val album = remember(resources) { Album(resources) }
    val here = plan.rooms.first { it.here }.name
    val spilled = remember { mutableMapOf<Pair<Stain, Size>, Offset>() }
    // Taps are worked out from the layout that was drawn last.
    val drawn = remember { arrayOfNulls<PlanLayout>(1) }
    val picked by rememberUpdatedState(onPick)
    // Only read while drawing, so that choosing something paints nothing again.
    val ringed by rememberUpdatedState(chosen)
    val arts = listOf(rememberGraphicsLayer(), rememberGraphicsLayer()).let { layers -> remember(layers) { layers.map(::Canvas) } }
    val sky = rememberGraphicsLayer().let { layer -> remember(layer) { Canvas(layer) } }
    Spacer(
        modifier.pointerInput(Unit) { detectTapGestures { at -> drawn[0]?.pickAt(at)?.let(picked) } }.graphicsLayer().semantics { contentDescription = when (plan.fate) {
        Fate.INSIDE -> "Floor plan. You are in the $here." + plan.marks.joinToString("") { " ${it.name}: ${it.where}." }
        Fate.OUT -> "Floor plan. You got out."
        Fate.DEAD -> "Floor plan. You lie in the $here, in the dark."
    } }.drawWithCache {
            val measure = Measure { name, size -> text.measure(name, nameStyle(size)).size.let { Size(it.width.toFloat(), it.height.toFloat()) } }
            val area = Rect(0f, top.toPx(), size.width, size.height - bottom.toPx())
            val whole = IntSize(size.width.toInt(), size.height.toInt())
            fun layout(plan: PlanView) = PlanLayout(plan, area, density, measure)
            fun Canvas.paint(what: Any, draw: DrawScope.() -> Unit) {
                if (of == what) return
                of = what
                // Kept as one picture, so that showing it again costs next to nothing.
                layer.compositingStrategy = CompositingStrategy.Offscreen
                layer.record(this@drawWithCache, layoutDirection, whole) { draw() }
            }
            val layout = layout(plan)
            drawn[0] = layout
            val layoutBefore = if (motion == null || motion.before == plan) layout else layout(motion.before)
            val stills = listOf(motion?.before ?: plan, plan).map { it.still(size, area) }
            fun art(index: Int, layout: PlanLayout, plan: PlanView): GraphicsLayer {
                val canvas = arts.firstOrNull { it.of == stills[index] } ?: arts.first { it.of != stills[1 - index] }
                canvas.paint(stills[index]) { RoomArt(this, layout).paint(plan) }
                return canvas.layer
            }
            val before = art(0, layoutBefore, motion?.before ?: plan)
            val after = art(1, layout, plan)
            sky.paint(size) { clouds() }
            fun place(stain: Stain) = spilled.getOrPut(stain to size) {
                val then = if (stain.plan == plan) layout else if (stain.plan == motion?.before) layoutBefore else layout(stain.plan)
                val target = then.dead.firstOrNull { it.enemy.id == stain.enemy }
                // On the far side of whoever was hit.
                if (target == null) then.survivor.first + Offset(0.15f, 0.25f) * then.square else target.at + (target.at - then.survivor.first).unit() * (target.radius * 0.6f)
            }
            val stains = traces.stains.map { it to place(it) }
            val dry = obtainGraphicsLayer().apply {
                val old = motion?.tracesBefore?.stains?.size ?: stains.size
                record(this@drawWithCache, layoutDirection, whole) { for ((stain, at) in stains.take(old)) if (stain.plan.below == plan.below) stain(stain, at, layout.square, 1f) }
            }
            val stage = Stage(layoutBefore, layout, traces, motion, density)
            val light = Light(motion?.before ?: plan, plan, motion?.opened, stage)
            onDrawBehind { Cast(this, text, layoutBefore, layout, stage, light, inks, album, ringed).draw(before, after, sky.layer, dry, stains, motion, now(), pack()) }
        },
    )
}

/** The dark over everything, with clouds in it. */
private fun DrawScope.clouds() {
    drawRect(Color(0xFF0D1018))
    val hand = Hand(3)
    repeat(26) { index ->
        pool(hand.pointIn(Rect(Offset.Zero, size)), (40 + hand.share() * 90) * density, if (index % 2 == 1) Color(0xFF46546C) else Color(0xFF040509), 0.3f)
    }
}

/** Where the light of the lamp falls at one moment. It is worked out again only when the survivor has moved. */
private class Light(before: PlanView, private val after: PlanView, private val opened: WallSpot?, private val stage: Stage) {
    private val shadeBefore = Shade(before)
    private val shadeAfter = if (before.still(Size.Zero, Rect.Zero) == after.still(Size.Zero, Rect.Zero)) shadeBefore else Shade(after)
    private var last: Any? = null
    private var beams: List<List<Offset>> = emptyList()

    /** Those to where nobody has been. */
    var doors: List<Wall> = emptyList()
        private set

    /** One shape for each point of the lamp, in squares. Together they have soft edges. */
    fun at(from: Offset, now: Int): List<List<Offset>> {
        val inside = now >= stage.crossing
        val soaked = if (inside) stage.soaked(now) else 0f
        val key = Triple(from, inside, soaked)
        if (key != last) {
            last = key
            // The room behind a door that was just opened comes out of the dark, and not all at once.
            val door = opened?.opening()?.takeIf { inside && soaked < 1f }
            val shade = if (inside) shadeAfter else shadeBefore
            beams = LAMP.map { shift -> beam(from + shift, if (door == null) shade else shade.with(door)) { if (it == door) PEEK + soaked * 9 else PEEK } }
            doors = shade.curtains
        }
        return beams
    }

    companion object {
        /** How far light falls into a room nobody has seen, in squares. */
        const val PEEK = 1.6f

        private val LAMP = listOf(Offset(0f, 0f), Offset(0.07f, 0.02f), Offset(-0.02f, 0.07f), Offset(-0.07f, -0.02f), Offset(0.02f, -0.07f))
    }
}

private fun nameStyle(size: Int, bold: Boolean = false) = TextStyle(
    fontSize = size.sp,
    lineHeight = size.sp,
    fontFamily = Newsreader,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
    fontStyle = if (bold) FontStyle.Normal else FontStyle.Italic,
    textAlign = TextAlign.Center,
)

/** Everybody on the plan and the light they carry, at one moment. */
private class Cast(
    private val scope: DrawScope,
    private val text: TextMeasurer,
    private val layoutBefore: PlanLayout,
    private val layout: PlanLayout,
    private val stage: Stage,
    private val light: Light,
    private val inks: Inks,
    private val album: Album,
    private val chosen: Pick?,
) {
    private val dp = scope.density

    fun draw(before: GraphicsLayer, after: GraphicsLayer, sky: GraphicsLayer, dry: GraphicsLayer, stains: List<Pair<Stain, Offset>>, motion: Motion?, now: Int, pack: Offset?) {
        val shaken = stage.shake(now)
        // The dark reaches past the edge, so that shaking never shows what is behind it.
        scope.drawLayer(sky)
        scope.translate(shaken.x, shaken.y) { drawAll(before, after, sky, dry, stains, motion, now) }
        stage.loot(now)?.let { (loot, up, away) -> loot(loot, up, away, pack) }
    }

    private fun drawAll(before: GraphicsLayer, after: GraphicsLayer, sky: GraphicsLayer, dry: GraphicsLayer, stains: List<Pair<Stain, Offset>>, motion: Motion?, now: Int) {
        val still = motion == null || now >= motion.busy
        val survivor = stage.survivor(now)
        val soaked = stage.soaked(now)
        soak(before, after, motion?.opened, soaked)
        scope.drawLayer(dry)
        val old = motion?.tracesBefore?.stains?.size ?: stains.size
        val wet = stage.stained(stains.size, now)
        for (index in old until stains.size) if (wet[index] > 0f && stains[index].first.plan.below == layout.below) stains[index].let { (stain, at) -> scope.stain(stain, at, layout.square, wet[index]) }
        for (print in stage.prints) print(print, now)
        val dead = stage.dead(now)
        for ((enemy, pose) in dead) scope.deadFigure(pose, enemy)
        night(sky, survivor.at, soaked, now)
        for ((dread, share) in stage.dread(now)) edge(dread, share)
        stage.fire(now)?.let { (room, passed) -> fire(layout.screen(room), passed) }
        for ((ripple, at) in stage.ripples(now)) ripple(ripple, at, now)
        (if (now < stage.crossing) layoutBefore else layout).run {
            names.forEach(::name)
            alarms.forEach(::alarm)
            marks.forEach { mark(it, letterRadius) }
        }
        if (still) {
            layout.dead.forEach(::heading)
            layout.lures.forEach(::lure)
            choice(survivor.at)
        }
        val fallen = stage.night(now)
        scope.survivorFigure(survivor.copy(alpha = survivor.alpha * (1 - fallen)), layout.outfit)
        scope.fallenFigure(survivor.copy(alpha = survivor.alpha * fallen), layout.outfit)
        stage.search(now)?.let { (at, passed) -> dig(at, passed) }
        if (motion != null && motion.working && motion.digs.isEmpty() && now < motion.strokes.last().end) turns(survivor, motion.strokes.size, motion.drawn(now))
        if (still) for (letter in layout.letters) badge(letter.label, letter.at, layout.letterRadius, if (chosen == Pick.Way(letter.way)) Look.lamp else Look.paper, Look.ink)
        for ((enemy, pose) in dead) number(enemy, pose)
        stage.slashes(now).forEach(::slash)
        stage.rising(now).forEach(::rise)
    }

    /** The dark, with the rooms that have been seen dim in it, and the light of the lamp cut out of it. */
    private fun night(sky: GraphicsLayer, at: Offset, soaked: Float, now: Int) = with(scope) {
        val squares = (at - layout.corner) / layout.square
        val beams = light.at(squares, now).map { beam -> Path().apply { beam.forEachIndexed { index, to -> (layout.corner + to * layout.square).let { if (index == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } } }
        val reach = REACH * layout.square * stage.lampSize(now)
        val lit = stage.light(now)
        val canvas = drawContext.canvas
        canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { alpha = NOON + (DARK - NOON) * layout.dusk })
        drawLayer(sky)
        val old = layoutBefore.rooms.map { it.area }
        for (room in layout.rooms) {
            val share = if (room.area in old) 1f else if (now < stage.crossing) 0f else soaked
            if (share <= 0f) continue
            val area = layout.screen(room.area).inflate(RoomArt.THICK * layout.square)
            val dim = listOf(Color.Black.copy(alpha = 0.52f * share), Color.Black.copy(alpha = 0.3f * share))
            drawRect(Brush.radialGradient(dim, area.center, maxOf(area.width, area.height) * 0.75f), area.topLeft, area.size, blendMode = BlendMode.DstOut)
        }
        // Each point of the lamp takes away its part of the dark, and where all of them shine almost nothing is left.
        fun part(share: Float) = Color.Black.copy(alpha = 1 - (1 - share * lit).pow(1f / beams.size))
        val glow = Brush.radialGradient(0f to part(0.99f), 0.45f to part(0.94f), 0.75f to part(0.5f), 1f to part(0f), center = at, radius = reach)
        // The rooms that light can be in, and the lit side of their walls.
        val seen = Path().apply { for (room in (if (now < stage.crossing) layoutBefore else layout).rooms) addRect(layout.screen(room.area).inflate(RoomArt.THICK * layout.square)) }
        if (lit > 0f) {
            clipPath(seen) { for (beam in beams) drawPath(beam, glow, blendMode = BlendMode.DstOut) }
            // Behind a door to an unseen room it soon fades out, and never shows more than bare floor.
            clipPath(seen, ClipOp.Difference) {
                for (door in light.doors) {
                    val middle = layout.corner + between(door.from, door.to, 0.5f) * layout.square
                    val spill = Brush.radialGradient(0.2f to part(0.42f), 1f to part(0f), center = middle, radius = Light.PEEK * layout.square)
                    for (beam in beams) drawPath(beam, spill, blendMode = BlendMode.DstOut)
                }
            }
        }
        canvas.restore()
        if (lit <= 0f) return@with
        val warm = Brush.radialGradient(0f to Color(0x8CFFC45C), 0.5f to Color(0x42F4A03C), 1f to Color(0x00F4963C), center = at, radius = reach)
        drawPath(beams[0], warm, lit, blendMode = BlendMode.Softlight)
        clipPath(seen) { drawPath(beams[0], warm, lit * 0.35f) }
    }

    /** A ring that fills around what is being searched, and a little dust. */
    private fun dig(at: Offset, passed: Float) = with(scope) {
        val radius = layout.square * (0.42f + 0.06f * sin(passed * 4 * PI.toFloat()))
        val area = Rect(at, radius)
        drawCircle(Color.Black, radius, at, 0.35f, Stroke(5 * dp))
        drawArc(FOUND, -90f, 360 * passed, false, area.topLeft, area.size, 0.95f, Stroke(3 * dp, cap = StrokeCap.Round))
        val hand = Hand(5 + (passed * 9).toInt())
        repeat(5) {
            val spot = at + Offset(hand.off(0.45f), hand.off(0.35f)) * layout.square
            drawCircle(DUST, (1 + hand.share() * 2.2f) * dp, spot, 0.55f)
        }
    }

    /** A dotted line to the chosen way, or a ring around the chosen one of the dead. */
    private fun choice(from: Offset) = with(scope) {
        when (chosen) {
            is Pick.Way -> layout.letters.firstOrNull { it.way == chosen.id }?.let { letter ->
                fun dots(width: Float, color: Color) =
                    drawLine(color, from, letter.at, width * dp, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(0.1f, 10 * dp)))
                // Dark around the yellow, which is lost on a lit floor otherwise.
                dots(6.5f, Look.ink)
                dots(4f, Look.lamp)
            }
            is Pick.Dead -> layout.dead.firstOrNull { it.enemy.id == chosen.id }?.let { dead ->
                drawCircle(Look.alarm, dead.radius * 1.45f, dead.at, style = Stroke(2.5f * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7 * dp, 5 * dp))))
            }
            else -> {}
        }
    }

    private fun badge(label: String, at: Offset, radius: Float, back: Color, front: Color, alpha: Float = 1f) = with(scope) {
        drawCircle(Color.Black, radius * 1.05f, at + Offset(1f, 3f) * dp, 0.45f * alpha)
        drawCircle(back, radius, at, alpha)
        drawCircle(Look.night, radius, at, alpha, Stroke(2 * dp))
        letter(text, label, at, front, size = radius * 1.07f, alpha = alpha)
    }

    /** Something here is rigged to make noise. */
    private fun lure(at: Offset) = with(scope) {
        val side = layout.square * 0.55f
        val image = album[R.drawable.icon_duct_tape]
        val corner = at - Offset(side, side) / 2f
        drawCircle(Look.lamp, side * 0.62f, at, 0.9f, Stroke(2 * dp))
        drawImage(image, dstOffset = IntOffset(corner.x.toInt(), corner.y.toInt()), dstSize = IntSize(side.toInt(), side.toInt()), filterQuality = FilterQuality.High)
    }

    /** Yellow, because it is worth finding. A broken ring means that nobody has seen it yet. */
    private fun mark(spot: MarkSpot, radius: Float) = with(scope) {
        val side = radius * 1.7f
        val corner = spot.at - Offset(side, side) / 2f
        val alpha = if (spot.sure) 1f else 0.8f
        drawCircle(Brush.radialGradient(listOf(Look.lamp.copy(alpha = 0.4f * alpha), Color.Transparent), spot.at, radius * 2), radius * 2, spot.at)
        drawCircle(Look.night, radius * 1.05f, spot.at, alpha)
        drawImage(album[spot.mark.picture], dstOffset = IntOffset(corner.x.toInt(), corner.y.toInt()), dstSize = IntSize(side.toInt(), side.toInt()), alpha = alpha, filterQuality = FilterQuality.High)
        drawCircle(Look.lamp, radius * 1.05f, spot.at, style = Stroke((if (spot.mark.pick != null && chosen == spot.mark.pick) 3.5f else 2f) * dp, pathEffect = if (spot.sure) null else PathEffect.dashPathEffect(floatArrayOf(4 * dp, 4 * dp))))
    }

    private fun name(name: NameSpot) = with(scope) {
        val style = nameStyle(name.size).copy(shadow = Shadow(Color.Black, Offset(0f, 1f) * dp, 7 * dp))
        drawText(text.measure(name.text, style), Look.paper, name.area.topLeft, alpha = 0.85f)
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
        spot.alarm.turns?.let { letter(text, "$it", spot.number, inks.danger, size = 14 * dp) }
    }

    /** The noise has drawn others, and red creeps in from the edge of the map. */
    private fun edge(dread: Dread, share: Float) = with(scope) {
        if (dread == Dread.CALM || share <= 0f) return@with
        val color = inks.danger
        val area = Rect(Offset.Zero, size)
        val deep = 64 * dp
        val colors = listOf(color.copy(alpha = if (dread == Dread.SWARM) 0.42f else 0.2f), color.copy(alpha = 0f))
        drawRect(Brush.verticalGradient(colors, area.top, area.top + deep), area.topLeft, Size(area.width, deep), share)
        drawRect(Brush.verticalGradient(colors, area.bottom, area.bottom - deep), Offset(area.left, area.bottom - deep), Size(area.width, deep), share)
        drawRect(Brush.horizontalGradient(colors, area.left, area.left + deep), area.topLeft, Size(deep, area.height), share)
        drawRect(Brush.horizontalGradient(colors, area.right, area.right - deep), Offset(area.right - deep, area.top), Size(deep, area.height), share)
    }

    /** Bright at once, and then it dies down. A little of it comes out through the doors. */
    private fun fire(area: Rect, passed: Float) = with(scope) {
        val left = 1 - passed
        val glow = maxOf(area.width, area.height) * (0.75f + 0.35f * passed)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFF9A3C).copy(alpha = 0.7f * left), Color.Transparent), area.center, glow), glow, area.center)
        inside(area) {
            drawRect(Color(0xFFFFE9B0), area.topLeft, area.size, alpha = left * left)
            val hand = Hand(17)
            repeat(14) { index ->
                val at = area.topLeft + Offset(hand.share() * area.width, hand.share() * area.height)
                val size = (0.35f + hand.share() * 0.5f) * layout.square * (0.5f + sqrt(passed))
                drawCircle(if (index % 3 == 0) Color(0xFFFFD27A) else if (index % 3 == 1) Color(0xFFF27A2A) else Color(0xFF3A2A22), size, at, alpha = 0.75f * left)
            }
        }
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
        val from = stage.source(loot) - Offset(0f, (12 + 40 * (up * 2.2f).coerceAtMost(1f)) * dp)
        val least = wide / 2 + 8 * dp
        // Slow at first, like something that falls.
        val middle = between(from, pack ?: from, away * away).let { it.copy(x = it.x.coerceIn(least, maxOf(size.width - least, least))) }
        val alpha = (up * 5).coerceAtMost(1f) * (1 - (if (pack == null) 1f else 0.5f) * away * away)
        val corner = middle - Offset(wide / 2, side / 2)
        val words = corner + Offset(side + 6 * dp, (side - drawn.size.height) / 2)
        val card = Rect(corner, Size(wide, side)).inflate(7 * dp)
        drawRoundRect(Look.night, card.topLeft, card.size, CornerRadius(12 * dp), alpha = 0.88f * alpha)
        Art.of(loot.item)?.let { picture ->
            val image = album[picture]
            drawImage(image, dstOffset = IntOffset(corner.x.toInt(), corner.y.toInt()), dstSize = IntSize(side.toInt(), side.toInt()), alpha = alpha, filterQuality = FilterQuality.High)
        }
        drawText(drawn, FOUND, words, alpha, drawStyle = Fill)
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
        val FOUND = Color(0xFFFFD27A)
        val DUST = Color(0xFFF0E1BE)

        /** How far a strong lamp shines, in squares. */
        const val REACH = 5.6f

        /** How dark it is where nobody has been, early in the day and at night. */
        const val NOON = 0.84f
        const val DARK = 0.955f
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
        }) { drawOval(Look.ink, Offset(-3.4f, -1.7f) * dp, Size(6.8f, 3.4f) * dp, alpha = 0.45f * (1 - age)) }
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

    private fun number(enemy: PlanEnemy, pose: Pose) {
        val spot = layout.dead.firstOrNull { it.enemy.id == enemy.id } ?: return
        badge(enemy.label, pose.at + (spot.number - spot.at), layout.numberRadius, Look.danger, Color.White, pose.alpha)
    }
}

/** [size] is in pixels, because the badge around it does not grow with the letters of the phone. */
private fun DrawScope.letter(text: TextMeasurer, letter: String, at: Offset, color: Color, size: Float, alpha: Float = 1f) {
    val drawn = text.measure(letter, TextStyle(fontSize = size.toSp(), fontWeight = FontWeight.Bold))
    drawText(drawn, color, at - Offset(drawn.size.width / 2f, drawn.size.height / 2f), alpha)
}

private val BLOOD = Color(0xFF78140C)

/** A blot with splashes around it. [wet] is how far it has soaked in. */
private fun DrawScope.stain(stain: Stain, at: Offset, square: Float, wet: Float) {
    val hand = Hand(stain.seed * 7 + 1)
    val radius = stain.size * square * wet
    repeat(16) { index ->
        val angle = hand.share() * 6.3f
        val out = hand.share() * radius * if (index < 5) 0.4f else 1.6f
        val long = if (index < 5) radius * 0.55f else (0.04f + hand.share() * 0.06f) * square * wet
        val middle = at + Offset(cos(angle), sin(angle)) * out
        withTransform({ rotate(angle * 180 / PI.toFloat(), middle) }) { drawOval(BLOOD, middle - Offset(long, long * 0.75f), Size(long, long * 0.75f) * 2f, alpha = 0.62f) }
    }
}
