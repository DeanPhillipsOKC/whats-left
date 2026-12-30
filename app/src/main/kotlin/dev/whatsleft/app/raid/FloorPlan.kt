package dev.whatsleft.app.raid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.whatsleft.app.R
import dev.whatsleft.app.people.Gallery
import dev.whatsleft.app.people.person
import dev.whatsleft.app.people.portrait
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Place
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.WallSpot
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.launch

/** What was painted last into one of the layers that are kept from turn to turn. */
private class Canvas(val layer: GraphicsLayer) {
    var of: Any? = null
}

/** Everything about the plan that stands still. While it is the same, so is the picture. */
private fun PlanView.still(square: Float) = listOf(square, width, height, rooms.map { listOf(it.type, it.area, it.search, it.furniture) }, ways.map { it.spot to it.look }, below)

/** How the map is looked at, and what it answers to a finger. */
internal class MapUse(
    /** Everywhere on the floor that can be walked to, also when it takes longer. */
    val floor: () -> Set<Place> = { emptySet() },
    /** Every place to walk to, with the actions it takes. Only asked for when it is needed. */
    val reach: () -> Set<Place>,
    val onPick: (Pick) -> Unit,
    val onWalk: (Place) -> Unit,
    /** For somebody who can't see the map: what is on it, and the way to choose it. */
    val spoken: List<Pair<String, Pick>> = emptyList(),
)

/**
 * The building from above, at night, from close by or [whole]. [now] is the moment of [motion] to show. It is only read while drawing, so a
 * frame draws the light and the people again and nothing else: the building itself is painted once, and again only when something in it
 * changes. [top] and [bottom] stay free of the building where they can. [fights] shows how far everybody gets. [pack] is where loot goes,
 * from the corner of the plan.
 */
@Composable
internal fun FloorPlan(
    plan: PlanView, traces: Traces, motion: Motion?, now: () -> Int, use: MapUse, modifier: Modifier = Modifier, top: Dp = 0.dp, bottom: Dp = 0.dp,
    chosen: Pick? = null, fights: Boolean = false, whole: Boolean = false, pack: () -> Offset? = { null },
    calls: Map<SurvivorId, String> = emptyMap(),
) {
    val text = rememberTextMeasurer(cacheSize = 64)
    val resources = LocalResources.current
    val album = remember(resources) { Album(resources) }
    val gallery = remember { Gallery() }
    val here = plan.rooms.first { it.here }.name
    // Taps are worked out from the picture that was drawn last.
    val seen = remember { arrayOfNulls<View>(1) }
    val used by rememberUpdatedState(use)
    // Only read while drawing, so that choosing something paints nothing again.
    val ringed by rememberUpdatedState(chosen)
    val closeness by animateFloatAsState(if (whole) 0f else 1f, tween(260), label = "zoom")
    val beat = if (plan.enemies.any { it.bites != null }) rememberInfiniteTransition(label = "bite").animateFloat(0f, 1f, infiniteRepeatable(tween(620), RepeatMode.Reverse), label = "bite") else null
    val arts = listOf(rememberGraphicsLayer(), rememberGraphicsLayer()).let { layers -> remember(layers) { layers.map(::Canvas) } }
    val sky = rememberGraphicsLayer().let { layer -> remember(layer) { Canvas(layer) } }
    // A finger drags the map, and whatever changes next brings it back.
    val pan = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val hand = rememberCoroutineScope()
    LaunchedEffect(plan, chosen, whole) { pan.animateTo(Offset.Zero, tween(260)) }
    val spilled = rememberGraphicsLayer().let { layer -> remember(layer) { Canvas(layer) } }
    val floor = rememberGraphicsLayer().let { layer -> remember(layer) { Canvas(layer) } }
    val sight = remember { arrayOfNulls<Pair<Any, Shade>>(2) }
    Spacer(
        modifier.pointerInput(Unit) {
            detectTapGestures { at ->
                when (val tap = seen[0]?.tapAt(at, used.reach(), used.floor())) {
                    is Tap.Choose -> used.onPick(tap.pick)
                    is Tap.Walk -> used.onWalk(tap.to)
                    null -> {}
                }
            }
        }.pointerInput(Unit) {
            detectDragGestures { change, by ->
                change.consume()
                seen[0]?.let { view -> hand.launch { pan.snapTo(view.held(pan.value - by)) } }
            }
        }.graphicsLayer().semantics {
            contentDescription = when (plan.fate) {
                Fate.INSIDE -> "Floor plan. You are in the $here." + plan.marks.joinToString("") { " ${it.name}: ${it.where}." }
                Fate.OUT -> "Floor plan. You got out."
                Fate.DEAD -> "Floor plan. You lie in the $here, in the dark."
            }
            customActions = use.spoken.map { (name, pick) -> CustomAccessibilityAction(name) { used.onPick(pick); true } }
        }.drawWithCache {
            val area = Rect(0f, top.toPx(), size.width, size.height - bottom.toPx())
            val square = size.width / Camera.ACROSS
            fun Canvas.paint(what: Any, whole: IntSize, grain: Float = 1f, draw: DrawScope.() -> Unit) {
                if (of == what) return
                of = what
                // Kept as one picture, so that showing it again costs next to nothing.
                layer.compositingStrategy = CompositingStrategy.Offscreen
                layer.record(this@drawWithCache, layoutDirection, whole) { scale(grain, grain, Offset.Zero) { draw() } }
            }
            val old = motion?.before ?: plan
            val layout = PlanLayout(plan, square, density)
            val layoutBefore = if (old == plan) layout else PlanLayout(old, square, density)
            // The pictures of a large building are a little coarser, so that they never take too much memory.
            val grain = minOf(1f, MOST_PIXELS / maxOf(layout.size.width, layout.size.height))
            val pixels = IntSize((layout.size.width * grain).toInt(), (layout.size.height * grain).toInt())
            val stills = listOf(old, plan).map { it.still(square) }
            fun art(index: Int, layout: PlanLayout, plan: PlanView): GraphicsLayer {
                val canvas = arts.firstOrNull { it.of == stills[index] } ?: arts.first { it.of != stills[1 - index] }
                canvas.paint(stills[index], pixels, grain) { RoomArt(this, layout).paint(plan) }
                return canvas.layer
            }
            fun shade(plan: PlanView, key: Any): Shade = sight.firstOrNull { it?.first == key }?.second ?: Shade(plan).also { made ->
                sight[1] = sight[0]
                sight[0] = key to made
            }
            val before = art(0, layoutBefore, old)
            val after = art(1, layout, plan)
            sky.paint(size, IntSize(size.width.toInt(), size.height.toInt())) { clouds() }
            val dry = traces.stains.take(motion?.tracesBefore?.stains?.size ?: traces.stains.size).filter { it.spot.below == plan.below }
            spilled.paint(dry to square, pixels, grain) { for (stain in dry) stain(stain, layout.at(stain.spot.at), square, 1f) }
            // How far everybody gets in this turn. It matters when time does.
            val near = if (fights && plan.fate == Fate.INSIDE) use.reach().filter { it.below == plan.below } else emptyList()
            floor.paint(near to square, pixels, grain) {
                // Nobody knows the floor of a room that they haven't seen.
                val rooms = Path().apply { for (room in plan.rooms) addRect(layout.screen(room.area)) }
                clipPath(rooms) {
                    // One shape with an edge around it. What is painted later replaces what is under it, so nothing adds up.
                    for ((color, less) in listOf(EDGE to 0f, REACHED to 2.2f * density)) for (at in near) drawCircle(color, square * 0.21f - less, layout.at(at.squares()), blendMode = BlendMode.Src)
                }
            }
            val stage = Stage(old, plan, motion, Scale(layout.corner, square, density))
            val shades = shade(old, stills[0]) to shade(plan, stills[1])
            val lights = (old.people + plan.people).map { it.id }.distinct().associateWith { Light(layout, shades.first, shades.second, motion?.opened, stage) }
            val camera = Camera(layout.size, area)
            val middles = layoutBefore.middle(area) to layout.middle(area)
            val view = View(layout, camera, { middles.second + pan.value }, fights) { closeness }
            seen[0] = view
            val art = Pictures(before, after, sky.layer, spilled.layer, floor.layer, near.isNotEmpty(), grain)
            onDrawBehind { Cast(this, text, plan, traces, layoutBefore, layout, stage, lights, inks, album, gallery, ringed, camera, closeness, beat?.value ?: 0f, calls) { now -> stage.focus(now, middles.first, middles.second) + pan.value }.draw(art, motion, now(), pack()) }
        },
    )
}

