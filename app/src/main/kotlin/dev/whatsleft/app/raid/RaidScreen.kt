package dev.whatsleft.app.raid

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.zIndex
import dev.whatsleft.app.R
import dev.whatsleft.engine.Price
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Place
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.SurvivorId

/** With this much health or less, it is shown as danger. */
internal const val LOW = 3

private val BREAK = 10.dp

/** Room for the news over the bottom of the map, where no room of the building is. */
internal val NEWS = 40.dp

/** Behind words on the map. */
private val SHADE = Brush.verticalGradient(0f to Look.night.copy(alpha = 0f), 0.4f to Look.night.copy(alpha = 0.7f), 1f to Look.night.copy(alpha = 0.92f))

/** So many letters of news fit on one line. */
private const val ONE_LINE = 50

/** How long a tap is ignored after a motion, after something broke off what was going on, and after a new screen came up under the finger. */
private const val AFTER_MOTION = 250L
private const val AFTER_STOP = 500L
private const val AFTER_SCREEN = 700L

/** What the player has chosen and opened. It holds for one [game], and the next one starts from it. */
private class Seat(val game: RaidGame, pick: Pick, panel: Panel?) {
    var pick by mutableStateOf(pick)
    var panel by mutableStateOf(panel)

    /** What else there is lies in the place of the five buttons. */
    var tactics by mutableStateOf(false)

    /** One of the dead was tapped, so what it is up to stands in the place of the news. */
    var asks by mutableStateOf(false)
        private set

    fun next(game: RaidGame): Seat {
        val view = game.view
        // Sorting out the pack takes several taps, so it stays open for them. When a fight starts, the dead come first.
        val stays = panel == Panel.PACK && acted.sortsPack() && view.status == RaidStatus.ACTIVE && view.fighting == this.game.view.fighting
        return if (stays) Seat(game, view.thing(pick), panel) else Seat(game, view.startPick(before, this.game.view).takeIf { game.offerFor(it) != null } ?: Pick.Here, null)
    }

    /** The last action. */
    var acted: GameAction? = null

    /** What was chosen on the map, which the pack covers. */
    var before: Pick = pick
        private set

    fun open(panel: Panel, view: RaidView) {
        if (this.panel == panel) return close()
        if (this.panel == null) before = pick
        this.panel = panel
        tactics = false
        pick = if (panel == Panel.PACK) view.thing(null) else Pick.Plan(view.plans.indexOfFirst { it.missing == null }.coerceAtLeast(0))
    }

    fun close() {
        panel = null
        pick = before
    }

    /** To the map, to choose where it goes, or back from there. */
    fun aim(pick: Pick) {
        panel = null
        tactics = false
        this.pick = if (pick is Pick.Throw) pick else before
    }

    fun choose(pick: Pick) {
        this.pick = pick
        asks = pick is Pick.Dead
        tactics = false
        if (panel == null) before = pick
    }
}

/** The same thing if it is still there, or else the first one. */
private fun RaidView.thing(pick: Pick?): Pick = pick?.takeIf { offerFor(it) != null } ?: (packItems + floorItems).firstOrNull()?.pick ?: Pick.Here

/** Nobody taps the same point twice. */
private fun Pick.Spot.isAt(place: Place) = at.below == place.below && (at.squares() - place.squares()).getDistance() < 0.75f

/** Only moves things between the pack and the floor. */
private fun GameAction?.sortsPack(): Boolean = this is IndoorAction.Drop || this is IndoorAction.PickUp || this is IndoorAction.TakeOff

