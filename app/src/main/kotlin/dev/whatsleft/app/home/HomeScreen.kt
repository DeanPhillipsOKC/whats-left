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
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.whatsleft.app.R
import dev.whatsleft.app.raid.AfterLife
import dev.whatsleft.app.raid.Art
import dev.whatsleft.app.raid.Bar
import dev.whatsleft.app.raid.BigButton
import dev.whatsleft.app.raid.BuildSheet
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
import dev.whatsleft.app.raid.NoiseBar
import dev.whatsleft.app.raid.Offer
import dev.whatsleft.app.raid.Outfit
import dev.whatsleft.app.raid.PackSheet
import dev.whatsleft.app.raid.Panel
import dev.whatsleft.app.raid.Pick
import dev.whatsleft.app.raid.Picture
import dev.whatsleft.app.raid.PlainButton
import dev.whatsleft.app.raid.PlanEnemy
import dev.whatsleft.app.raid.Pose
import dev.whatsleft.app.raid.RunOver
import dev.whatsleft.app.raid.RunSummary
import dev.whatsleft.app.raid.TIRED
import dev.whatsleft.app.raid.Two
import dev.whatsleft.app.raid.Words
import dev.whatsleft.app.raid.deadFigure
import dev.whatsleft.app.raid.grown
import dev.whatsleft.app.raid.haloStroke
import dev.whatsleft.app.raid.plainDeed
import dev.whatsleft.app.raid.survivorFigure
import dev.whatsleft.model.Area
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import kotlin.math.atan2
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Room for the day and the meters on top of the picture, and for the news under it. */
internal val HUD = 106.dp
internal val NEWS = 66.dp
private val TILE = 58.dp

/** How long a tap is ignored after a new screen came up under the finger. */
internal const val AFTER_SCREEN = 700L

/** Whatever goes on at home now: a day, the night of the herd, or the end of a life. */
@Composable
fun HomeScreen(game: HomeGame, onAct: (GameAction) -> Unit, onGoOut: (GameAction.GoOut) -> Unit, onGoOn: () -> Unit, onOpenJournal: () -> Unit, onOpenMore: () -> Unit) {
    val summary = game.summary
    if (summary != null) Ended(summary, onGoOn, onOpenJournal, onOpenMore) else if (game.view.herd != null) HerdScreen(game, onAct) else Day(game, onAct, onGoOut, onOpenJournal, onOpenMore)
}

/** One life in this home is over. */
@Composable
private fun Ended(summary: RunSummary, onGoOn: () -> Unit, onOpenJournal: () -> Unit, onOpenMore: () -> Unit) = Column(Modifier.fillMaxSize().background(Look.night)) {
    Box(Modifier.fillMaxWidth().weight(1f)) { RunOver(summary) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(AFTER_SCREEN)
        ready = true
    }
    Dock {
        AfterLife(summary, ready, onGoOn)
        Bar(null, null, allowed = { it == Panel.JOURNAL || it == Panel.MORE }, onPackPlaced = {}) { if (it == Panel.JOURNAL) onOpenJournal() else onOpenMore() }
    }
}

