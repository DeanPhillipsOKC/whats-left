package dev.whatsleft.app.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.zIndex
import dev.whatsleft.app.R
import dev.whatsleft.engine.Price
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.SearchCare

/** With this much health or less, it is shown as danger. */
internal const val LOW = 3

/** Around the row of chips, and in its place where there is none. */
private val BREAK = 10.dp

/** What the status on top of the map takes, without the phone's own bar. */
private val HUD = 104.dp

/** Room for the news at the bottom of the map. */
private val NEWS = 66.dp

/** How long a tap is ignored after a motion, and after a new screen came up under the finger. */
private const val AFTER_MOTION = 250L
private const val AFTER_SCREEN = 700L

/** What the player has chosen and opened. It holds for one [game], and the next one starts from it. */
private class Seat(val game: RaidGame, pick: Pick, panel: Panel?) {
    var pick by mutableStateOf(pick)
    var panel by mutableStateOf(panel)

    /** Which building or skill is chosen between two buildings. */
    var option by mutableStateOf(0)

    fun next(game: RaidGame): Seat {
        val view = game.view
        // Sorting out the pack takes several taps, so it stays open for them. When a fight starts, the dead come first.
        val stays = panel == Panel.PACK && (acted.sortsPack() && view.status == RaidStatus.ACTIVE || acted is GameAction.UseItem && view.isResting) && view.fighting == this.game.view.fighting
        return if (stays) Seat(game, view.thing(pick), panel) else Seat(game, view.startPick(before), null)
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

    fun choose(pick: Pick) {
        this.pick = pick
        if (panel == null) before = pick
    }
}

/** The same thing if it is still there, or else the first one. */
private fun RaidView.thing(pick: Pick?): Pick = pick?.takeIf { offerFor(it) != null } ?: (packItems + floorItems).firstOrNull()?.pick ?: Pick.Here

/** Out of a building, with nothing left to learn. There is time to eat and to sleep. */
private val RaidView.isResting get() = next?.sleep != null

/** Only moves things between the pack and the floor. */
private fun GameAction?.sortsPack(): Boolean = this is GameAction.DropItem || this is GameAction.TakeItem

/** The map takes everything above the dock, and every button is within reach of a thumb. */
@Composable
fun RaidScreen(
    game: RaidGame, onGoIn: () -> Unit, onChoose: (Choice) -> Unit, onNewRun: () -> Unit, onOpenJournal: () -> Unit, onOpenMore: () -> Unit, speaker: Speaker = Silence,
) {
    val show = play(game, speaker)
    var map by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var pack by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // The words and buttons wait for the motion to end, and a tap ends it. The meters follow it.
    val shown = if (show.busy) show.before else game
    val seats = remember { arrayOf(Seat(shown, shown.view.startPick(null), null)) }
    val seat = remember(shown) { seats[0].let { if (it.game === shown) it else it.next(shown) }.also { seats[0] = it } }
    var way by remember { mutableStateOf(Swap.Kind.STRIKE) }
    // The door is only chosen for this turn.
    var turnedTo by remember(shown) { mutableStateOf(0) }
    var touched by remember { mutableStateOf<Deed?>(null) }
    val view = shown.view
    // The pack can be opened between two buildings too, for something to eat.
    val resting = view.isResting
    val playing = shown.opening == null && view.status == RaidStatus.ACTIVE
    val panel = seat.panel.takeIf { !show.busy }
    // With something else over the map there are no chips, and the dock takes less room. The plan itself stays where it was.
    val lower = if (panel != null || (!playing && shown.opening == null)) CHIP.grown() + BREAK else 0.dp

    fun act(choice: Choice) {
        seat.acted = choice.action
        // A gun stays up, but nobody pays for a second sure strike without asking for it.
        if (way == Swap.Kind.SURE) way = Swap.Kind.STRIKE
        onChoose(choice)
    }
    Column(Modifier.fillMaxSize().background(Look.night).flashes(show).tapFinishes(show)) {
        // Loot falls from the map into the pack, in front of the dock.
        Box(Modifier.fillMaxWidth().weight(1f).zIndex(1f)) {
            FloorPlan(
                game.view.plan, game.traces, game.motion, show::now, Modifier.fillMaxSize().onGloballyPositioned { map = it },
                top = HUD.grown() + WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), bottom = NEWS.grown() + lower,
                chosen = seat.pick.takeIf { playing && !show.busy },
                pack = { map?.takeIf { it.isAttached }?.let { from -> pack?.takeIf { it.isAttached }?.let { from.localPositionOf(it, it.size.center.toOffset()) } } },
                onPick = { if (playing && view.offerFor(it) != null) seat.choose(it) },
            )
            if (lower == 0.dp) Hud(view, show, touched?.noiseAfter, Modifier.statusBarsPadding())
            if (lower == 0.dp) News(if (shown.opening != null) shown.opening else if (!show.busy && playing) game.news.joinToString(" ") else "", Modifier.align(Alignment.BottomCenter))
            when {
                panel == Panel.PACK -> PackSheet(view, seat.pick, seat::choose)
                panel == Panel.BUILD -> BuildSheet(view, seat.pick, seat::choose)
                view.next != null && !show.busy -> Between(view, view.next, seat.option) { seat.option = it }
                shown.summary != null && !show.busy -> RunOver(shown.summary)
            }
        }
        Dock {
            val ready = settled(show, if (playing) AFTER_MOTION else AFTER_SCREEN)
            if (playing || (resting && panel != null)) {
                val offer = view.offerFor(seat.pick) ?: Offer("Your pack is empty", "", null, null)
                Head(offer.head, offer.line)
                if (panel == null) Middle { Chips(view.chips, seat.pick, seat::choose) } else Spacer(Modifier.height(BREAK))
                val left = offer.lefts.indexOfFirst { it.kind == way }.coerceAtLeast(0)
                Two(
                    { place ->
                        ActOn(offer.lefts.getOrNull(left)?.deed ?: offer.left, place, ready, show, { touched = it }, ::act, swap = offer.lefts.after(left) { way = it.kind })
                    },
                    { place ->
                        ActOn(offer.rights.getOrNull(turnedTo)?.deed ?: offer.right, place, ready, show, { touched = it }, ::act, swap = offer.rights.after(turnedTo) { turnedTo = offer.rights.indexOf(it) })
                    },
                )
            } else {
                Quiet(shown, seat.option, ready, show, onGoIn, ::act, onNewRun)
            }
            Bar(
                panel, "${view.packSlots.value}/${view.packSlots.max}", hungry = (playing || resting) && view.hasFood && view.energy.value <= TIRED,
                allowed = { playing || it == Panel.PACK && resting || it == Panel.JOURNAL || it == Panel.MORE }, onPackPlaced = { pack = it },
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

/** The switch to the next one, or null when there is only this one. */
private fun List<Swap>.after(index: Int, onSwitch: (Swap) -> Unit): (@Composable () -> Unit)? =
    if (size < 2) null else get((index + 1) % size).let { next -> { Switch(next) { onSwitch(next) } } }

@Composable
private fun Middle(content: @Composable BoxScope.() -> Unit) = Box(Modifier.fillMaxWidth().padding(vertical = BREAK).height(CHIP.grown()), content = content)

@Composable
private fun ActOn(deed: Deed?, place: Modifier, ready: Boolean, show: Show, onTouch: (Deed?) -> Unit, onAct: (Choice) -> Unit, swap: (@Composable () -> Unit)? = null) {
    if (deed == null) NoButton(place) else BigButton(deed, place, ready, show, { onTouch(if (it) deed else null) }, swap) { deed.choice?.let(onAct) }
}

/** The dock while nothing is happening: at a door, between two buildings and after the run. There is one thing to do. */
@Composable
private fun ColumnScope.Quiet(game: RaidGame, option: Int, ready: Boolean, show: Show, onGoIn: () -> Unit, onAct: (Choice) -> Unit, onNewRun: () -> Unit) {
    val view = game.view
    val next = view.next
    val lesson = next?.lessons?.getOrNull(option)
    val place = next?.places?.getOrNull(option)
    val (name, line) = when {
        lesson != null -> lesson.name to ""
        place != null -> place.building to place.prize
        game.summary != null -> "The end" to ""
        else -> view.building to (view.prize?.let { "${it.title}: ${it.detail}" } ?: "")
    }
    Head(name, line)
    if (game.opening != null) Middle { Words(view.rule, Modifier.align(Alignment.CenterStart), size = 17, lines = 2, least = 11) } else Spacer(Modifier.height(BREAK))
    if (place != null) {
        Two({ ActOn(next.sleep, it, ready, show, {}, onAct) }, { ActOn(place.go, it, ready, show, {}, onAct) })
        return
    }
    val deed = when {
        lesson != null -> plainDeed("Learn", "", lesson.picture)
        game.summary != null -> plainDeed("New run", "", R.drawable.icon_sprint)
        else -> plainDeed("Go in", "Quietly", R.drawable.icon_walk)
    }
    One { modifier ->
        BigButton(deed, modifier, ready, null, {}) {
            when {
                lesson != null -> onAct(lesson.choice)
                game.summary != null -> onNewRun()
                else -> onGoIn()
            }
        }
    }
}

/** For a button outside of a building, which takes no turns and makes no noise. */
internal fun plainDeed(name: String, line: String, picture: Int, warning: Boolean = false, hold: Boolean = false) =
    Deed(name, line, picture, 0, 0, FREE, ANY, warning = warning, hold = hold, words = if (line.isEmpty()) name else "$name, $line")

private val FREE = Price(0, 0)
private val ANY = Choice(GameAction.Search(SearchCare.FAST), "", null, null, 0, 0, FREE, null)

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

/** Over the bottom of the map. A long text gets smaller letters. */
@Composable
private fun News(news: String, modifier: Modifier) {
    Box(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp).heightIn(max = 78.dp.grown()), contentAlignment = Alignment.BottomCenter) {
        if (news.isNotEmpty()) Words(news, size = 17, color = Look.paper, lines = 4, least = 11, align = TextAlign.Center, glow = true)
    }
}