/** Where somebody gets to in this turn. It is pale, so that nobody takes it for the light of a lamp. */
private val REACHED = Color(0x66F4F1EA)
private val EDGE = Color(0xF2FFFFFF)

/** The longest side of a picture that is kept. */
private const val MOST_PIXELS = 2_800f

/** The picture as it is on the screen while nothing moves. */
private class View(private val layout: PlanLayout, private val camera: Camera, private val around: () -> Offset, private val fights: Boolean, private val closeness: () -> Float) {
    /** As far as the map can be dragged like this. The middle of the screen stays inside the building. */
    fun held(pan: Offset): Offset = (around() + pan).within(layout.whole) - around()

    fun tapAt(at: Offset, reach: Set<Place>, floor: Set<Place>): Tap? = camera.corner(around(), closeness()).let { corner -> camera.pointers(layout, corner, closeness()) }
        .minByOrNull { (it.at - at).getDistance() }?.takeIf { (it.at - at).getDistance() < TOUCH * layout.letterRadius }?.let { Tap.Choose(Pick.Dead(it.id)) } ?: tapOn(at, reach, floor)

    private fun tapOn(at: Offset, reach: Set<Place>, floor: Set<Place>): Tap? = camera.zoom(closeness()).let { zoom -> layout.tapAt((at - camera.corner(around(), closeness())) / zoom, reach, zoom, floor.ifEmpty { reach }, fights) }
}

/** A sign at the edge of the map for one of the dead who is awake, but farther away than the map shows. */
internal class Pointer(val id: EnemyId, val at: Offset, val way: Offset)

/** Each as near as possible to where its line leaves the map, but not over another one or over anybody. */
internal fun Camera.pointers(layout: PlanLayout, corner: Offset, closeness: Float): List<Pointer> {
    val zoom = zoom(closeness)
    val edge = area.deflate(1.7f * SIGN * layout.letterRadius)
    val gap = 2.6f * SIGN * layout.letterRadius
    val bodies = layout.bodies.map { Rect(corner + it.topLeft * zoom, it.size * zoom).inflate(layout.letterRadius) }
    return layout.awake.fold(emptyList()) { placed, (id, body) ->
        val middle = corner + body.center * zoom
        if (area.contains(middle)) return@fold placed
        val at = middle.within(edge)
        val along = if (middle.x in edge.left..edge.right) Offset(gap / 2, 0f) else Offset(0f, gap / 2)
        val free = (0..SHIFTS).asSequence().flatMap { listOf(at + along * it.toFloat(), at - along * it.toFloat()) }.map { it.within(edge) }
            .firstOrNull { spot -> placed.none { (it.at - spot).getDistance() < gap * 0.95f } && bodies.none { it.contains(spot) } } ?: at
        placed + Pointer(id, free, (middle - free).unit())
    }
}

