package dev.whatsleft.app.town

import android.animation.ValueAnimator
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import dev.whatsleft.app.R
import dev.whatsleft.app.home.hours
import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.people.Gallery
import dev.whatsleft.app.people.person
import dev.whatsleft.app.raid.Look
import dev.whatsleft.app.raid.Newsreader
import dev.whatsleft.app.raid.haloStroke
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** How near a finger has to be to a place, in dp. */
private const val NEAR = 48

/** The pictures were laid out for a screen this wide. What is drawn over them grows along with them. */
private const val DRAWN_FOR = 412f

/** Smoke and water need no more pictures in a second than this. */
private const val CALM = 33_000_000L

/** So much does the city grow around a neighborhood before that takes its place. */
private const val CLOSER = 3.4f

/** A tap on the map. */
internal sealed interface Target {
    data class Part(val part: PartView) : Target
    /** Null is the home. */
    data class Place(val place: PlaceView?) : Target
    data object Nothing : Target
}

/** Where a picture is on the screen. It always covers all of it, and the whole city fits. */
private fun frame(picture: ImageBitmap, size: Size): Rect {
    val scale = maxOf(size.width / picture.width, size.height / picture.height)
    val (wide, high) = picture.width * scale to picture.height * scale
    return Rect(Offset((size.width - wide) / 2, (size.height - high) / 2), Size(wide, high))
}

private fun Rect.on(at: Offset) = Offset(left + at.x * width, top + at.y * height)

private fun mix(from: Float, to: Float, share: Float) = from + (to - from) * share

private fun mix(from: Offset, to: Offset, share: Float) = from + (to - from) * share

/** How dark it is at this hour: a little more each hour from the afternoon on, and the night after the last one. */
internal fun dusk(hour: Float, day: Int): Float = ((if (hour < 7) 0f else (hour - 7) * 0.1f) + if (hour > day) 0.3f else 0f).coerceIn(0f, 1f)

/** The whole city, or the neighborhood that the [trip] has flown down into, with everything in it that moves. [chosen] is a place, or a null inside [Target.Place] for the home. */
@Composable
internal fun TownPicture(art: TownArt, view: TownView, trip: Trip, chosen: Target.Place?, figure: Figure, modifier: Modifier, night: () -> Float = { 0f }, onTap: (Target) -> Unit) {
    val text = rememberTextMeasurer(cacheSize = 32)
    val letters = LocalDensity.current.fontScale.coerceIn(1f, 1.3f)
    val skull = ImageBitmap.imageResource(R.drawable.icon_skull)
    val puffs = remember { Puffs() }
    val gallery = remember { Gallery() }
    val tapped by rememberUpdatedState(onTap)
    val seen by rememberUpdatedState(view)
    var clock by remember { mutableFloatStateOf(0f) }
    if (ValueAnimator.areAnimatorsEnabled()) LaunchedEffect(Unit) {
        var last = withInfiniteAnimationFrameNanos { it }
        while (true) withInfiniteAnimationFrameNanos { now ->
            if (now - last >= CALM) {
                clock += ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
            }
        }
    }
    val inside = trip.isInside
    val targets = if (inside) {
        view.places.filter { it.part == trip.part }.map { Target.Place(it) to it.detail } + if (trip.part == view.home) listOf(Target.Place(null) to "Home") else emptyList()
    } else view.parts.map { Target.Part(it) to "${it.name}, ${DANGER[it.danger]}" + if (it.hours > 0) ", ${hours(it.hours)} away" else "" }
    val words = (if (inside) view.parts.first { it.id == trip.part }.name else view.name) + " from above."
    Spacer(
        modifier.clipToBounds().pointerInput(art) {
            detectTapGestures { at -> target(art, seen, trip, Size(size.width.toFloat(), size.height.toFloat()), density, at)?.let(tapped) }
        }.semantics {
            contentDescription = words
            customActions = targets.map { (target, name) -> CustomAccessibilityAction(name) { tapped(target); true } }
        }.drawBehind { Map(this, art, view, trip, chosen, figure, text, letters, skull, puffs, gallery, clock, night()).draw() },
    )
}