/** The map takes everything above the dock, and every button is within reach of a thumb. */
@Composable
fun RaidScreen(
    game: RaidGame, onGoIn: () -> Unit, onChoose: (Choice) -> Unit, onGoHome: () -> Unit, onOpenJournal: () -> Unit, onOpenMore: () -> Unit, speaker: Speaker = Silence,
) {
    val show = play(game, speaker)
    var map by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var pack by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // The words and buttons wait for the motion to end, and a tap ends it. The meters follow it.
    val shown = if (show.busy) show.before else game
    val seats = remember { arrayOf(Seat(shown, shown.view.startPick(null), null)) }
    val seat = remember(shown) { seats[0].let { if (it.game === shown) it else it.next(shown) }.also { seats[0] = it } }
    var whole by remember { mutableStateOf(false) }
    var touched by remember { mutableStateOf<Deed?>(null) }
    val view = shown.view
    // An order is for everybody, until a face is tapped.
    var to by remember { mutableStateOf<SurvivorId?>(null) }
    if (view.orders.none { it.to == to }) to = null
    val playing = shown.opening == null && view.status == RaidStatus.ACTIVE
    val panel = seat.panel.takeIf { !show.busy }
    val ready = settled(show, if (!playing) AFTER_SCREEN else if (shown.isStopped || shown.lesson != null) AFTER_STOP else AFTER_MOTION)
    var lesson by remember(shown) { mutableStateOf(shown.lesson) }

    val aiming = (seat.pick as? Pick.Throw)?.takeIf { playing && !show.busy && panel == null }

    fun act(choice: Choice) {
        seat.acted = choice.action
        onChoose(choice)
    }
    /** Chooses it, and does the first thing about it when it is chosen already. */
    fun tap(pick: Pick) {
        val first = (if (pick is Pick.Dead) shown.row(pick).first() else shown.offerFor(pick)?.left)
        if (pick == Pick.Here || pick != seat.pick || seat.tactics) seat.choose(pick) else if (first?.hold == false) first.choice?.let(::act)
    }
    fun press(deed: Deed) {
        val aims = deed.aims
        when {
            deed == BACK -> seat.tactics = false
            deed.opens.isNotEmpty() -> seat.tactics = true
            aims is Pick.Plan -> seat.open(Panel.BUILD, view)
            aims != null -> seat.aim(aims)
            else -> deed.choice?.let(::act)
        }
    }
    // The five buttons are about one of the dead or about nothing. Anything else has buttons of its own in the same place.
    val offer = if (seat.pick == Pick.Here || seat.pick is Pick.Dead) null else shown.offerFor(seat.pick)
    val tactics = seat.tactics && playing && !show.busy && panel == null && offer == null
    val row = if (offer != null) offer.places else shown.row(seat.pick).let { if (tactics) it.opened() else it }
    val learned = lesson?.takeIf { playing && !show.busy }
    // It closes one thing at a time, from the top.
    BackHandler(learned != null || panel != null || tactics || (playing && !show.busy && seat.pick != Pick.Here && offer != null) || (playing && whole)) {
        when {
            learned != null -> if (ready) lesson = null
            panel != null -> seat.close()
            tactics -> seat.tactics = false
            aiming != null -> seat.aim(Pick.Here)
            offer != null -> seat.choose(Pick.Here)
            else -> whole = false
        }
    }
    var buttons by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val now by rememberUpdatedState(row)
    Box(
        Modifier.fillMaxSize().closes(tactics, { at -> buttons?.takeIf { it.isAttached }?.boundsInRoot()?.let { it.contains(at) && now.getOrNull(((at.x - it.left) / it.width * now.size).toInt()) != null } == true }) { seat.tactics = false },
    ) {
        Column(Modifier.fillMaxSize().background(Look.night).flashes(show).tapFinishes(show)) {
            // Loot falls from the map into the pack, in front of the dock.
            Box(Modifier.fillMaxWidth().weight(1f).zIndex(1f)) {
                val use = MapUse(
                    floor = { if (playing && aiming == null) shown.floor else emptySet() },
                    reach = { if (!playing) emptySet() else if (aiming == null) shown.near else if (shown.draws(aiming.item)) shown.throws(aiming.item) else emptySet() },
                    onPick = { if (!playing || !ready) Unit else if (aiming != null) seat.aim(shown.aim(aiming, it)) else tap(it) },
                    // Only what hurts has to be said first. Then a second tap means it.
                    onWalk = { if (!playing || !ready) Unit else if (aiming != null) seat.aim(aiming.copy(to = it)) else shown.walk(it).let { walk -> if (shown.isHarmless(walk)) act(Choice(walk)) else tap((seat.pick as? Pick.Spot)?.takeIf { spot -> spot.isAt(it) } ?: Pick.Spot(it)) } },
                    spoken = if (playing) view.subjects.filter { aiming == null || it.foe != null }.map { subject -> (listOfNotNull(subject.title.takeIf { subject.pick != Pick.Here } ?: "This room", subject.label, subject.detail).joinToString()) to subject.pick } else emptyList(),
                )
                FloorPlan(
                    game.view.plan, game.traces, game.motion, show::now, use, Modifier.fillMaxSize().onGloballyPositioned { map = it },
                    top = HUD.grown() + WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), bottom = NEWS.grown(),
                    chosen = seat.pick.takeIf { playing && !show.busy }, fights = playing && !show.busy && (view.fighting || aiming != null), whole = whole,
                    pack = { map?.takeIf { it.isAttached }?.let { from -> pack?.takeIf { it.isAttached }?.let { from.localPositionOf(it, it.size.center.toOffset()) } } },
                    calls = if (playing) game.calls else emptyMap(),
                )
                val covered = panel != null || (!playing && shown.opening == null)
                if (!covered) Hud(moving(view, show), touched?.noiseAfter, Modifier.statusBarsPadding()) {
                    if (playing) PackButton(view.packSlots, hungry = view.hasFood && view.energy.value <= TIRED, onPlaced = { pack = it }) { seat.open(Panel.PACK, view) }
                }
                if (playing && panel == null) Whole(whole, Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = HUD.grown(), end = 6.dp)) { whole = !whole }
                if (playing && !show.busy && panel == null && offer != null) {
                    Caption(offer, Modifier.align(Alignment.BottomCenter)) { seat.choose(Pick.Here) }
                } else if (!covered) {
                    val asked = view.subjects.firstOrNull { seat.asks && it.pick == seat.pick }?.let { "${it.title}: ${it.foe?.next?.replaceFirstChar(Char::lowercase)}." }
                    News(if (shown.opening != null) shown.opening else if (!show.busy && playing) asked ?: (if (view.fighting) game.news.brief() else game.news.joinToString(" ")) else "", view.fighting, Modifier.align(Alignment.BottomCenter))
                }
                when {
                    panel == Panel.PACK -> PackSheet(view.pack, seat.pick, seat::choose, seat::close)
                    panel == Panel.BUILD -> BuildSheet(view.plans, seat.pick, seat::choose, seat::close) { view.lures.forEach { Words("${it.title}. ${it.detail}.", color = Look.soft) } }
                    shown.isOut && !show.busy -> GotOut(view, shown.snapshot.state, shown.farewell)
                    shown.fall != null && !show.busy -> LeftForDead(shown.fall)
                    shown.summary != null && !show.busy -> RunOver(shown.summary)
                }
            }
            Dock {
                if (playing && panel == null) {
                    Party(moving(view, show).people, to) { to = it }
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.onGloballyPositioned { buttons = it }) { Moves(row, ready, show, { touched = it }, ::press) }
                    if (view.orders.isNotEmpty()) Orders(view.orders.filter { it.to == to }, ready) { it.choice?.let(::act) }
                    return@Dock
                }
                if (playing) {
                    val chosen = offer ?: Offer("The pack is empty", "", null, null)
                    Head(chosen.head, chosen.line)
                    Spacer(Modifier.height(BREAK))
                    Moves(chosen.places, ready, show, { touched = it }, ::press)
                } else {
                    Quiet(shown, ready, onGoIn, onGoHome)
                }
                Bar(
                    panel, if (playing) "${view.packSlots.value}/${view.packSlots.max}" else null, hungry = playing && view.hasFood && view.energy.value <= TIRED,
                    allowed = { playing || it == Panel.JOURNAL || it == Panel.MORE }, onPackPlaced = {},
                ) {
                    when (it) {
                        Panel.PACK, Panel.BUILD -> seat.open(it, view)
                        Panel.JOURNAL -> onOpenJournal()
                        Panel.MORE -> onOpenMore()
                    }
                }
            }
        }
        // It is about the next fight, so whoever has no more of them hears of it in the journal.
        learned?.let { Learned(it, ready) { lesson = null } }
    }
}