/** How large a sign is, in letters. */
private const val SIGN = 1.4f

/** So many half signs to either side at most. */
private const val SHIFTS = 12

/** A finger covers so much of a sign, in parts of a letter. */
private const val TOUCH = 1.8f

private class Pictures(val before: GraphicsLayer, val after: GraphicsLayer, val sky: GraphicsLayer, val dry: GraphicsLayer, val reach: GraphicsLayer, val hasReach: Boolean, val grain: Float)

/** The dark over everything, with clouds in it. */
private fun DrawScope.clouds() {
    drawRect(Color(0xFF0D1018))
    val hand = Hand(3)
    repeat(26) { index ->
        pool(hand.pointIn(Rect(Offset.Zero, size)), (40 + hand.share() * 90) * density, if (index % 2 == 1) Color(0xFF46546C) else Color(0xFF040509), 0.3f)
    }
}

/** Where the light of one lamp falls at one moment. It is worked out again only when whoever carries it has moved. */
private class Light(private val layout: PlanLayout, private val shadeBefore: Shade, private val shadeAfter: Shade, private val opened: WallSpot?, private val stage: Stage) {
    private var last: Any? = null
    private var beams: List<Path> = emptyList()

    /** Those to where nobody has been. */
    var doors: List<Wall> = emptyList()
        private set

    /** One shape for each point of the lamp. Together they have soft edges. */
    fun at(from: Offset, now: Int): List<Path> {
        val inside = now >= stage.crossing
        val soaked = if (inside) stage.soaked(now) else 0f
        val key = Triple(from, inside, soaked)
        if (key != last) {
            last = key
            // The room behind a door that was just opened comes out of the dark, and not all at once.
            val door = opened?.opening()?.takeIf { inside && soaked < 1f }
            val shade = if (inside) shadeAfter else shadeBefore
            beams = LAMP.map { shift -> beam(from + shift, if (door == null) shade else shade.with(door)) { if (it == door) PEEK + soaked * 9 else PEEK }.let(::shape) }
            doors = shade.curtains
        }
        return beams
    }

