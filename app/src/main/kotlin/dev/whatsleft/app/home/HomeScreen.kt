package dev.whatsleft.app.home

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.whatsleft.app.R
import dev.whatsleft.app.raid.Art
import dev.whatsleft.app.raid.Bar
import dev.whatsleft.app.raid.BigButton
import dev.whatsleft.app.raid.Deed
import dev.whatsleft.app.raid.Dock
import dev.whatsleft.app.raid.Energy
import dev.whatsleft.app.raid.GAP
import dev.whatsleft.app.raid.Head
import dev.whatsleft.app.raid.Health
import dev.whatsleft.app.raid.Icons
import dev.whatsleft.app.raid.Look
import dev.whatsleft.app.raid.Newsreader
import dev.whatsleft.app.raid.NoButton
import dev.whatsleft.app.raid.Offer
import dev.whatsleft.app.raid.Outfit
import dev.whatsleft.app.raid.PackSheet
import dev.whatsleft.app.raid.Panel
import dev.whatsleft.app.raid.Pick
import dev.whatsleft.app.raid.Picture
import dev.whatsleft.app.raid.PlainButton
import dev.whatsleft.app.raid.Pose
import dev.whatsleft.app.raid.TIRED
import dev.whatsleft.app.raid.Two
import dev.whatsleft.app.raid.Words
import dev.whatsleft.app.raid.grown
import dev.whatsleft.app.raid.haloStroke
import dev.whatsleft.app.raid.plainDeed
import dev.whatsleft.app.raid.survivorFigure
import dev.whatsleft.model.GameAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Room for the day and the meters on top of the picture, and for the news under it. */
private val HUD = 84.dp
private val NEWS = 66.dp
private val TILE = 58.dp

/** How long a tap is ignored after a new screen came up under the finger. */
private const val AFTER_SCREEN = 700L

/** The home from above, with a thing to tap in it for everything that can be done, and the two buttons for the one that is chosen. */
@Composable
fun HomeScreen(game: HomeGame, onAct: (GameAction) -> Unit, onGoOut: (GameAction.GoOut) -> Unit, onOpenJournal: () -> Unit, onOpenMore: () -> Unit) {
    val view = game.view
    var spot by remember { mutableStateOf(Spot.GATE) }
    var out by remember { mutableStateOf(false) }
    var pack by remember { mutableStateOf(false) }
    var option by remember { mutableStateOf(0) }
    var pick by remember { mutableStateOf<Pick?>(null) }
    var ready by remember { mutableStateOf(false) }
    val walker = remember { Walker(Spot.GATE.stand) }
    val scope = rememberCoroutineScope()
    val now by rememberUpdatedState(game)
    // Everything that covers the picture is a screen of its own to a finger.
    val page = if (view.lessons.isNotEmpty()) 1 else if (out && view.places.isNotEmpty()) 2 else if (pack) 3 else 0
    LaunchedEffect(page) {
        ready = false
        delay(AFTER_SCREEN / if (page == 0) 3 else 1)
        ready = true
    }

    fun act(deed: Deed) {
        val action = deed.choice?.action ?: return
        if (action is GameAction.GoOut) return onGoOut(action)
        if (page != 0) return onAct(action)
        scope.launch {
            walker.act(spot, sleeps = action is GameAction.Sleep) {
                val before = now.view
                onAct(action)
                before.gainedIn(now.view)
            }
        }
    }
    val thing = (view.pack.items + view.pack.others).let { all -> all.firstOrNull { it.pick == pick } ?: all.firstOrNull() }
    Column(Modifier.fillMaxSize().background(Look.night)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            val top = HUD.grown() + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            HomePicture(view, walker, spot.takeIf { !walker.busy }, Modifier.fillMaxSize(), top, NEWS.grown()) { if (walker.busy) walker.finish() else spot = it }
            when (page) {
                1 -> Lessons(view.lessons, option) { option = it }
                2 -> Places(view.places, option) { option = it }
                3 -> PackSheet(view.pack, thing?.pick ?: Pick.Here, { pick = it }) {
                    if (view.pack.items.isNotEmpty()) PlainButton("Put everything away", Modifier.fillMaxWidth()) { for (item in view.pack.items) item.offer?.right?.choice?.let { onAct(it.action) } }
                }
                else -> {
                    DayHud(view)
                    Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 8.dp).heightIn(max = 78.dp.grown()), contentAlignment = Alignment.BottomCenter) {
                        if (!walker.busy) Words(game.news.joinToString(" "), size = 17, color = Look.paper, lines = 4, least = 11, align = TextAlign.Center, glow = true)
                    }
                }
            }
        }
        Dock {
            val station = view.stations.first { it.spot == spot }
            val lesson = view.lessons.getOrNull(option)
            val place = view.places.getOrNull(option)
            val offer = when (page) {
                1 -> Offer(lesson?.name ?: "", "", null, lesson?.learn)
                2 -> Offer(place?.building ?: "", place?.prize ?: "", null, place?.go)
                3 -> thing?.offer ?: Offer("Nothing here", "", null, null)
                else -> station.offer
            }
            Head(offer.head, offer.line)
            if (page == 0) Stations(view.stations, spot) { if (!walker.busy) spot = it } else Spacer(Modifier.height(10.dp))
            val canAct = ready && !walker.busy
            @Composable
            fun button(deed: Deed?, place: Modifier) = if (deed == null) NoButton(place) else BigButton(deed, place, canAct, null, {}) { act(deed) }
            Two(
                { place ->
                    if (page == 2) BigButton(plainDeed("Stay home", "", Art.of(GameAction.Sleep)), place, canAct, null, {}) { out = false } else button(offer.left, place)
                },
                { place ->
                    if (page == 0 && spot == Spot.GATE) {
                        val go = plainDeed("Go outside", if (view.places.isEmpty()) "Wait for the morning" else "See where to", R.drawable.icon_walk)
                        BigButton(if (view.places.isEmpty()) go.copy(choice = null) else go, place, canAct, null, {}) {
                            option = 0
                            out = true
                        }
                    } else {
                        button(offer.right, place)
                    }
                },
            )
            Bar(
                Panel.PACK.takeIf { page == 3 }, "${view.pack.slots.value}/${view.pack.slots.max}", hungry = view.energy.value <= TIRED && view.stations.any { it.spot == Spot.STOVE && it.offer.left?.choice != null },
                allowed = { it != Panel.BUILD && (it != Panel.PACK || page == 0 || page == 3) }, onPackPlaced = {},
            ) {
                when (it) {
                    Panel.PACK -> pack = !pack
                    Panel.JOURNAL -> onOpenJournal()
                    else -> onOpenMore()
                }
            }
        }
    }
}