/** What a finger [at] this point means. Null while the map is flying. */
private fun target(art: TownArt, view: TownView, trip: Trip, size: Size, density: Float, at: Offset): Target? {
    if (trip.isWalking) return Target.Nothing
    if (trip.zoom == 0f) {
        val (layout, on) = art.layout(Sight.CITY) to frame(art.picture(Sight.CITY), size)
        return view.parts.minBy { part -> Sight.of(part.id).let { minOf((on.on(layout.middle(it)) - at).getDistance(), (on.on(layout.over(it)) - Offset(0f, 28 * density) - at).getDistance()) } }.let(Target::Part)
    }
    if (trip.zoom < 1f) return null
    val sight = Sight.of(trip.part)
    val (layout, on) = art.layout(sight) to frame(art.picture(sight), size)
    fun far(id: String?): Float {
        val (door, above) = on.on(layout.door(id)) to on.on(layout.above(id))
        return minOf((door + Offset(0f, 10 * density) - at).getDistance(), (Offset(door.x, (door.y + above.y) / 2) - at).getDistance(), (above - at).getDistance())
    }
    val places = view.places.filter { it.part == trip.part } + if (trip.part == view.home) listOf(null) else emptyList()
    val nearest = places.minBy { far(it?.id) }
    return if (far(nearest?.id) < NEAR * density) Target.Place(nearest) else Target.Nothing
}

/** One soft cloud in each color. They are made once, because there are a hundred of them on the screen. */
private class Puffs {
    private val kept = mutableMapOf<Color, ImageBitmap>()

    fun of(color: Color): ImageBitmap = kept.getOrPut(color) {
        ImageBitmap(SIDE, SIDE).also { picture ->
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(picture), Size(SIDE.toFloat(), SIDE.toFloat())) {
                // Three times over each other, so that the middle is thick and the edges stay soft.
                repeat(3) {
                    for ((x, y, radius, thick) in LUMPS) drawCircle(Brush.radialGradient(listOf(color.copy(alpha = thick), color.copy(alpha = 0f)), Offset(x, y), radius), radius, Offset(x, y))
                }
            }
        }
    }

    private data class Lump(val x: Float, val y: Float, val radius: Float, val thick: Float)

    private companion object {
        const val SIDE = 128
        val LUMPS = listOf(Lump(64f, 64f, 62f, 0.55f), Lump(44f, 58f, 36f, 0.4f), Lump(84f, 54f, 34f, 0.4f), Lump(66f, 80f, 36f, 0.35f))
    }
}

private val SOOT = Color(0xFF1D1B19)
private val CHIMNEY = Color(0xFF4A453D)
private val MIST = Color(0xFFF2F0E4)
private val CLOUD = Color(0xFF0C0E10)
private val DARKNESS = Color(0xFF0B1026)
private val RING = Color(0xFFFFD36B)

/** How far from a neighborhood its name is, so that it covers none of its buildings. */
private val NAMES = mapOf(Sight.BEND to 53f, Sight.COPPER to -34f, Sight.MERCY to 47f, Sight.IRON to -22f, Sight.ORCHARD to 34f)