    private fun shape(corners: List<Offset>) = Path().apply { corners.forEachIndexed { index, to -> layout.at(to).let { if (index == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }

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
    private val plan: PlanView,
    private val traces: Traces,
    private val layoutBefore: PlanLayout,
    private val layout: PlanLayout,
    private val stage: Stage,
    /** One for everybody who carries a lamp. */
    private val lights: Map<SurvivorId, Light>,
    private val inks: Inks,
    private val album: Album,
    private val gallery: Gallery,
    private val chosen: Pick?,
    private val camera: Camera,
    private val closeness: Float,
    /** Goes from 0 to 1 and back. */
    private val beat: Float,
    /** What was called out just now. */
    private val calls: Map<SurvivorId, String>,
    private val focus: (Int) -> Offset,
) {
    private val dp = scope.density
    private val zoom = camera.zoom(closeness)

    /** Letters and badges stay large enough to read from far away. */
    private val signs = 0.62f + 0.38f * closeness
    private var corner = Offset.Zero

    /** On the screen, from the picture of the building. */
    private fun Offset.shown() = corner + this * zoom

    private fun DrawScope.building(draw: DrawScope.() -> Unit) = withTransform({
        translate(corner.x, corner.y)
        scale(zoom, zoom, Offset.Zero)
    }) { draw() }

    fun draw(art: Pictures, motion: Motion?, now: Int, pack: Offset?) {
        val survivor = stage.survivor(now)
        corner = camera.corner(focus(now), closeness)
        // The building goes on past the edge of the map, but nobody is ever under what lies around it. Only loot may leave it.
        val area = camera.area
        scope.clipRect(area.left, area.top, area.right, area.bottom) {
            // The dark reaches past the edge, so that shaking never shows what is behind it.
            drawLayer(art.sky)
            val shaken = stage.shake(now)
            translate(shaken.x, shaken.y) { drawAll(art, survivor, motion, now) }
        }
        for ((loot, up, away) in stage.loot(now)) loot(loot, (loot.from?.let(layout::at) ?: survivor.at).shown() - Offset(0f, loot.row * 44 * dp), up, away, pack)
    }

    private fun drawAll(art: Pictures, survivor: Pose, motion: Motion?, now: Int) {
        val still = motion == null || now >= motion.busy
        val soaked = stage.soaked(now)
        val dead = stage.dead(now)
        val stains = traces.stains
        scope.building {
            soak(art.before, art.after, motion?.opened, soaked, art.grain)
            kept(art.dry, art.grain)
            val wet = stage.stained(stains.size, now)
            for (index in (motion?.tracesBefore?.stains?.size ?: stains.size) until stains.size) {
                val stain = stains[index]
                if (wet[index] > 0f && stain.spot.below == plan.below) stain(stain, layout.at(stain.spot.at), layout.square, wet[index])
            }
            stage.swing(now)?.let { (swing, open) -> swing(swing, open) }
            for (print in stage.prints) print(print, now)
        }
        night(art.sky, soaked, now)
        for ((dread, share) in stage.dread(now)) edge(dread, share)
        stage.fire(now)?.let { (room, passed) -> scope.building { fire(layout.screen(room), passed) } }
        (if (now < stage.crossing) layoutBefore else layout).run {
            for (room in rooms) if (!room.here) name(room, screen(room.area))
            alarms.forEach(::alarm)
            marks.forEach { mark(it, letterRadius) }
        }
        if (still) {
            if (art.hasReach) scope.building { kept(art.reach, art.grain) }
            scope.building { for (enemy in plan.enemies) if (enemy.walks.isNotEmpty()) walk(enemy) }
            layout.lures.forEach(::lure)
            for (thing in plan.tall + plan.things.filter { it.pick == chosen && plan.tall.none { tall -> tall.pick == it.pick } }) tall(thing)
            for (letter in layout.letters) (chosen == Pick.Way(letter.way)).let { badge(letter.label, letter.at.shown(), layout.letterRadius * signs * if (it) 1.15f else 1f, if (it) Look.lamp else Look.paper, Look.ink) }
        }
        val people = stage.people(now)
        val waiting = stage.waiting(now)
        scope.building {
            for ((ripple, at) in stage.ripples(now)) ripple(ripple, at, now)
            if (still && plan.fate == Fate.INSIDE) ring(survivor, Color.White, Stroke(2.5f * dp))
            if (still) for ((enemy, pose) in dead) if (enemy.bites != null) bites(pose)
            if (still) for ((enemy, pose) in dead) if (chosen == Pick.Dead(enemy.id) || (chosen as? Pick.Throw)?.target == enemy.id) ring(pose, Look.alarm, Stroke(3 * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * dp, 4 * dp))))
            // Whoever stands lower on the screen is in front, and whoever lies on the floor is behind everybody.
            val living = people.map { (person, pose) -> person.figure to if (still && person.guards) pose.copy(reach = 1f) else pose } + listOfNotNull(waiting?.let { it.person.figure to it.pose })
            if (still && chosen == Pick.Somebody && waiting != null) ring(waiting.pose, Look.lamp, Stroke(3 * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6 * dp, 4 * dp))))
            val arrows = if (still) layout.bites.toMutableList() else mutableListOf()
            for ((figure, pose) in (dead.map { (enemy, pose) -> enemy.figure to pose } + living).sortedWith(compareBy({ (_, pose) -> pose.lies < 0.5f }, { (_, pose) -> pose.at.y }))) {
                if (pose.lies < 0.5f) arrows.filter { layout.covers(it, pose.at) }.forEach { bite(it.first, it.second) }
                arrows.removeAll { pose.lies < 0.5f && layout.covers(it, pose.at) }
                person(gallery, figure, pose.at + Offset(0f, PlanLayout.FEET * layout.square), PlanLayout.TALL * layout.square, pose.angle, pose.step, pose.busy, pose.lies, pose.alpha, pose.low)
            }
            if (still) for ((person, pose) in people) if (person.guards) guard(pose)
            for ((enemy, pose) in dead) health(enemy, pose)
            motion?.digs?.firstOrNull { now >= it.start && now < it.start + it.length }?.let { dig(it.at?.let(layout::at) ?: survivor.at, share(now, it.start, it.length)) }
            for ((from, to) in arrows) bite(from, to)
            stage.slashes(now).forEach { slash(it) }
            stage.flying(now)?.let { flying(it) }
            if (still) (chosen as? Pick.Throw)?.to?.let { landing(it) }
        }
        if (still && plan.fate == Fate.INSIDE) camera.pointers(layout, corner, closeness).forEach(::pointer)
        if (motion != null && motion.strokes.size > 1 && now < motion.strokes.last().end) turns(survivor, motion.strokes.size, motion.drawn(now))
        for ((enemy, pose) in dead) tag(enemy, pose)
        stage.rising(now).forEach(::rise)
        bubbles(people, now)
    }

    /** Over the head of whoever says it, or at the edge of the map on that side. Yours comes first, and nothing covers it. */
    private fun bubbles(people: List<PersonPose>, now: Int) = with(scope) {
        val placed = mutableListOf<Rect>()
        val edge = camera.area.deflate(6 * dp)
        for ((person, pose) in people.sortedBy { it.person.id != plan.you.id }) {
            val words = calls[person.id] ?: continue
            if (pose.alpha <= 0f) continue
            val drawn = text.measure(words, nameStyle(15, bold = true), constraints = Constraints(maxWidth = (190 * dp).toInt()))
            val size = Size(drawn.size.width + 18 * dp, drawn.size.height + 12 * dp)
            val head = pose.at.shown() - Offset(0f, (PlanLayout.TALL * layout.square * zoom) + 10 * dp)
            var corner = Offset((head.x - size.width / 2).coerceIn(edge.left, edge.right - size.width), (head.y - size.height).coerceIn(edge.top, edge.bottom - size.height))
            for (other in placed) if (Rect(corner, size).overlaps(other)) corner = corner.copy(y = if (other.top - size.height - 4 * dp >= edge.top) other.top - size.height - 4 * dp else other.bottom + 4 * dp)
            val card = Rect(corner, size)
            placed += card
            val color = if (person.id == plan.you.id) Look.lamp else Look.paper
            drawRoundRect(Look.night, card.topLeft - Offset(2 * dp, 2 * dp), Size(size.width + 4 * dp, size.height + 4 * dp), CornerRadius(13 * dp))
            drawRoundRect(color, card.topLeft, size, CornerRadius(11 * dp))
            val tip = head.x.coerceIn(card.left + 14 * dp, card.right - 14 * dp)
            if (card.bottom <= head.y + 1) drawPath(Path().apply { moveTo(tip - 6 * dp, card.bottom - 1); lineTo(tip + 6 * dp, card.bottom - 1); lineTo(tip, card.bottom + 8 * dp); close() }, color)
            drawText(drawn, Look.ink, card.topLeft + Offset(9 * dp, 6 * dp))
        }
    }

    /** A lamp: where it is, how far it shines, and how much of it is left. */
    private class Lamp(val at: Offset, val reach: Float, val lit: Float, val light: Light, val beams: List<Path>)

    /** From the feet of somebody to the middle of them. */
    private val up = Offset(0f, 0.25f * layout.square)

    /** Around their feet. */
    private fun DrawScope.ring(pose: Pose, color: Color, stroke: Stroke) {
        val size = Size(0.6f, 0.32f) * layout.square
        drawOval(color, pose.at + Offset(0f, PlanLayout.FEET * layout.square * 0.8f) - Offset(size.width, size.height) / 2f, size, 0.95f, stroke)
    }

    /** A picture of the building that was made before. */
    private fun DrawScope.kept(layer: GraphicsLayer, grain: Float) = scale(1 / grain, 1 / grain, Offset.Zero) { drawLayer(layer) }

    /** Where it will walk, and where it will stand then. */
    private fun DrawScope.walk(enemy: PlanEnemy) {
        val path = (listOf(enemy.at) + enemy.walks).map { layout.at(it.squares()) }
        val way = Path().apply { path.forEachIndexed { index, at -> if (index == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y) } }
        for ((color, wide) in listOf(Color(0xFF17181D) to 5f, WALKS to 2.8f)) {
            drawPath(way, color, 0.85f, Stroke(wide * dp, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 7 * dp))))
            drawCircle(color, layout.square * 0.13f, path.last(), 0.85f, Stroke((wide - 0.8f) * dp))
        }
    }

    /** Under the feet of one that is about to bite. The ring around the chosen one is wider and only a dashed line. */
    private fun DrawScope.bites(pose: Pose) {
        val size = Size(0.46f, 0.24f) * (layout.square * (1f + 0.06f * beat))
        val from = pose.at + Offset(0f, PlanLayout.FEET * layout.square * 0.8f) - Offset(size.width, size.height) / 2f
        drawOval(BITE, from, size)
        drawOval(Color.White, from, size, style = Stroke(2 * dp))
    }

    /** From the feet of whoever bites toward whoever is bitten. */
    private fun DrawScope.bite(from: Offset, to: Offset) {
        val along = (to - from).unit()
        val side = along.sideways()
        val long = layout.square * (0.13f + 0.015f * beat)
        val neck = to - along * long
        val thick = layout.square * 0.035f
        val arrow = Path().apply {
            for ((index, at) in listOf(from + side * thick, neck + side * thick, neck + side * (long * 0.75f), to, neck - side * (long * 0.75f), neck - side * thick, from - side * thick).withIndex()) if (index == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y)
            close()
        }
        drawPath(arrow, Color.White, style = Stroke(4 * dp, join = StrokeJoin.Round))
        drawPath(arrow, BITE)
    }

    /** Over its head, where nobody who stands in front of it or behind it has their face. */
    private fun DrawScope.health(enemy: PlanEnemy, pose: Pose) {
        val wide = layout.square * minOf(0.1f, 0.46f / enemy.most)
        val high = layout.square * 0.08f
        val start = pose.at + Offset(-enemy.most * wide / 2, (if (pose.lies > 0.5f) PlanLayout.FEET + 0.12f else PlanLayout.FEET - PlanLayout.TALL - 0.11f) * layout.square)
        drawRect(Color(0xFF17181D), start - Offset(dp, dp), Size(enemy.most * wide + dp, high + 2 * dp), pose.alpha)
        for (index in 0 until enemy.most) drawRect(if (index < enemy.health) Color(0xFFE4553C) else Color(0xFF4A4A50), start + Offset(index * wide, 0f), Size(wide - dp, high), pose.alpha)
    }

    /** It hasn't noticed anybody, or it sleeps. */
    private fun tag(enemy: PlanEnemy, pose: Pose) {
        val sign = if (enemy.mood == Mood.IDLE) "?" else if (enemy.mood == Mood.ASLEEP) "z" else return
        badge(sign, (pose.at + (if (pose.lies > 0.5f) Offset(0.28f * enemy.figure.falls, -0.16f) else Offset(0f, PlanLayout.FEET - PlanLayout.TALL - 0.25f)) * layout.square).shown(), 9.5f * dp * signs, Look.paper, Look.ink, pose.alpha)
    }

    /** Its head, and an arrow to where it is. */
    private fun pointer(pointer: Pointer) = with(scope) {
        val radius = layout.letterRadius * SIGN
        val side = pointer.way.sideways()
        val back = if (chosen == Pick.Dead(pointer.id)) Look.lamp else Look.alarm
        shape(listOf(pointer.at + pointer.way * (radius * 1.6f), pointer.at + pointer.way * (radius * 0.8f) + side * (radius * 0.7f), pointer.at + pointer.way * (radius * 0.8f) - side * (radius * 0.7f)), back)
        drawCircle(back, radius, pointer.at)
        drawCircle(Look.night, radius * 0.86f, pointer.at)
        plan.enemies.firstOrNull { it.id == pointer.id }?.let { enemy ->
            val long = radius * 1.9f
            clipPath(Path().apply { addOval(Rect(pointer.at, radius * 0.86f)) }) { translate(pointer.at.x - long / 2, pointer.at.y - long / 2) { portrait(enemy.figure, long, dead = true) } }
        }
    }

    private fun DrawScope.guard(pose: Pose) {
        val side = layout.square * 0.3f
        val at = pose.at + Offset(0.2f, -0.18f) * layout.square - Offset(side, side) / 2f
        drawImage(album[R.drawable.icon_guard], dstOffset = IntOffset(at.x.toInt(), at.y.toInt()), dstSize = IntSize(side.toInt(), side.toInt()), filterQuality = FilterQuality.High)
    }

    /** It can be pulled over from where the survivor is. */
    private fun tall(thing: PlanTall) {
        val from = layout.at(thing.corner).shown()
        val size = Size(thing.width, thing.height) * (layout.square * zoom)
        scope.drawRoundRect(Look.lamp, from, size, CornerRadius(4 * dp), Stroke((if (chosen == thing.pick) 3.5f else 1.8f) * dp), if (chosen == thing.pick) 1f else 0.7f)
    }

    /** The leaf of a door, on its way to or from its frame. */
    private fun DrawScope.swing(swing: Swing, open: Float) {
        val gap = swing.spot.opening().let { layout.at(it.from) to layout.at(it.to) }
        val inward = swing.spot.inward()
        val along = (gap.second - gap.first)
        val angle = open * PI.toFloat() / 2
        val to = gap.first + along * cos(angle) + inward * (along.getDistance() * sin(angle))
        drawLine(Color(0xFF2B1E14), gap.first, to, 0.13f * layout.square, StrokeCap.Round)
        drawLine(Color(0xFF8A6238), gap.first, to, 0.08f * layout.square, StrokeCap.Round)
    }

    /** The dark, with the rooms that have been seen dim in it, and the light of every lamp cut out of it. */
    private fun night(sky: GraphicsLayer, soaked: Float, now: Int) = with(scope) {
        val lamps = stage.people(now).mapNotNull { (person, pose) ->
            val lit = stage.light(now, person.id)
            val light = lights.getValue(person.id)
            if (lit <= 0f) null else Lamp(pose.at, REACH * layout.square * stage.lampSize(now, person.id), lit, light, light.at((pose.at - layout.corner) / layout.square, now))
        }
        // The rooms that light can be in, and the lit side of their walls.
        val seen = Path().apply { for (room in (if (now < stage.crossing) layoutBefore else layout).rooms) addRect(layout.screen(room.area).inflate(RoomArt.THICK * layout.square)) }
        val canvas = drawContext.canvas
        canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { alpha = NOON + (DARK - NOON) * plan.dusk })
        drawLayer(sky)
        building {
            val old = layoutBefore.rooms.map { it.area }
            for (room in layout.rooms) {
                val share = if (room.area in old) 1f else if (now < stage.crossing) 0f else soaked
                if (share <= 0f) continue
                val area = layout.screen(room.area).inflate(RoomArt.THICK * layout.square)
                val dim = listOf(Color.Black.copy(alpha = 0.52f * share), Color.Black.copy(alpha = 0.3f * share))
                drawRect(Brush.radialGradient(dim, area.center, maxOf(area.width, area.height) * 0.75f), area.topLeft, area.size, blendMode = BlendMode.DstOut)
            }
            // Each point of the lamp takes away its part of the dark, and where all of them shine almost nothing is left.
            for (lamp in lamps) {
                val beams = lamp.beams
                fun part(share: Float) = Color.Black.copy(alpha = 1 - (1 - share * lamp.lit).pow(1f / beams.size))
                val glow = Brush.radialGradient(0f to part(0.99f), 0.45f to part(0.94f), 0.75f to part(0.5f), 1f to part(0f), center = lamp.at, radius = lamp.reach)
                clipPath(seen) { for (beam in beams) drawPath(beam, glow, blendMode = BlendMode.DstOut) }
                // Behind a door to an unseen room it soon fades out, and never shows more than bare floor.
                clipPath(seen, ClipOp.Difference) {
                    for (door in lamp.light.doors) {
                        val middle = layout.corner + between(door.from, door.to, 0.5f) * layout.square
                        val spill = Brush.radialGradient(0.2f to part(0.42f), 1f to part(0f), center = middle, radius = Light.PEEK * layout.square)
                        for (beam in beams) drawPath(beam, spill, blendMode = BlendMode.DstOut)
                    }
                }
            }
        }
        canvas.restore()
        for (lamp in lamps) {
            val warm = Brush.radialGradient(0f to Color(0x8CFFC45C), 0.5f to Color(0x42F4A03C), 1f to Color(0x00F4963C), center = lamp.at, radius = lamp.reach)
            building {
                drawPath(lamp.beams[0], warm, lamp.lit, blendMode = BlendMode.Softlight)
                clipPath(seen) { drawPath(lamp.beams[0], warm, lamp.lit * 0.35f) }
            }
        }
    }

    /** A ring that fills around what is being searched, and a little dust. */
    private fun DrawScope.dig(at: Offset, passed: Float) = run {
        val radius = layout.square * (0.34f + 0.04f * sin(passed * 4 * PI.toFloat()))
        val area = Rect(at, radius)
        drawCircle(Color.Black, radius, at, 0.35f, Stroke(5 * dp))
        drawArc(FOUND, -90f, 360 * passed, false, area.topLeft, area.size, 0.95f, Stroke(3 * dp, cap = StrokeCap.Round))
        val hand = Hand(5 + (passed * 9).toInt())
        repeat(5) {
            val spot = at + Offset(hand.off(0.35f), hand.off(0.25f)) * layout.square
            drawCircle(DUST, (1 + hand.share() * 2.2f) * dp, spot, 0.55f)
        }
    }

    private fun badge(label: String, at: Offset, radius: Float, back: Color, front: Color, alpha: Float = 1f) = with(scope) {
        drawCircle(Color.Black, radius * 1.05f, at + Offset(1f, 3f) * dp, 0.45f * alpha)
        drawCircle(back, radius, at, alpha)
        drawCircle(Look.night, radius, at, alpha, Stroke(2 * dp))
        letter(text, label, at, front, size = radius * 1.07f, alpha = alpha)
    }

    /** Something here is rigged to make noise. */
    private fun lure(spot: Offset) = with(scope) {
        val at = spot.shown()
        val side = layout.square * 0.36f * zoom
        val image = album[R.drawable.icon_duct_tape]
        val corner = at - Offset(side, side) / 2f
        drawCircle(Look.lamp, side * 0.62f, at, 0.9f, Stroke(2 * dp))
        drawImage(image, dstOffset = IntOffset(corner.x.toInt(), corner.y.toInt()), dstSize = IntSize(side.toInt(), side.toInt()), filterQuality = FilterQuality.High)
    }

    /** Yellow, because it is worth finding. A broken ring means that nobody has seen it yet. */
    private fun mark(spot: MarkSpot, letter: Float) = with(scope) {
        val radius = letter * signs
        val at = spot.at.shown()
        val side = radius * 1.7f
        val corner = at - Offset(side, side) / 2f
        val alpha = if (spot.sure) 1f else 0.8f
        drawCircle(Brush.radialGradient(listOf(Look.lamp.copy(alpha = 0.4f * alpha), Color.Transparent), at, radius * 2), radius * 2, at)
        drawCircle(Look.night, radius * 1.05f, at, alpha)
        drawImage(album[spot.mark.picture], dstOffset = IntOffset(corner.x.toInt(), corner.y.toInt()), dstSize = IntSize(side.toInt(), side.toInt()), alpha = alpha, filterQuality = FilterQuality.High)
        drawCircle(Look.lamp, radius * 1.05f, at, style = Stroke((if (spot.mark.pick != null && chosen == spot.mark.pick) 3.5f else 2f) * dp, pathEffect = if (spot.sure) null else PathEffect.dashPathEffect(floatArrayOf(4 * dp, 4 * dp))))
    }

    /** Low in its room, on two lines if that lets it be larger. */
    private fun name(room: PlanRoom, area: Rect) = with(scope) {
        val style = nameStyle(16).copy(shadow = Shadow(Color.Black, Offset(0f, 1f) * dp, 7 * dp))
        val wide = area.width * zoom - 0.5f * layout.square * zoom
        val (drawn, size) = listOf(room.name, room.name.replaceFirst(' ', '\n')).map { text.measure(it, style) }.map { it to minOf(1f, wide / it.size.width) }.let { (one, two) -> if (two.second > one.second * 1.15f) two else one }
        val at = Offset(area.center.x, area.bottom - 0.16f * layout.square).shown() - Offset(drawn.size.width / 2f, drawn.size.height.toFloat()) * size
        withTransform({
            translate(at.x, at.y)
            scale(size, size, Offset.Zero)
        }) { drawText(drawn, Look.paper, alpha = 0.85f) }
    }

    private fun alarm(spot: AlarmSpot) {
        scope.building {
            val along = (spot.tip - spot.back).unit()
            val side = along.sideways()
            val neck = spot.tip - along * (8 * dp)
            shape(
                listOf(
                    spot.tip, neck + side * (7.5f * dp), neck + side * (2.6f * dp), spot.back + side * (2.6f * dp),
                    spot.back - side * (2.6f * dp), neck - side * (2.6f * dp), neck - side * (7.5f * dp),
                ),
                Look.alarm,
            )
        }
        spot.alarm.turns?.let { scope.letter(text, "$it", spot.number.shown(), Look.alarm, size = 15 * dp * signs) }
    }

    /** The noise has drawn others, and red creeps in from the edge of the map. */
    private fun edge(dread: Dread, share: Float) = with(scope) {
        if (dread == Dread.CALM || share <= 0f) return@with
        val color = inks.danger
        val area = camera.area
        val deep = 64 * dp
        val colors = listOf(color.copy(alpha = 0.2f), color.copy(alpha = 0f))
        drawRect(Brush.verticalGradient(colors, area.top, area.top + deep), area.topLeft, Size(area.width, deep), share)
        drawRect(Brush.verticalGradient(colors, area.bottom, area.bottom - deep), Offset(area.left, area.bottom - deep), Size(area.width, deep), share)
        drawRect(Brush.horizontalGradient(colors, area.left, area.left + deep), area.topLeft, Size(deep, area.height), share)
        drawRect(Brush.horizontalGradient(colors, area.right, area.right - deep), Offset(area.right - deep, area.top), Size(deep, area.height), share)
    }

    /** Bright at once, and then it dies down. A little of it comes out through the doors. */
    private fun DrawScope.fire(area: Rect, passed: Float) = run {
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
    private fun DrawScope.ripple(ripple: Ripple, at: Offset, now: Int) = run {
        val passed = share(now, ripple.at, Ms.RING)
        inside(layout.whole) {
            for (behind in listOf(0f, 0.22f)) {
                val out = passed - behind
                if (out <= 0f) continue
                val edge = ring(at, ((14 + ripple.noise * 7) * sqrt(out) + 8) * dp, 30)
                brush(Hand(9), edge + edge.first(), (5 - 4 * out) * dp, if (ripple.noise >= LOUD) inks.danger else inks.tone, (1 - passed) * 0.7f, rough = 0.4f, ends = 1f)
            }
        }
    }

    /** Thick and red when it hits, and thin and gray when it does not. */
    private fun DrawScope.slash(slash: Slash) = run {
        val way = slash.to - slash.from
        val angle = atan2(way.y, way.x)
        val color = if (slash.hits) inks.danger else inks.ink
        val alpha = (1 - slash.passed) * if (slash.hits) 1f else 0.55f
        if (slash.shot) drawLine(inks.ink, slash.from + way.unit() * (14 * dp), slash.to, 1.5f * dp, alpha = (1 - slash.passed) * 0.6f)
        val middle = slash.to - way.unit() * (27 * dp)
        val far = 2.2f * (slash.passed * 1.8f).coerceAtMost(1f)
        val points = List(9) { step -> (angle - 1.1f + far * step / 8).let { middle + Offset(cos(it), sin(it)) * (21 * dp) } }
        if (far <= 0f) return@run
        // Paper around it, or red would be lost on red.
        if (slash.hits) brush(Hand(3), points, 11 * dp, inks.paper, alpha, ends = 0.3f, step = 5 * dp)
        brush(Hand(3), points, (if (slash.hits) 7 else 3) * dp, color, alpha, ends = 0.1f, step = 5 * dp)
    }

    private fun DrawScope.flying(thing: Flying) {
        val side = layout.square * 0.3f
        val image = album[Art.of(thing.item) ?: return]
        withTransform({ rotate(thing.turned, thing.at) }) {
            val from = thing.at - Offset(side, side) / 2f
            drawImage(image, dstOffset = IntOffset(from.x.toInt(), from.y.toInt()), dstSize = IntSize(side.toInt(), side.toInt()), filterQuality = FilterQuality.High)
        }
    }

    /** Where it will break. */
    private fun DrawScope.landing(place: Place) {
        val at = layout.at(place.squares())
        for ((color, wide) in listOf(Color(0xFF17181D) to 5.5f, Look.alarm to 3f)) {
            drawCircle(color, layout.square * 0.2f, at, style = Stroke(wide * dp))
            for (side in listOf(Offset(1f, 1f), Offset(1f, -1f))) (side * (layout.square * 0.075f)).let { drawLine(color, at - it, at + it, wide * dp, StrokeCap.Round) }
        }
    }

    /** Its icon and name rise from the survivor, and then drop into the pack. */
    private fun loot(loot: Loot, survivor: Offset, up: Float, away: Float, pack: Offset?) = with(scope) {
        val side = 26 * dp
        val drawn = text.measure(loot.name, nameStyle(18, bold = true))
        val wide = side + 6 * dp + drawn.size.width
        val from = survivor - Offset(0f, (12 + 40 * (up * 2.2f).coerceAtMost(1f)) * dp)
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
        val at = (rising.from - up * 1.7f).shown() + Offset(-drawn.size.width / 2f, -(20 + 24 * rising.passed) * dp)
        val alpha = 1 - (rising.passed - 0.5f).coerceAtLeast(0f) * 2
        drawText(drawn, inks.floor, at, alpha, drawStyle = haloStroke(5 * dp))
        drawText(drawn, if (rising.danger) inks.danger else inks.ink, at, alpha, drawStyle = Fill)
    }

    private companion object {
        val BITE = Color(0xFFD8301A)
        val WALKS = Color(0xFFFF8A72)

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
    private fun DrawScope.soak(before: GraphicsLayer, after: GraphicsLayer, opened: WallSpot?, soaked: Float, grain: Float) {
        if (soaked >= 1f) return kept(after, grain)
        if (soaked <= 0f || opened == null) return kept(before, grain)
        val door = layout.middle(opened)
        val farthest = Rect(Offset.Zero, layout.size).corners().maxOf { (it - door).getDistance() }
        val wet = Path().apply { addOval(Rect(door, farthest * soaked)) }
        clipPath(wet, ClipOp.Difference) { kept(before, grain) }
        clipPath(wet) { kept(after, grain) }
    }

    /** A ring with a part for each turn. */
    private fun turns(around: Pose, count: Int, drawn: Float) = with(scope) {
        val radius = around.radius * zoom + 11 * dp
        val area = Rect(around.at.shown(), radius)
        val gap = if (count == 1) 0f else 14f
        val part = 360f / count
        fun arc(index: Int, share: Float, alpha: Float) = drawArc(
            Look.lamp, -90 + index * part + gap / 2, (part - gap) * share, false, area.topLeft, area.size, alpha, Stroke(4.5f * dp, cap = StrokeCap.Round),
        )
        for (index in 0 until count) {
            arc(index, 1f, 0.18f)
            (drawn - index).coerceIn(0f, 1f).let { if (it > 0f) arc(index, it, 1f) }
        }
    }

    private fun DrawScope.print(print: Print, now: Int) = run {
        val age = (now.toLong() - print.time).toFloat() / Ms.PRINT
        if (age < 0f || age >= 1f) return@run
        val side = Offset(cos(print.angle), sin(print.angle)).sideways() * ((if (print.left) -3.6f else 3.6f) * dp)
        withTransform({
            translate(print.at.x + side.x, print.at.y + side.y)
            rotate(print.angle * 180 / PI.toFloat(), Offset.Zero)
        }) { drawOval(Look.ink, Offset(-3.4f, -1.7f) * dp, Size(6.8f, 3.4f) * dp, alpha = 0.45f * (1 - age)) }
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