/** The home from above, with a thing to tap in it for everything that can be done, and the two buttons for the one that is chosen. */
@Composable
private fun Day(game: HomeGame, onAct: (GameAction) -> Unit, onGoOut: (GameAction.GoOut) -> Unit, onOpenJournal: () -> Unit, onOpenMore: () -> Unit) {
    val view = game.view
    var spot by remember { mutableStateOf(Spot.GATE) }
    // What the last tap was about, until something is done.
    var asked by remember(game) { mutableStateOf<Spot?>(null) }
    var out by remember { mutableStateOf(false) }
    var pack by remember { mutableStateOf(false) }
    var build by remember { mutableStateOf(false) }
    var option by remember { mutableStateOf(0) }
    var pick by remember { mutableStateOf<Pick?>(null) }
    var touched by remember { mutableStateOf<Deed?>(null) }
    var ready by remember { mutableStateOf(false) }
    val walker = remember { Walker(Spot.GATE.stand) }
    val scope = rememberCoroutineScope()
    val now by rememberUpdatedState(game)
    // Everything that covers the picture is a screen of its own to a finger.
    val page = if (view.lessons.isNotEmpty()) 1 else if (out && view.places.isNotEmpty()) 2 else if (pack) 3 else if (build && view.plans.isNotEmpty()) 4 else 0
    LaunchedEffect(page) {
        ready = false
        delay(AFTER_SCREEN / if (page == 0) 3 else 1)
        ready = true
    }

    fun choose(next: Spot) {
        spot = next
        asked = next
    }

    fun act(deed: Deed) {
        val action = deed.choice?.action ?: return
        if (action is GameAction.GoOut) return onGoOut(action)
        if (page != 0) return onAct(action)
        scope.launch {
            val inYard = view.inYard.firstOrNull()?.let { intruderAt(it, 0) }
            val doing = if (inYard != null) Doing(inYard, inYard + (Offset(4f, 4.6f) - inYard).let { it / it.getDistance() } * 0.8f)
            else Doing(spot.at, spot.stand, sleeps = action is GameAction.Sleep, long = deed.hours > 0, loud = deed.noise > 0, cooks = action is GameAction.Cook)
            walker.act(doing) {
                val before = now.view
                onAct(action)
                before.changesTo(now.view, deed)
            }
        }
    }
    val thing = (view.pack.items + view.pack.others).let { all -> all.firstOrNull { it.pick == pick } ?: all.firstOrNull() }
    Column(Modifier.fillMaxSize().background(Look.night)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            val top = HUD.grown() + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            HomePicture(view, walker, spot.takeIf { !walker.busy }, Modifier.fillMaxSize(), top, NEWS.grown()) { if (walker.busy) walker.finish() else choose(it) }
            when (page) {
                1 -> Lessons(view.lessons, option) { option = it }
                2 -> Places(view.places, view.herdNews, option) { option = it }
                3 -> PackSheet(view.pack, thing?.pick ?: Pick.Here, { pick = it }) {
                    if (view.pack.items.isNotEmpty()) PlainButton("Put everything away", Modifier.fillMaxWidth()) { for (item in view.pack.items) item.offer?.right?.choice?.let { onAct(it.action) } }
                }
                4 -> BuildSheet(view.plans, Pick.Plan(option), { option = (it as Pick.Plan).number }) { Words("${view.scrap} scrap, ${hours(view.light.value)} of light", color = Look.soft) }
                else -> {
                    DayHud(view, touched?.noiseAfter)
                    Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 8.dp).heightIn(max = 78.dp.grown()), contentAlignment = Alignment.BottomCenter) {
                        if (!walker.busy) Words(view.hints[asked] ?: game.news.joinToString(" "), size = 17, color = Look.paper, lines = 4, least = 11, align = TextAlign.Center, glow = true)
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
                4 -> view.plans.getOrNull(option)?.offer ?: Offer("Nothing here", "", null, null)
                3 -> thing?.offer ?: Offer("Nothing here", "", null, null)
                else -> view.against ?: station.offer
            }
            Head(offer.head, offer.line)
            if (page == 0 && view.against == null) Stations(view.stations, spot) { if (!walker.busy) choose(it) } else Spacer(Modifier.height(if (page == 0) TILE.grown() + 20.dp else 10.dp))
            val canAct = ready && !walker.busy
            @Composable
            fun button(deed: Deed?, place: Modifier) = if (deed == null) NoButton(place) else BigButton(deed, place, canAct, null, { touched = deed.takeIf { _ -> it } }) { act(deed) }
            Two(
                { place ->
                    if (page == 2) BigButton(plainDeed("Stay home", "", Art.of(GameAction.Sleep)), place, canAct, null, {}) { out = false } else button(offer.left, place)
                },
                { place ->
                    if (page == 0 && spot == Spot.GATE && view.against == null) {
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
                if (page == 3) Panel.PACK else if (page == 4) Panel.BUILD else null, "${view.pack.slots.value}/${view.pack.slots.max}", hungry = view.energy.value <= TIRED && view.stations.any { it.spot == Spot.STOVE && it.offer.left?.choice != null },
                allowed = {
                    when (it) {
                        Panel.PACK -> page == 0 || page >= 3
                        Panel.BUILD -> view.plans.isNotEmpty() && view.against == null && (page == 0 || page >= 3)
                        else -> true
                    }
                }, onPackPlaced = {},
            ) {
                when (it) {
                    Panel.PACK -> {
                        pack = !pack
                        build = false
                    }
                    Panel.BUILD -> {
                        build = !build
                        pack = false
                        option = 0
                    }
                    Panel.JOURNAL -> onOpenJournal()
                    else -> onOpenMore()
                }
            }
        }
    }
}

/** What one thing changed, with its noise first. */
private fun HomeView.changesTo(after: HomeView, deed: Deed): List<Rise> = listOfNotNull(
    if (deed.noise > 0) Rise("+${deed.noise} noise", loud = true) else if (deed.quiet) Rise("Nobody heard") else null,
    listOfNotNull(
        (after.health.value - health.value).takeIf { it != 0 }?.let { "%+d health".format(it) },
        (after.energy.value - energy.value).takeIf { it > 0 }?.let { "+$it energy" },
    ).joinToString("  ").ifEmpty { null }?.let { Rise(it, loud = after.health.value < health.value) },
)

@Composable
private fun DayHud(view: HomeView, noiseAfter: Int?) = Column(
    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Look.night.copy(alpha = 0.85f), Look.night.copy(alpha = 0f)))).statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Words("Day ${view.day}", size = 24, bold = true, color = Look.paper, lines = 1)
        Picture(Icons.sun, 18.dp, if (view.light.value == 0) Look.soft else Look.lamp)
        Words(if (view.light.value == 0) "Dark" else "${view.light.value} h", Modifier.weight(1f).clearAndSetSemantics { contentDescription = if (view.light.value == 0) "Dark outside" else "${hours(view.light.value)} of light" }, size = 18, color = Look.paper, lines = 1, least = 12)
        Pill(view.herdNews, isDanger = view.isHerdDay)
        Row(Modifier.clearAndSetSemantics { contentDescription = "${view.scrap} scrap" }, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            Picture(Icons.scrap, 18.dp, Look.paper)
            Words("${view.scrap}", size = 18, color = Look.paper, lines = 1)
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Health(view.health, Modifier.weight(1f))
        Energy(view.energy, Modifier.weight(1f))
    }
    NoiseBar(view.noise, view.noiseMarks, view.tonight, isDanger = view.visitors.isNotEmpty(), noiseAfter)
}

