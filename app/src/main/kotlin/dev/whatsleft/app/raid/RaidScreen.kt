package dev.whatsleft.app.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.LayoutCoordinates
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
import dev.whatsleft.engine.goal.GoalAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Place
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.SurvivorId

/** With this much health or less, it is shown as danger. */
internal const val LOW = 3

private val BREAK = 10.dp

/** What the status on top of the map takes, without the phone's own bar. */
private val HUD = 128.dp

/** What the faces take under it, while two are inside. */
private val FACES = 60.dp

/** Room for the news under the map. */
private val NEWS = 60.dp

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

    fun next(game: RaidGame): Seat {
        val view = game.view
        // Sorting out the pack takes several taps, so it stays open for them. When a fight starts, the dead come first.
        val stays = panel == Panel.PACK && acted.sortsPack() && view.status == RaidStatus.ACTIVE && view.fighting == this.game.view.fighting
        // Whoever has let go of something is asked what they do right here.
        return if (stays) Seat(game, view.thing(pick), panel) else if (acted is GoalAction.GiveUp) Seat(game, Pick.Here, null) else Seat(game, view.startPick(before).takeIf { game.offerFor(it) != null } ?: Pick.Here, null)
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
        pick = if (panel == Panel.PACK) view.thing(null) else Pick.Plan(view.plans.indexOfFirst { it.missing == null }.coerceAtLeast(0))
    }

    fun close() {
        panel = null
        pick = before
    }

    /** To the map, to choose where it goes, or back from there. */
    fun aim(pick: Pick) {
        panel = null
        this.pick = if (pick is Pick.Throw) pick else before
    }

    fun choose(pick: Pick) {
        this.pick = pick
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
    game: RaidGame, onGoIn: () -> Unit, onChoose: (Choice) -> Unit, onGoHome: () -> Unit, onOpenJournal: () -> Unit, onOpenMore: () -> Unit, speaker: Speaker = Silence, onTurn: (SurvivorId) -> Unit = {},
) {
    val show = play(game, speaker)
    var map by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var pack by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // The words and buttons wait for the motion to end, and a tap ends it. The meters follow it.
    val shown = if (show.busy) show.before else game
    val seats = remember { arrayOf(Seat(shown, shown.view.startPick(null), null)) }
    val seat = remember(shown) { seats[0].let { if (it.game === shown) it else it.next(shown) }.also { seats[0] = it } }
    var sneaks by remember { mutableStateOf(false) }
    var whole by remember { mutableStateOf(false) }
    var touched by remember { mutableStateOf<Deed?>(null) }
    val view = shown.view
    val playing = shown.opening == null && view.status == RaidStatus.ACTIVE
    val panel = seat.panel.takeIf { !show.busy }
    val ready = settled(show, if (!playing) AFTER_SCREEN else if (shown.isStopped) AFTER_STOP else AFTER_MOTION)
    val pace = if (sneaks) Pace.SNEAK else Pace.WALK

    val aiming = (seat.pick as? Pick.Throw)?.takeIf { playing && !show.busy && panel == null }

    fun act(choice: Choice) {
        seat.acted = choice.action
        onChoose(choice)
    }
    /** Chooses it, and does the first thing about it when it is chosen already. A tap on yourself lets go of everything. */
    fun tap(pick: Pick) {
        if (pick == Pick.Here) shown.givingUp()?.let {
            seat.choose(pick)
            return act(Choice(it))
        }
        val offer = shown.offerFor(pick) ?: return
        val first = offer.left?.let { if (sneaks) it.sneaking ?: it else it }
        if (pick != seat.pick || pick == Pick.Here) seat.choose(pick) else if (first?.hold == false) first.choice?.let(::act)
    }
    fun turn(who: SurvivorId) {
        if (!playing || !ready || aiming != null) return
        seat.acted = null
        onTurn(who)
    }
    Column(Modifier.fillMaxSize().background(Look.night).flashes(show).tapFinishes(show)) {
        // Loot falls from the map into the pack, in front of the dock.
        Box(Modifier.fillMaxWidth().weight(1f).zIndex(1f)) {
            val use = MapUse(
                floor = { if (playing && aiming == null) shown.floor else emptySet() },
                reach = { if (!playing) emptyMap() else if (aiming == null) shown.reach(pace) else if (shown.draws(aiming.item)) shown.throws(aiming.item) else emptyMap() },
                onPick = { if (!playing || !ready) Unit else if (aiming != null) seat.aim(shown.aim(aiming, it)) else tap(it) },
                // Only what hurts has to be said first. Then a second tap means it.
                onWalk = { if (!playing || !ready) Unit else if (aiming != null) seat.aim(aiming.copy(to = it)) else shown.walk(it, pace).let { walk -> if (shown.isHarmless(walk)) act(Choice(walk)) else tap((seat.pick as? Pick.Spot)?.takeIf { spot -> spot.isAt(it) } ?: Pick.Spot(it)) } },
                onTurn = ::turn,
                spoken = if (playing) view.subjects.filter { aiming == null || it.foe != null }.map { subject -> (listOfNotNull(subject.title.takeIf { subject.pick != Pick.Here } ?: "This room", subject.label, subject.detail).joinToString()) to subject.pick } else emptyList(),
            )
            FloorPlan(
                game.view.plan, game.traces, game.motion, show::now, use, Modifier.fillMaxSize().onGloballyPositioned { map = it },
                top = HUD.grown() + (if (view.people.isEmpty()) 0.dp else FACES) + WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), bottom = NEWS.grown(),
                chosen = seat.pick.takeIf { playing && !show.busy }, fights = playing && !show.busy && (view.fighting || aiming != null), whole = whole,
                pack = { map?.takeIf { it.isAttached }?.let { from -> pack?.takeIf { it.isAttached }?.let { from.localPositionOf(it, it.size.center.toOffset()) } } },
            )
            val covered = panel != null || (!playing && shown.opening == null)
            if (!covered) Hud(view, show, touched?.noiseAfter, Modifier.statusBarsPadding()) { if (playing) Whole(whole) { whole = !whole } }
            if (playing && panel == null && view.people.isNotEmpty()) Party(view.people, Modifier.align(Alignment.TopStart).statusBarsPadding().padding(top = HUD.grown(), start = 14.dp), ::turn)
            if (!covered) News(if (shown.opening != null) shown.opening else if (!show.busy && playing) (if (view.fighting) game.news.brief() else game.news.joinToString(" ")) else "", view.fighting, Modifier.align(Alignment.BottomCenter))
            when {
                panel == Panel.PACK -> PackSheet(view.pack, seat.pick, seat::choose)
                panel == Panel.BUILD -> BuildSheet(view.plans, seat.pick, seat::choose) { view.lures.forEach { Words("${it.title}. ${it.detail}.", color = Look.soft) } }
                shown.isOut && !show.busy -> GotOut(view, shown.snapshot.state, shown.farewell)
                shown.summary != null && !show.busy -> RunOver(shown.summary)
            }
        }
        Dock {
            if (playing) {
                val offer = shown.offerFor(seat.pick) ?: Offer("The pack is empty", "", null, null)
                Head(offer.head, offer.line, actions = view.actions.takeIf { view.fighting })
                Spacer(Modifier.height(BREAK))
                // An empty place on the left keeps the right one where it always is.
                val deeds = if (offer.more.isEmpty()) listOf(offer.left, offer.right) else offer.deeds
                Moves(deeds) { deed, place, fit ->
                    val meant = if (sneaks) deed.sneaking ?: deed else deed
                    val touch = { down: Boolean -> touched = if (down) meant else null }
                    val go = { meant.aims?.let(seat::aim) ?: meant.choice?.let(::act) ?: Unit }
                    if (fit != Fit.LARGE) SmallButton(meant, place, narrow = fit == Fit.THIRD, ready, show, touch, onAct = go) else BigButton(meant, place, ready, show, touch, go)
                }
                EndRow(view.end, offer.guard ?: view.guard, sneaks, if (sneaks) "Silent" else "+${view.stepNoise} noise", { sneaks = !sneaks }, ready, show, { touched = it }) { it.choice?.let(::act) }
            } else {
                Quiet(shown, ready, onGoIn, onGoHome)
            }
            Bar(
                panel, "${view.packSlots.value}/${view.packSlots.max}", hungry = playing && view.hasFood && view.energy.value <= TIRED,
                allowed = { playing || it == Panel.JOURNAL || it == Panel.MORE }, onPackPlaced = { pack = it },
            ) {
                when (it) {
                    Panel.PACK, Panel.BUILD -> seat.open(it, view)
                    Panel.JOURNAL -> onOpenJournal()
                    Panel.MORE -> onOpenMore()
                }
            }
        }
    }
}