/** What went up in one step, in a few words. */
private fun HomeView.gainedIn(after: HomeView): String? = listOfNotNull(
    (after.health.value - health.value).takeIf { it > 0 }?.let { "+$it health" },
    (after.energy.value - energy.value).takeIf { it > 0 }?.let { "+$it energy" },
).joinToString("  ").ifEmpty { null }

@Composable
private fun DayHud(view: HomeView) = Column(
    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Look.night.copy(alpha = 0.85f), Look.night.copy(alpha = 0f)))).statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Words("Day ${view.day}", size = 24, bold = true, color = Look.paper, lines = 1)
        Picture(Icons.sun, 18.dp, if (view.light.value == 0) Look.soft else Look.lamp)
        Words(if (view.light.value == 0) "Dark outside" else "${view.light.value} h of light", Modifier.weight(1f), size = 18, color = Look.paper, lines = 1, least = 12)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Health(view.health, Modifier.weight(1f))
        Energy(view.energy, Modifier.weight(1f))
    }
}

/** One tile for each thing at home. They are all as wide. */
@Composable
private fun Stations(stations: List<Station>, chosen: Spot, onPick: (Spot) -> Unit) = Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(TILE.grown()), Arrangement.spacedBy(GAP)) {
    for ((spot) in stations) {
        val picked = spot == chosen
        Column(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(if (picked) Look.ink else Look.chip)
                .selectable(picked, role = Role.RadioButton) { onPick(spot) }
                .clearAndSetSemantics {
                    contentDescription = spot.title
                    role = Role.RadioButton
                    selected = picked
                    onClick { onPick(spot); true }
                },
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Picture(spot.icon, 24.dp, if (picked) Look.paper else Look.ink)
            Words(spot.title, size = 14, color = if (picked) Look.paper else Look.ink, lines = 1, least = 8)
        }
    }
}

/** How near a finger has to be to a thing, in dp. */
private const val NEAR = 40