/** What Tactics opens, with the way back in its own place. A place that stays free is null. */
private fun List<Deed>.opened(): List<Deed?> {
    val at = indexOfFirst { it.opens.isNotEmpty() }
    val open = this[at].opens
    return List(size) { place -> if (place == at) BACK else open.getOrNull(if (place < at) place else place - 1) }
}

/** While it is [open], a tap that isn't [inside] only closes it. */
private fun Modifier.closes(open: Boolean, inside: (Offset) -> Boolean, onClose: () -> Unit) = if (!open) this else pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (inside(down.position)) return@awaitEachGesture
        down.consume()
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
        onClose()
    }
}

/** An empty place on the left keeps the right one where it always is. */
private val Offer.places: List<Deed?> get() = if (more.isEmpty() && right != null) listOf(left, right) else deeds

/** How full the pack is. It opens the pack, and everything else that isn't on this screen. */
@Composable
private fun PackButton(slots: Meter, hungry: Boolean, onPlaced: (LayoutCoordinates) -> Unit, onOpen: () -> Unit) = Row(
    Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(onClick = onOpen, role = Role.Button).clearAndSetSemantics {
        contentDescription = "Pack ${slots.value}/${slots.max}" + if (hungry) ". Time to eat" else ""
        role = Role.Button
        onClick { onOpen(); true }
    },
    Arrangement.spacedBy(3.dp), Alignment.CenterVertically,
) {
    Box {
        Painted(R.drawable.icon_pack, Modifier.size(34.dp).onGloballyPositioned(onPlaced))
        if (hungry) Spacer(Modifier.align(Alignment.TopEnd).size(12.dp).background(Look.danger, CircleShape))
    }
    Words("${slots.value}/${slots.max}", size = 15, bold = true, color = Look.paper, lines = 1)
}