/** Shows all of the building at once, or goes back to where the survivor is. */
@Composable
private fun Whole(on: Boolean, onTurn: () -> Unit) {
    Box(
        Modifier.width(40.dp).requiredSize(48.dp).clickable(onClick = onTurn, role = Role.Switch).clearAndSetSemantics {
            contentDescription = if (on) "See the room up close" else "See the whole building"
            role = Role.Switch
            onClick { onTurn(); true }
        },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(36.dp).background(if (on) Look.lamp else Look.paper.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) { Picture(if (on) Icons.near else Icons.far, 24.dp, if (on) Look.ink else Look.paper) }
    }
}

/** The dock while nothing is happening: at a door, and after the building. There is one thing to do. */
@Composable
private fun ColumnScope.Quiet(game: RaidGame, ready: Boolean, onGoIn: () -> Unit, onGoHome: () -> Unit) {
    val view = game.view
    if (game.summary != null) return AfterLife(game.summary, ready, onGoHome)
    val (name, line) = when {
        game.isOut -> "On the road" to ""
        else -> view.building to (view.prize?.let { "${it.title}: ${it.detail}" } ?: "")
    }
    Head(name, line)
    if (game.opening != null) Box(Modifier.fillMaxWidth().padding(top = BREAK, bottom = BREAK + 4.dp).height(74.dp.grown()), Alignment.CenterStart) { Words(view.rule, size = 17, lines = 2, least = 11) } else Spacer(Modifier.height(BREAK))
    val deed = when {
        game.isOut -> plainDeed("Go home", "", R.drawable.icon_walk)
        else -> plainDeed("Go in", "Quietly", R.drawable.icon_walk)
    }
    One { modifier -> BigButton(deed, modifier, ready, null, {}) { if (game.opening != null) onGoIn() else onGoHome() } }
}

/** For a button outside of a building, which takes no turns and makes no noise. */
internal fun plainDeed(name: String, line: String, picture: Int, warning: Boolean = false, hold: Boolean = false) =
    Deed(name, line, picture, 0, 0, FREE, ANY, warning = warning, hold = hold, words = if (line.isEmpty()) name else "$name, $line")

private val FREE = Price(0, 0)
private val ANY = Choice(IndoorAction.Wait)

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
    Box(modifier.fillMaxWidth().height(NEWS.grown()).padding(horizontal = 14.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
        if (news.isNotEmpty()) Words(news, size = 17, color = Look.paper, lines = if (isBrief) 2 else 4, least = 11, align = TextAlign.Center, glow = true)
    }
}