/** The house and yard, painted once and again only when something in it changes. The evening, the lamps and the survivor go over it. */
@Composable
private fun HomePicture(view: HomeView, walker: Walker, chosen: Spot?, modifier: Modifier, top: androidx.compose.ui.unit.Dp, bottom: androidx.compose.ui.unit.Dp, onPick: (Spot) -> Unit) {
    val art = rememberGraphicsLayer()
    val text = rememberTextMeasurer()
    val painted = remember { arrayOfNulls<Any>(1) }
    val picked by rememberUpdatedState(onPick)
    val ringed by rememberUpdatedState(chosen)
    val look = HomeLook(fence = List(4) { 3 }, HomeLook.Fire.WOOD)
    val words = "Your home from above. " + if (view.light.value == 0) "It is dark." else "${hours(view.light.value)} of light left."
    val spots = view.stations.map { it.spot }
    Spacer(
        modifier.pointerInput(spots) {
            detectTapGestures { at ->
                val frame = HomeFrame(Size(size.width.toFloat(), size.height.toFloat()), top.toPx(), bottom.toPx(), density)
                spots.minBy { (frame.screen(it.at) - at).getDistance() }.takeIf { (frame.screen(it.at) - at).getDistance() < NEAR * density }?.let(picked)
            }
        }.semantics { contentDescription = words }.drawWithCache {
            val frame = HomeFrame(size, top.toPx(), bottom.toPx(), density)
            if (painted[0] != size to look) {
                painted[0] = size to look
                art.record(this, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) { HomeArt(this, frame).paint(look) }
            }
            // Dusk comes slowly, and the night only once the light is gone.
            val late = 1 - view.light.value / view.light.max.toFloat()
            val dark = if (view.light.value == 0) 0.72f else late * 0.5f
            onDrawBehind {
                drawLayer(art)
                evening(frame, maxOf(dark, walker.night * 0.94f), late)
                survivor(frame, walker, view.outfit)
                if (walker.night == 0f) for (spot in spots) badge(spot, frame.screen(spot.at), spot == ringed)
                walker.rising?.let { (line, share) ->
                    val drawn = text.measure(line, TextStyle(fontFamily = Newsreader, fontSize = 22.sp, fontWeight = FontWeight.Bold))
                    val at = frame.screen(walker.at) - Offset(drawn.size.width / 2f, (40 + 24 * share) * density)
                    val inside = Offset(at.x.coerceIn(8 * density, size.width - drawn.size.width - 8 * density), at.y)
                    val alpha = 1 - (share - 0.5f).coerceAtLeast(0f) * 2
                    drawText(drawn, Look.night, inside, alpha, drawStyle = haloStroke(5 * density))
                    drawText(drawn, Color(0xFFBFE0B4), inside, alpha, drawStyle = Fill)
                }
            }
        },
    )
}

/** The dark, with the light of two lamps cut out of it, and their warmth. */
private fun DrawScope.evening(frame: HomeFrame, dark: Float, late: Float) {
    if (late > 0.2f) drawRect(Color(0xFFE27832), alpha = late * 0.1f)
    if (dark <= 0.02f) return
    val lamps = listOf(Offset(2.5f, 4.9f), Offset(5.5f, 4.9f)).map(frame::screen)
    val reach = 2.8f * frame.unit
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(Offset.Zero, size), Paint())
    drawRect(Color(0xFF0D101E), alpha = dark)
    for (lamp in lamps) drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.85f), 0.5f to Color.Black.copy(alpha = 0.62f), 1f to Color.Transparent, center = lamp, radius = reach), reach, lamp, blendMode = BlendMode.DstOut)
    canvas.restore()
    if (dark > 0.2f) for (lamp in lamps) drawCircle(Brush.radialGradient(listOf(Color(0xFFFFBE5A), Color(0x00FF963C)), lamp, reach), reach, lamp, alpha = dark * 0.7f, blendMode = BlendMode.Softlight)
}

private fun DrawScope.survivor(frame: HomeFrame, walker: Walker, outfit: Outfit) =
    survivorFigure(Pose(frame.screen(walker.at), 0.42f * frame.unit, walker.angle, alpha = 1f, dig = walker.work), outfit)

private fun DrawScope.badge(spot: Spot, at: Offset, chosen: Boolean) {
    val radius = 17 * density
    drawCircle(Color.Black, radius + density, at + Offset(1f, 3f) * density, alpha = 0.4f)
    drawCircle(if (chosen) Look.lamp else Look.paper, radius, at)
    drawCircle(Look.night, radius, at, style = Stroke(2 * density))
    val side = 21 * density
    val path = spot.icon.path()
    inset(at.x - side / 2, at.y - side / 2, size.width - at.x - side / 2, size.height - at.y - side / 2) { with(spot.icon) { draw(path, Look.ink) } }
}

private fun DrawScope.inset(left: Float, top: Float, right: Float, bottom: Float, draw: DrawScope.() -> Unit) {
    drawContext.transform.inset(left, top, right, bottom)
    draw()
    drawContext.transform.inset(-left, -top, -right, -bottom)
}