/** What was tapped on the map, over the buttons for it. A tap on it goes back to the five buttons. */
@Composable
private fun Caption(offer: Offer, modifier: Modifier, onClose: () -> Unit) = Row(
    modifier.fillMaxWidth().height(48.dp.grown()).clickable(onClick = onClose, role = Role.Button).clearAndSetSemantics {
        contentDescription = listOf(offer.head, offer.line, "Close").filter { it.isNotEmpty() }.joinToString(". ")
        role = Role.Button
        onClick { onClose(); true }
    }.background(SHADE).padding(horizontal = 14.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Words(offer.head, size = 20, bold = true, color = Look.paper, lines = 1)
    Words(offer.line, Modifier.weight(1f), size = 15, color = Look.paper.copy(alpha = 0.85f), lines = 1, least = 8)
    Picture(Icons.close, 22.dp, Look.paper)
}

/** Shows all of the building at once, or goes back to where the survivor is. */
@Composable
private fun Whole(on: Boolean, modifier: Modifier, onTurn: () -> Unit) {
    Box(
        modifier.size(48.dp).clickable(onClick = onTurn, role = Role.Switch).clearAndSetSemantics {
            contentDescription = if (on) "See the room up close" else "See the whole building"
            role = Role.Switch
            onClick { onTurn(); true }
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).background(if (on) Look.lamp else Look.night.copy(alpha = 0.7f), CircleShape), contentAlignment = Alignment.Center) { Picture(if (on) Icons.near else Icons.far, 24.dp, if (on) Look.ink else Look.paper) }
    }
}