/** Everything on the map at one moment. */
private class Map(
    private val on: DrawScope, private val art: TownArt, private val view: TownView, private val trip: Trip, private val chosen: Target.Place?, private val figure: Figure,
    private val text: TextMeasurer, private val letters: Float, private val skull: ImageBitmap, private val puffs: Puffs, private val gallery: Gallery, private val clock: Float, private val night: Float,
) {
    private val size = on.size
    private val dp = on.density
    private val dark = maxOf(dusk(view.hour + trip.passed, view.day), night)
    private val center = Offset(size.width / 2, size.height / 2)

    fun draw() {
        val share = trip.zoom
        if (share < 1f) city(share)
        if (share > 0f) part(Sight.of(trip.part), share)
        if (share > 0f && share < 1f) return
        val sight = if (share == 1f) Sight.of(trip.part) else Sight.CITY
        val frame = frame(art.picture(sight), size)
        val layout = art.layout(sight)
        val walked = trip.way?.takeIf { it.sight == sight }
        val road = walked ?: if (chosen == null || trip.isWalking) null else art.way(view, view.at, chosen.place).takeIf { it.sight == sight && chosen.place != view.at }
        road?.let { trail(it, frame) }
        if (!trip.isWalking && night < 0.3f) if (sight == Sight.CITY) names(frame, layout) else places(sight, frame, layout)
        if (night < 0.3f) you(sight, frame, layout, walked)
    }

    private fun city(share: Float) {
        val picture = art.picture(Sight.CITY)
        val frame = frame(picture, size)
        val layout = art.layout(Sight.CITY)
        val middle = frame.on(layout.middle(Sight.of(trip.part)))
        val to = mix(middle, Offset(center.x, size.height * 0.56f), share)
        on.withTransform({
            translate(to.x - middle.x, to.y - middle.y)
            scale(mix(1f, CLOSER, share), mix(1f, CLOSER, share), middle)
        }) {
            show(picture, frame)
            if (dark > 0.02f) show(art.picture(Sight.NIGHT), frame, dark)
            air(Sight.CITY, frame, layout)
            if (dark > 0.25f) for (light in listOfNotNull(frame.on(layout.door(null)), view.light?.let { frame.on(layout.door(it)) })) fire(light, 26 * (0.85f + sin(clock * 9) * 0.06f) * frame.width / DRAWN_FOR, (dark * 1.3f).coerceAtMost(1f))
        }
    }

    private fun part(sight: Sight, share: Float) {
        val picture = art.picture(sight)
        val frame = frame(picture, size)
        val layout = art.layout(sight)
        val city = frame(art.picture(Sight.CITY), size).on(art.layout(Sight.CITY).middle(sight))
        val to = mix(city, center, share)
        val alpha = (share * 2.4f - 0.5f).coerceIn(0f, 1f)
        if (alpha == 0f) return
        on.withTransform({
            translate(to.x - center.x, to.y - center.y)
            scale(mix(0.3f, 1f, share), mix(0.3f, 1f, share), center)
        }) {
            if (share < 1f) soft(picture, frame, alpha)
            if (share > 0.7f) show(picture, frame, ((share - 0.7f) / 0.3f).coerceIn(0f, 1f))
            if (share == 1f) air(sight, frame, layout)
            if (dark > 0f) {
                // While it comes up out of the city, only the middle of it is as dark as it will be.
                if (share == 1f) drawRect(DARKNESS, frame.topLeft, frame.size, dark * 0.84f) else soft(null, frame, alpha * dark * 0.84f)
                val flicker = 0.9f + sin(clock * 9) * 0.05f
                val warm = (dark * 1.4f).coerceAtMost(1f) * alpha
                val unit = frame.width / DRAWN_FOR
                if (trip.part == view.home) fire(frame.on(layout.door(null)) - Offset(0f, 10 * unit), 52 * flicker * unit, warm)
                view.light?.takeIf { light -> view.places.any { it.id == light && it.part == trip.part } }?.let { fire(frame.on(layout.door(it)) - Offset(0f, 8 * unit), 46 * flicker * unit, warm) }
            }
        }
    }

    private fun DrawScope.show(picture: ImageBitmap, frame: Rect, alpha: Float = 1f) =
        drawImage(picture, dstOffset = IntOffset(frame.left.roundToInt(), frame.top.roundToInt()), dstSize = IntSize(frame.width.roundToInt(), frame.height.roundToInt()), alpha = alpha, filterQuality = FilterQuality.High)

    /** The same with edges that fade away. Without a [picture] it is only dark. */
    private fun DrawScope.soft(picture: ImageBitmap?, frame: Rect, alpha: Float) {
        drawContext.canvas.saveLayer(frame, Paint().apply { this.alpha = alpha })
        if (picture == null) drawRect(DARKNESS, frame.topLeft, frame.size) else show(picture, frame)
        val stops = arrayOf(0f to Color.Transparent, 0.24f to Color.Black, 0.76f to Color.Black, 1f to Color.Transparent)
        drawRect(Brush.horizontalGradient(*stops, startX = frame.left, endX = frame.right), frame.topLeft, frame.size, blendMode = BlendMode.DstIn)
        drawRect(Brush.verticalGradient(*stops, startY = frame.top, endY = frame.bottom), frame.topLeft, frame.size, blendMode = BlendMode.DstIn)
        drawContext.canvas.restore()
    }

    private fun DrawScope.fire(at: Offset, radius: Float, alpha: Float) = drawCircle(
        Brush.radialGradient(0f to Color(0xF2FFC45C), 0.2f to Color(0x80FFA83C), 1f to Color(0x00FF9628), center = at, radius = radius), radius, at, alpha,
    )

    private fun DrawScope.puff(color: Color, at: Offset, wide: Float, high: Float, alpha: Float) {
        if (alpha <= 0.01f) return
        drawImage(puffs.of(color), dstOffset = IntOffset((at.x - wide).roundToInt(), (at.y - high).roundToInt()), dstSize = IntSize((2 * wide).roundToInt().coerceAtLeast(1), (2 * high).roundToInt().coerceAtLeast(1)), alpha = alpha.coerceAtMost(1f))
    }

    /** What moves in a picture: the shadows of clouds, smoke, mist under the falls, birds. */
    private fun DrawScope.air(sight: Sight, frame: Rect, layout: Layout) {
        val unit = frame.width / DRAWN_FOR
        val whole = sight == Sight.CITY
        repeat(3) { cloud ->
            val x = ((clock * 0.008f + cloud * 0.37f) % 1.5f - 0.25f) * frame.width + frame.left
            val wide = frame.width * (0.34f + cloud * 0.08f)
            puff(CLOUD, Offset(x, frame.top + frame.height * (0.5f + cloud * 0.17f)), wide, wide * 0.4f, 0.08f * (1 - dark))
        }
        if (whole) layout.chimneys.forEachIndexed { index, from ->
            val at = frame.on(from)
            val (wide, rise) = if (index == 0) 12 to 95 else 15 to 120
            repeat(14) { puff ->
                val age = (clock * 0.055f + puff / 14f) % 1f
                val radius = wide * (0.35f + age * 1.5f) * unit
                puff(if (index == 0) CHIMNEY else SOOT, at + Offset(sin(age * 3 + puff) * 4 + age * age * rise * 0.5f, -age * rise) * unit, radius, radius, (if (index == 0) 0.8f else 0.95f) * (1 - dark * 0.5f) * sin(minOf(1f, age * 5) * 1.571f) * (1 - age))
            }
        }
        val falls = frame.on(layout.waterfall)
        if (falls.x in frame.left - 40 * unit..frame.right + 40 * unit && falls.y > frame.top) repeat(6) { drop ->
            val age = (clock * 0.16f + drop / 6f) % 1f
            val radius = (if (whole) 12 else 26) * (0.5f + age) * unit
            puff(MIST, falls + Offset(sin(drop * 2.4f) * radius * 0.7f, -age * 16 * unit), radius, radius * 0.8f, 0.5f * (1 - age) * (1 - dark * 0.6f))
        }
        if (dark < 0.4f) repeat(6) { bird ->
            val along = (clock * 0.018f + 0.1f) % 1f
            val at = Offset(frame.left + frame.width * (along * 1.3f - 0.15f), frame.top + frame.height * (if (whole) 0.2f else 0.12f)) + Offset(sin(bird * 2.1f) * 17, cos(bird * 3.3f) * 10 + sin(clock * 0.5f) * 5) * unit
            val flap = sin(clock * 7 + bird * 1.7f) * 2.3f
            val wings = Path().apply {
                moveTo(at.x - 4 * unit, at.y - flap * unit)
                quadraticTo(at.x - 1.5f * unit, at.y - 1.5f * unit, at.x, at.y)
                quadraticTo(at.x + 1.5f * unit, at.y - 1.5f * unit, at.x + 4 * unit, at.y - flap * unit)
            }
            drawPath(wings, Color(0xFF1C1B1A), 0.75f * (1 - dark * 2).coerceAtLeast(0f), Stroke(1.4f * unit, cap = StrokeCap.Round))
        }
    }

    /** Dots that run along the road. */
    private fun trail(way: Way, frame: Rect) {
        val points = way.points.map(frame::on)
        val line = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (point in points.drop(1)) lineTo(point.x, point.y)
        }
        for ((color, width) in listOf(Color(0xC025252A) to 7f, RING to 4f))
            on.drawPath(line, color, style = Stroke(width * dp, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dp, 9 * dp), -clock * 14 * dp)))
    }

    private fun names(frame: Rect, layout: Layout) {
        // It stands in the sky, where nothing else is.
        val title = text.measure(view.name, TextStyle(fontFamily = Newsreader, fontSize = (31 * dp).sp(), fontWeight = FontWeight.Bold))
        val at = Offset(center.x - title.size.width / 2f, 10 * dp)
        on.drawText(title, Color(0xB01A1A18), at, drawStyle = haloStroke(5 * dp))
        on.drawText(title, Color(0xFFF6EBCB), at, drawStyle = Fill)
        for (part in view.parts) {
            val sight = Sight.of(part.id)
            pill(frame.on(layout.over(sight)) + Offset(0f, NAMES.getValue(sight) * frame.width / DRAWN_FOR), part.name, 16f, part.danger)
        }
        view.light?.let { pill(frame.on(layout.above(it)) - Offset(0f, 13 * dp * letters), "The light", 14f, color = Look.lamp, ink = Look.ink) }
        // Where a pack lies can be seen from up here too.
        for (place in view.places) if (place.left != null) pill(frame.on(layout.door(place.id)) + Offset(0f, 14 * dp), place.left, 13f, color = Look.lamp, ink = Look.ink)
    }

    private fun places(sight: Sight, frame: Rect, layout: Layout) {
        if (trip.part == view.home && view.at != null) {
            val isChosen = chosen != null && chosen.place == null
            if (isChosen) pin(frame, layout, null)
            pill(frame.on(layout.door(null)) + Offset(0f, 13 * dp), "Home", 14f, color = Look.paper, ink = Look.ink, ring = RING.takeIf { isChosen })
        }
        // The chosen one comes last, so that nothing lies over its name.
        for (place in view.places.filter { it.part == trip.part }.sortedBy { it == chosen?.place }) {
            val isChosen = place == chosen?.place
            if (isChosen) pin(frame, layout, place.id)
            if (place == view.at) continue
            val at = frame.on(layout.door(place.id)) + Offset(0f, 13 * dp)
            val ring = RING.takeIf { isChosen }
            when {
                place.id == view.light && !isChosen -> pill(at, "The light", 14f, place.danger, Look.lamp, Look.ink)
                place.emptyFor > 0 -> pill(at, "Empty", 14f, color = Color(0xD84B4C45), ink = Color(0xFFD8D2C0), ring = ring)
                else -> pill(at, place.name.takeIf { isChosen }, 14f, place.danger, ring = ring ?: Color(0x30F1EBDD))
            }
            if (place.left != null) pill(at + Offset(0f, 24 * dp * letters), place.left, 13f, color = Look.lamp, ink = Look.ink)
        }
    }

    private fun pin(frame: Rect, layout: Layout, place: String?) {
        val x = frame.on(layout.door(place)).x
        val y = frame.on(layout.above(place)).y - (8 + abs(sin(clock * 4)) * 7) * dp
        val shape = Path().apply {
            moveTo(x, y + 15 * dp)
            lineTo(x - 11 * dp, y)
            arcTo(Rect(Offset(x, y - 5 * dp), 12 * dp), 155f, 230f, false)
            close()
        }
        on.drawPath(shape, Look.lamp)
        on.drawPath(shape, Look.ink, style = Stroke(2.5f * dp))
        on.drawCircle(Look.ink, 4 * dp, Offset(x, y - 6 * dp))
    }

    /** A dark label with a name, and a skull for each step of danger. */
    private fun pill(at: Offset, words: String?, letter: Float, skulls: Int = 0, color: Color = Color(0xE812151C), ink: Color = Color.White, ring: Color? = null) {
        val high = letter * letters * dp
        val drawn = words?.let { text.measure(it, TextStyle(fontFamily = Newsreader, fontSize = high.sp(), fontWeight = FontWeight.Bold)) }
        val name = drawn?.size?.width ?: 0
        val step = high * 0.98f
        val wide = name + skulls * step + (if (name > 0 && skulls > 0) 5 * dp else 0f) + 13 * dp
        val x = at.x.coerceIn(wide / 2 + 6 * dp, size.width - wide / 2 - 6 * dp)
        val box = Rect(Offset(x - wide / 2, at.y - high * 0.75f), Size(wide, high * 1.5f))
        on.drawRoundRect(color, box.topLeft, box.size, CornerRadius(box.height * 0.45f))
        if (ring != null) on.drawRoundRect(ring, box.topLeft, box.size, CornerRadius(box.height * 0.45f), Stroke(2.5f * dp))
        if (drawn != null) on.drawText(drawn, ink, Offset(box.left + 6.5f * dp, at.y - drawn.size.height / 2f))
        val first = box.left + 6 * dp + name + if (name > 0) 4 * dp else 0f
        val side = (high * 1.08f).roundToInt()
        repeat(skulls) { on.drawImage(skull, dstOffset = IntOffset((first + it * step).roundToInt(), (at.y - side / 2f).roundToInt()), dstSize = IntSize(side * skull.width / skull.height, side), filterQuality = FilterQuality.Medium) }
    }

    private fun you(sight: Sight, frame: Rect, layout: Layout, walked: Way?) {
        val inCity = sight == Sight.CITY
        if (walked != null) {
            val (at, angle) = walked.points.at(trip.share, frame.width, frame.height)
            // As many steps as the road is long.
            val far = trip.share * walked.points.zipWithNext { one, next -> hypot((next.x - one.x) * frame.width, (next.y - one.y) * frame.height) }.sum()
            return stand(frame.on(at), if (inCity) 34 else 50, angle, if (trip.share == 1f) 0 else listOf(1, 0, -1, 0)[(far / (if (inCity) 5 else 8) / dp).toInt() % 4])
        }
        if (trip.isWalking) {
            // The map still flies to where the way begins, or from where it ended.
            return
        }
        if (inCity) stand(frame.on(layout.door(view.at?.id)) + Offset(0f, 6 * dp), 32, FRONT, 0) else if (view.here == trip.part) stand(frame.on(layout.door(view.at?.id)) + Offset(0f, 14 * dp), 52, FRONT, 0)
    }

    private fun stand(at: Offset, tall: Int, angle: Float, step: Int) {
        val high = tall * dp
        on.drawOval(Color(0xF2FFFFFF), at - Offset(high * 0.36f, high * 0.15f), Size(high * 0.72f, high * 0.3f))
        on.person(gallery, figure, at + Offset(0f, dp), high, angle, step, rim = 1.2f * dp)
    }

    /** Pixels as the size of letters. */
    private fun Float.sp() = with(on) { this@sp.toSp() }
}