@Composable
internal fun Pill(words: String, isDanger: Boolean) = Box(Modifier.clip(RoundedCornerShape(15.dp)).background(if (isDanger) Look.danger else Look.paper.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp)) {
    Words(words, size = 15, bold = isDanger, color = if (isDanger) Color.White else Look.paper, lines = 1)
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
internal fun HomePicture(view: HomeView, walker: Walker, chosen: Spot?, modifier: Modifier, top: Dp, bottom: Dp, side: FenceSide? = null, onPickSide: (FenceSide) -> Unit = {}, onPick: (Spot) -> Unit) {
    val art = rememberGraphicsLayer()
    val text = rememberTextMeasurer()
    val painted = remember { arrayOfNulls<Any>(1) }
    val picked by rememberUpdatedState(onPick)
    val ringed by rememberUpdatedState(chosen)
    val pickedSide by rememberUpdatedState(onPickSide)
    val ringedSide by rememberUpdatedState(side)
    val look = HomeLook(view.fence.map { it.value * 6 / it.max }, view.fire, view.garden.value / view.garden.max.toFloat(), view.hasBench)
    val words = "Your home from above. " + if (view.light.value == 0) "It is dark." else "${hours(view.light.value)} of light left."
    val spots = view.stations.map { it.spot }
    Spacer(
        modifier.pointerInput(spots, view.herd == null) {
            detectTapGestures { at ->
                val frame = HomeFrame(Size(size.width.toFloat(), size.height.toFloat()), top.toPx(), bottom.toPx(), density)
                if (view.herd != null) return@detectTapGestures pickedSide(FenceSide.entries.minBy { (frame.screen(it.stand) - at).getDistance() })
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
                view.visitors.forEachIndexed { index, side -> dead(frame, visitorAt(side, index), Offset(4f, 4.5f), index) }
                view.inYard.forEachIndexed { index, side -> dead(frame, intruderAt(side, index), walker.at, index) }
                view.herd?.sides?.forEach { side -> side.here.indices.forEach { dead(frame, herdAt(side.side, it), side.side.stand, side.side.ordinal * 20 + it) } }
                walker.doing?.takeIf { it.cooks }?.let { smoke(frame, view.fire, walker.work) }
                if (view.herd != null) herdNight(frame, walker.at) else evening(frame, maxOf(dark, walker.night * 0.94f), late)
                survivor(frame, walker, view.outfit)
                walker.doing?.takeIf { it.loud }?.let { rings(frame, it.at, walker.work) }
                view.herd?.sides?.forEach { plate(frame, it, text, chosen = it.side == ringedSide) }
                if (walker.night == 0f && view.against == null && view.herd == null) for (spot in spots) badge(spot, frame.screen(spot.at), spot == ringed)
                walker.rising?.let { (lines, share) ->
                    val alpha = 1 - (share - 0.5f).coerceAtLeast(0f) * 2
                    var top = frame.screen(walker.at).y - (40 + 26 * lines.size + 24 * share) * density
                    for (line in lines) {
                        val drawn = text.measure(line.words, TextStyle(fontFamily = Newsreader, fontSize = 22.sp, fontWeight = FontWeight.Bold))
                        val inside = Offset((frame.screen(walker.at).x - drawn.size.width / 2f).coerceIn(8 * density, size.width - drawn.size.width - 8 * density), top)
                        drawText(drawn, Look.night, inside, alpha, drawStyle = haloStroke(5 * density))
                        drawText(drawn, if (line.loud) Look.lamp else Color(0xFFBFE0B4), inside, alpha, drawStyle = Fill)
                        top += drawn.size.height
                    }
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

/** A darker night than most, with a fire at every side of the fence to see them by. */
private fun DrawScope.herdNight(frame: HomeFrame, survivor: Offset) {
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(Offset.Zero, size), Paint())
    drawRect(Color(0xFF1A0C16), alpha = 0.84f)
    fun light(at: Offset, far: Float, share: Float) = frame.screen(at).let { drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = share), 0.5f to Color.Black.copy(alpha = share * 0.7f), 1f to Color.Transparent, center = it, radius = far * frame.unit), far * frame.unit, it, blendMode = BlendMode.DstOut) }
    for (lamp in listOf(Offset(2.5f, 4.9f), Offset(5.5f, 4.9f))) light(lamp, 2.7f, 0.6f)
    for (side in FenceSide.entries) light(side.stand + (side.stand - Offset(4f, 4.5f)) * 0.12f, 2.9f, 0.88f)
    light(survivor, 2f, 0.9f)
    canvas.restore()
}

/** Outside the fence, from the middle of that side outwards. A second row stands behind the first. */
private fun herdAt(side: FenceSide, index: Int): Offset {
    val along = ((index % 5) + 1) / 2 * (if (index % 2 == 0) 0.95f else -0.95f)
    val out = 0.45f + index / 5 * 0.75f
    return when (side) {
        FenceSide.BACK -> Offset(4f + along, -out)
        FenceSide.RIGHT -> Offset(8f + out, 4.5f + along)
        FenceSide.FRONT -> Offset(4f + along, 9f + out)
        FenceSide.LEFT -> Offset(-out, 4.5f + along)
    }
}

/** The boards of one side as little bars, and in red how many get there next. */
private fun DrawScope.plate(frame: HomeFrame, side: HerdSide, text: TextMeasurer, chosen: Boolean) {
    val at = frame.screen(
        when (side.side) {
            FenceSide.BACK -> Offset(6.3f, 0.65f)
            FenceSide.RIGHT -> Offset(7.2f, 6.5f)
            FenceSide.FRONT -> Offset(6.3f, 8.35f)
            FenceSide.LEFT -> Offset(0.8f, 6.5f)
        },
    )
    val whole = Size(58 * density, 26 * density)
    val corner = at - Offset(whole.width / 2, whole.height / 2)
    val round = CornerRadius(13 * density)
    drawRoundRect(Color(0xE612151C), corner, whole, round)
    drawRoundRect(if (chosen) Look.lamp else if (side.boards.value == 0) Look.alarm else Look.paper.copy(alpha = 0.5f), corner, whole, round, Stroke((if (chosen) 3f else 1.5f) * density))
    for (board in 0 until side.boards.max) {
        val color = if (board >= side.boards.value) Look.paper.copy(alpha = 0.2f) else if (side.boards.value < 3) Look.alarm else Look.lamp
        drawRect(color, corner + Offset(9 + board * 7f, 7f) * density, Size(4.5f * density, 12 * density))
    }
    if (side.next == 0) return
    val drawn = text.measure("+${side.next}", TextStyle(fontFamily = Newsreader, fontSize = 17.sp, fontWeight = FontWeight.Bold))
    val middle = at + Offset(0f, (if (side.side == FenceSide.BACK) 1 else -1) * 27 * density)
    drawRoundRect(Look.danger, middle - Offset(drawn.size.width / 2 + 7 * density, 11 * density), Size(drawn.size.width + 14 * density, 22 * density), CornerRadius(11 * density))
    drawText(drawn, Color.White, middle - Offset(drawn.size.width / 2f, drawn.size.height / 2f))
}

/** Outside the fence, next to the others at that side. */
private fun visitorAt(side: FenceSide, index: Int): Offset = when (side) {
    FenceSide.BACK -> Offset(2.4f + index * 1.1f, -0.42f)
    FenceSide.RIGHT -> Offset(8.42f, 2.2f + index * 1.2f)
    FenceSide.FRONT -> Offset(2.2f + index * 1.2f, 9.45f)
    FenceSide.LEFT -> Offset(-0.42f, 2.6f + index * 1.2f)
}

/** Just behind the side where they got in. */
private fun intruderAt(side: FenceSide, index: Int): Offset = when (side) {
    FenceSide.BACK -> Offset(3.6f + index * 0.7f, 0.7f)
    FenceSide.RIGHT -> Offset(7.5f, 4.2f + index * 0.8f)
    FenceSide.FRONT -> Offset(3f + index * 0.8f, 8f)
    FenceSide.LEFT -> Offset(0.5f, 4.2f + index * 0.8f)
}

private fun DrawScope.dead(frame: HomeFrame, at: Offset, toward: Offset, number: Int) {
    val angle = (toward - at).let { atan2(it.y, it.x) }
    deadFigure(Pose(frame.screen(at), 0.42f * frame.unit, angle, alpha = 1f), PlanEnemy(EnemyId(number), "", Area(0, 0, 1, 1), awake = true, heading = null, EnemyKind.SHAMBLER))
}

/** What a loud job sounds like from above: rings that go out over the fence. */
private fun DrawScope.rings(frame: HomeFrame, from: Offset, share: Float) {
    for (ring in 0..3) {
        val part = (share * 1.6f - ring * 0.2f).coerceIn(0f, 1f)
        if (part > 0f && part < 1f) drawCircle(Look.lamp, part * 8 * frame.unit, frame.screen(from), alpha = (1 - part) * 0.9f, style = Stroke((1 + 4 * (1 - part)) * density))
    }
}

/** It stands over a wood fire, and a hot plate has none. */
private fun DrawScope.smoke(frame: HomeFrame, fire: HomeLook.Fire, share: Float) {
    val puffs = when (fire) {
        HomeLook.Fire.WOOD -> 9
        HomeLook.Fire.GRILL -> 3
        HomeLook.Fire.PLATE -> 0
    }
    for (puff in 0 until puffs) {
        val age = (share * 2.2f + puff / 9f) % 1f
        val at = Spot.STOVE.at + Offset(sin(puff * 2.4f) * 0.25f + age * 0.9f, -age * 2.2f)
        drawCircle(Color(0xFFD9D4C8), (0.18f + age * 0.5f) * frame.unit, frame.screen(at), alpha = (1 - age) * 0.4f)
    }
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