/** The dock while nothing is happening: at a door, and after the building. There is one thing to do. */
@Composable
private fun ColumnScope.Quiet(game: RaidGame, ready: Boolean, onGoIn: () -> Unit, onGoHome: () -> Unit) {
    val view = game.view
    if (game.summary != null) return AfterLife(game.summary, ready, onGoHome)
    val (name, line) = when {
        game.fall != null -> (if (game.fall.helper == null) "Left for dead" else "Carried home") to ""
        game.isOut -> "Outside" to ""
        else -> view.building to (view.prize?.let { "${it.title}: ${it.detail}" } ?: "")
    }
    Head(name, line)
    if (game.opening != null) Box(Modifier.fillMaxWidth().padding(top = BREAK, bottom = BREAK + 4.dp).height(74.dp.grown()), Alignment.CenterStart) { Words(view.rule, size = 17, lines = 2, least = 11) } else Spacer(Modifier.height(BREAK))
    val deed = when {
        game.fall != null -> plainDeed("Wake up", "", R.drawable.icon_sleep)
        game.isOut -> plainDeed("Go on", "Home, or somewhere else", R.drawable.icon_walk)
        else -> plainDeed("Go in", "Quietly", R.drawable.icon_walk)
    }
    One { modifier -> BigButton(deed, modifier, ready, null, {}) { if (game.opening != null) onGoIn() else onGoHome() } }
}

/** For a button outside of a building, which takes no turns and makes no noise. */
internal fun plainDeed(name: String, line: String, picture: Int, warning: Boolean = false, hold: Boolean = false) =
    Deed(name, line, picture, 0, 0, FREE, ANY, warning = warning, hold = hold, words = if (line.isEmpty()) name else "$name, $line")

private val FREE = Price(0, 0)
private val ANY = Choice(IndoorAction.Wait)

/** Closes Tactics again, and nothing else. */
private val BACK = plainDeed("Back", "", R.drawable.icon_back)

/** The edge of the screen turns red for a moment when a hit lands. */
private fun Modifier.flashes(show: Show): Modifier = drawWithContent {
    drawContent()
    val alpha = (show.motion?.flash(show.now) ?: 0f) * 0.75f
    if (alpha <= 0f) return@drawWithContent
    val deep = 56.dp.toPx()
    val colors = listOf(Look.danger, Look.danger.copy(alpha = 0f))
    drawRect(Brush.verticalGradient(colors, 0f, deep), Offset.Zero, Size(size.width, deep), alpha)
    drawRect(Brush.verticalGradient(colors, size.height, size.height - deep), Offset(0f, size.height - deep), Size(size.width, deep), alpha)
    drawRect(Brush.horizontalGradient(colors, 0f, deep), Offset.Zero, Size(deep, size.height), alpha)
    drawRect(Brush.horizontalGradient(colors, size.width, size.width - deep), Offset(size.width - deep, 0f), Size(deep, size.height), alpha)
}

/** What matters most comes first, and the rest is in the journal. What a noise has drawn can't be seen yet, so it has a line of its own. */
private fun List<String>.brief(): String = partition { it.endsWith(COMING) }.let { (drawn, rest) -> listOf(rest.line(), drawn.firstOrNull().orEmpty()).filter { it.isNotEmpty() }.joinToString("\n") }

private fun List<String>.line(): String = drop(1).fold(firstOrNull().orEmpty()) { line, more -> if (line.length + 1 + more.length <= ONE_LINE) "$line $more" else line }

/** Under the map. A long text gets smaller letters, and in a fight there are only one or two lines. */
@Composable
private fun News(news: String, isBrief: Boolean, modifier: Modifier) {
    if (news.isNotEmpty()) Box(modifier.fillMaxWidth().height(48.dp.grown()).background(SHADE).padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 3.dp), contentAlignment = Alignment.Center) {
        Words(news, size = 17, color = Look.paper, lines = if (isBrief) 2 else 4, least = 11, align = TextAlign.Center, glow = true)
    }
}
