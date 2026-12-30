package dev.whatsleft.app.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.R
import kotlinx.coroutines.delay

/** How long a finger has to stay on a button that asks for it. */
internal const val HOLD = 400L

private val BUTTON = 102.dp
private val MOVES = 124.dp
private val END = 52.dp

/** More turns than this are a number. */
private const val MOST_DOTS = 4

/** The paper at the bottom. The two buttons and the bar are always there, so they never move. */
@Composable
internal fun Dock(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth()
            .background(Look.paper, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .navigationBarsPadding().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp),
        content = content,
    )
}

/** What is chosen, and one line about it. */
@Composable
internal fun Head(name: String, line: String, warning: Boolean = false, actions: Meter? = null) {
    Row(Modifier.fillMaxWidth().height(30.dp.grown()), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Words(name, Modifier.alignByBaseline(), size = 22, bold = true, lines = 1)
        Words(line, Modifier.weight(1f).alignByBaseline(), size = 16, color = if (warning) Look.danger else Look.soft, lines = 1, least = 8)
        if (actions != null) Actions(actions, Look.ink, 13.dp)
    }
}

/** One dot for each action of this turn, and only a ring for one that is used up. */
@Composable
internal fun Actions(actions: Meter, ring: Color, size: Dp) {
    Row(Modifier.clearAndSetSemantics { contentDescription = "${actions.value} of ${actions.max} actions left" }, Arrangement.spacedBy(size / 3)) {
        for (index in 0 until actions.max) Box(Modifier.size(size).background(if (index < actions.value) Look.lamp else Color.Transparent, CircleShape).border(1.5.dp, ring, CircleShape))
    }
}

@Composable
internal fun Badge(label: String, size: Dp, back: Color, front: Color) {
    Box(Modifier.size(size.grown()).background(back, CircleShape), contentAlignment = Alignment.Center) {
        Words(label, size = if (size < 22.dp) 13 else 14, bold = true, color = front, plain = true, lines = 1)
    }
}

/** The two big buttons. An empty place stays empty, and nothing moves up to fill it. */
@Composable
internal fun Two(left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(BUTTON.grown() + EDGE), Arrangement.spacedBy(10.dp)) {
        left(Modifier.weight(1f))
        right(Modifier.weight(1f))
    }
}

/** One button as wide as the two, where there is only one thing to do. */
@Composable
internal fun One(button: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(BUTTON.grown() + EDGE)) { button(Modifier.weight(1f)) }
}

private val EDGE = 3.dp

/** A name with more letters than this needs the place of the picture when the price is long. */
private const val SHORT = 8

/** A line with more letters than this goes on two. */
private const val LONG = 24
private val CARD = RoundedCornerShape(16.dp)

@Composable
internal fun NoButton(modifier: Modifier) = Spacer(
    modifier.fillMaxHeight().padding(bottom = EDGE).drawBehind {
        val wide = 2.dp.toPx()
        drawRoundRect(
            Look.line, Offset(wide, wide) / 2f, Size(size.width - wide, size.height - wide), CornerRadius(16.dp.toPx()),
            style = Stroke(wide, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()))),
        )
    },
)

/**
 * A picture, a name, one line and the price. [ready] is false for a moment after something moved, so that a tap meant
 * for the last turn does nothing. [onTouch] hears when a finger goes down and up.
 */
@Composable
internal fun BigButton(
    deed: Deed, modifier: Modifier, ready: Boolean, show: Show?, onTouch: (Boolean) -> Unit, onAct: () -> Unit,
) {
    val enabled = deed.choice != null
    val motion = show?.motion?.takeIf { deed.choice != null && show.pressed == deed.choice.action }
    var down by remember { mutableStateOf(false) }
    Box(modifier.fillMaxHeight()) {
        Box(
            Modifier.fillMaxSize().padding(bottom = EDGE).offset(y = if (down) EDGE else 0.dp).presses(deed, ready, { down = it; onTouch(it) }, onAct)
                .alpha(if (enabled) 1f else 0.42f)
                .drawBehind { drawRoundRect(Look.edge, Offset(0f, if (down) 0f else EDGE.toPx()), size, CornerRadius(16.dp.toPx())) }
                .clip(CARD).background(Look.card)
                .then(if (motion != null) Modifier.fills(motion, show::now) else Modifier)
                .padding(horizontal = 10.dp, vertical = 9.dp),
        ) {
            Column(Modifier.fillMaxSize(), Arrangement.SpaceBetween) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Painted(deed.picture, Modifier.size(50.dp.grown()))
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        Words(deed.name, size = 19, bold = true, lines = 1, least = 12)
                        Words(deed.line, size = 15, color = if (deed.warning) Look.danger else Look.soft, bold = deed.warning, lines = if (deed.line.length > LONG) 2 else 1, least = 9)
                    }
                }
                Price(deed)
            }
        }
    }
}

/** Hears a finger and says what the button does. One that has to be held does nothing before that. */
@Composable
private fun Modifier.presses(deed: Deed, ready: Boolean, onTouch: (Boolean) -> Unit, onAct: () -> Unit): Modifier {
    val enabled = deed.choice != null
    val canAct by rememberUpdatedState(ready && enabled)
    val act by rememberUpdatedState(onAct)
    val touch by rememberUpdatedState(onTouch)
    return pointerInput(deed.hold, enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            awaitFirstDown()
            touch(true)
            try {
                if (deed.hold) {
                    val early = try {
                        withTimeout(HOLD) { waitForUpOrCancellation() }
                        true
                    } catch (_: PointerEventTimeoutCancellationException) {
                        false
                    }
                    if (!early && canAct) act()
                } else if (waitForUpOrCancellation() != null && canAct) {
                    act()
                }
            } finally {
                touch(false)
            }
        }
    }.clearAndSetSemantics {
        contentDescription = deed.words
        role = Role.Button
        testTag = "big"
        // One who listens to the screen has heard what it does, so there a tap is enough.
        if (enabled) onClick { if (canAct) act(); canAct } else disabled()
    }
}

/** What can be done, in one place that is always as high: one or two large buttons, up to four small ones, or up to six in three columns. */
@Composable
internal fun Moves(deeds: List<Deed?>, button: @Composable (Deed, Modifier, Fit) -> Unit) {
    Column(Modifier.fillMaxWidth().height(MOVES.grown() + EDGE * 2), Arrangement.spacedBy(6.dp)) {
        val fit = if (deeds.size > 4) Fit.THIRD else if (deeds.size > 2) Fit.SMALL else Fit.LARGE
        val across = if (fit == Fit.THIRD) 3 else 2
        for (row in if (deeds.isEmpty()) listOf(listOf(null, null)) else deeds.chunked(across)) {
            Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(if (across == 3) 8.dp else 10.dp)) {
                for (deed in row) if (deed == null) NoButton(Modifier.weight(1f)) else button(deed, Modifier.weight(1f), fit)
                if (fit != Fit.LARGE) repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** How much of it a button gets. */
internal enum class Fit { LARGE, SMALL, THIRD }

/** The same as a [BigButton] in half of its height. A [narrow] one has its price on a line of its own. */
@Composable
internal fun SmallButton(deed: Deed, modifier: Modifier, narrow: Boolean, ready: Boolean, show: Show?, onTouch: (Boolean) -> Unit, tight: Boolean = false, onAct: () -> Unit) {
    val enabled = deed.choice != null
    var down by remember { mutableStateOf(false) }
    val motion = show?.motion?.takeIf { deed.choice != null && show.pressed == deed.choice.action }
    Box(modifier.fillMaxHeight()) {
        Row(
            Modifier.fillMaxSize().padding(bottom = EDGE).offset(y = if (down) EDGE else 0.dp).presses(deed, ready, { down = it; onTouch(it) }, onAct)
                .alpha(if (enabled) 1f else 0.42f)
                .drawBehind { drawRoundRect(Look.edge, Offset(0f, if (down) 0f else EDGE.toPx()), size, CornerRadius(14.dp.toPx())) }
                .clip(RoundedCornerShape(14.dp)).background(Look.card)
                .then(if (motion != null) Modifier.fills(motion, show::now) else Modifier)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
        ) {
            if (narrow) return@Row Narrow(deed)
            // With a long price the name needs the room more than the picture does.
            val parts = deed.parts
            if (parts < if (deed.name.length <= SHORT) 4 else if (tight) 2 else 3) Painted(deed.picture, Modifier.size(if (parts > 2) 22.dp else 36.dp))
            Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    val letters = LocalDensity.current.run { Density(density, if (parts > 2 || tight && deed.name.length > SHORT) minOf(fontScale, 1f) else fontScale) }
                    CompositionLocalProvider(LocalDensity provides letters) { Words(deed.name, Modifier.weight(1f), size = 17, bold = true, lines = 1, least = if (tight) 7 else 8) }
                    if (enabled) Price(deed, small = true, tight = tight && deed.name.length > SHORT)
                }
                Words(deed.line, size = 14, color = if (deed.warning) Look.danger else Look.soft, bold = deed.warning, lines = 1, least = 8)
            }
        }
    }
}

@Composable
private fun RowScope.Narrow(deed: Deed) = Column(Modifier.weight(1f)) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Painted(deed.picture, Modifier.size(19.dp))
        Words(deed.name, Modifier.weight(1f), size = 15, bold = true, lines = 1, least = 8)
    }
    Words(deed.line, size = 13, color = if (deed.warning) Look.danger else Look.soft, bold = deed.warning, lines = 1, least = 8)
    if (deed.choice != null && deed.parts > 0) CompositionLocalProvider(LocalDensity provides LocalDensity.current.run { Density(density, minOf(fontScale, 1f)) }) { Parts(deed, small = true, high = 14.dp) }
}

/** Under the moves, and always there: how to walk, in a fight how to [guard], and the end of the turn. The end is red when it hurts. */
@Composable
internal fun EndRow(end: Deed?, guard: Deed?, sneaks: Boolean, steps: String, onPace: () -> Unit, ready: Boolean, show: Show, onTouch: (Deed?) -> Unit, onAct: (Deed) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(END.grown() + EDGE), Arrangement.spacedBy(8.dp)) {
        val pace = if (sneaks) "Sneak" else "Walk"
        Row(
            Modifier.width(if (guard == null) 126.dp else 92.dp).fillMaxHeight().padding(bottom = EDGE).clip(RoundedCornerShape(14.dp)).background(Look.chip).clickable(onClick = onPace, role = Role.Switch)
                .clearAndSetSemantics {
                    contentDescription = "Pace: $pace, $steps"
                    role = Role.Switch
                    onClick { onPace(); true }
                }.padding(horizontal = 8.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Painted(if (sneaks) R.drawable.icon_sneak else R.drawable.icon_walk, Modifier.size((if (guard == null) 32.dp else 26.dp).grown()))
            Column(Modifier.weight(1f)) {
                Words(pace, size = 16, bold = true, lines = 1, least = 10)
                Words(steps, size = 13, color = Look.soft, lines = 1, least = 8)
            }
        }
        if (guard != null) SmallButton(guard, Modifier.width(176.dp), narrow = false, tight = true, ready = ready, show = show, onTouch = { onTouch(if (it) guard else null) }) { onAct(guard) }
        if (end == null) return@Row Spacer(Modifier.weight(1f))
        var down by remember { mutableStateOf(false) }
        val motion = show.motion?.takeIf { end.choice != null && show.pressed == end.choice.action }
        val front = Look.paper
        Row(
            Modifier.weight(1f).fillMaxHeight().padding(bottom = EDGE).presses(end, ready, { down = it; onTouch(if (it) end else null) }) { onAct(end) }.alpha(if (down) 0.8f else 1f)
                .clip(RoundedCornerShape(14.dp)).background(if (end.warning) Look.danger else Look.ink)
                .then(if (motion != null) Modifier.fills(motion, show::now) else Modifier)
                .padding(horizontal = if (guard == null) 12.dp else 9.dp),
            Arrangement.spacedBy(if (guard == null) 10.dp else 5.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Words(end.name, size = 18, bold = true, color = front, lines = 1, least = 10)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Words(end.line, Modifier.weight(1f), size = 14, color = front.copy(alpha = 0.85f), lines = 1, least = 8)
                    if (guard != null) Costs(end, front, small = true)
                }
            }
            if (guard == null) Costs(end, front, small = false)
        }
    }
}

/** What the end of the turn takes when the hour strikes with it. */
@Composable
private fun Costs(end: Deed, front: Color, small: Boolean) {
    if (end.price.energy > 0) Amount(Icons.bolt, "−${end.price.energy}", front, small)
    if (end.price.health > 0) Amount(Icons.heart, "−${end.price.health}", if (end.warning) front else Look.alarm, small)
}

/** A dot for each turn, or their number when there are many, the noise, the energy, and in red the health that pays for missing energy. Noise that draws somebody is red too. */
@Composable
private fun Price(deed: Deed, small: Boolean = false, tight: Boolean = false) {
    if (!tight && deed.parts < if (small) 3 else 4) return Parts(deed, small)
    // A long price doesn't grow with the letters of the phone, or there would be no room for the rest.
    CompositionLocalProvider(LocalDensity provides LocalDensity.current.run { Density(density, minOf(fontScale, 1f)) }) { Parts(deed, small = true) }
}

private val Deed.parts get() = listOf(turns > 0, noise > 0, price.energy > 0, price.health + bites > 0).count { it }

@Composable
private fun Parts(deed: Deed, small: Boolean, high: Dp = 20.dp) {
    Row((if (small) Modifier else Modifier.padding(start = 3.dp)).height(high.grown()), Arrangement.spacedBy(if (small) 5.dp else if (deed.price.energy > 0 && deed.price.health > 0) 9.dp else 13.dp), Alignment.CenterVertically) {
        if (deed.turns > MOST_DOTS) Words(turns(deed.turns), bold = true, lines = 1, least = 11)
        if (deed.turns in 1..MOST_DOTS) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(deed.turns) { Spacer(Modifier.size(8.dp).background(Look.ink, CircleShape)) } }
        if (deed.hours > 0) Amount(Icons.sun, "${deed.hours} h", small = small)
        if (deed.scrap > 0) Amount(Icons.scrap, "−${deed.scrap}", small = small)
        if (deed.quiet) Amount(Icons.hush, "Quiet", Look.quiet, small = small)
        if (deed.noise > 0) Amount(Icons.sound, "+${deed.noise}", if (deed.isLoud) Look.danger else Look.ink, small = small)
        if (deed.price.energy > 0) Amount(Icons.bolt, "−${deed.price.energy}", small = small)
        if (deed.price.health + deed.bites > 0) "−${deed.price.health + deed.bites}".let { if (deed.isDeadly) Deadly(it, small) else Amount(Icons.heart, it, Look.danger, small = small) }
    }
}

/** Bites that can kill stand out from those that only hurt. */
@Composable
private fun Deadly(amount: String, small: Boolean) = Box(Modifier.background(Look.danger, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp)) { Amount(Icons.heart, amount, Look.paper, small) }

@Composable
private fun Amount(icon: Icon, amount: String, color: Color = Look.ink, small: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (small) 2.dp else 4.dp)) {
        Picture(icon, if (small) 13.dp else 17.dp, color)
        Words(amount, size = if (small) 13 else 15, color = color, bold = true, lines = 1, least = if (small) 8 else 11)
    }
}

/** The lamp's light sweeps over the button while its action is shown, one part for each turn. */
private fun Modifier.fills(motion: Motion, now: () -> Int) = drawBehind {
    val share = if (motion.strokes.isEmpty()) 1f else motion.drawn(now()) / motion.strokes.size
    drawRect(Look.lamp, size = Size(size.width * share, size.height), alpha = 0.45f)
}

/** What the bar opens. */
internal enum class Panel(val title: String, val picture: Int) {
    PACK("Pack", R.drawable.icon_pack),
    BUILD("Build", R.drawable.icon_build),
    JOURNAL("Journal", R.drawable.icon_journal),
    MORE("More", R.drawable.icon_settings),
}

/** [hungry] puts a dot on the pack: there is food in it, and it is time to eat. */
@Composable
internal fun Bar(open: Panel?, pack: String?, hungry: Boolean = false, allowed: (Panel) -> Boolean, onPackPlaced: (LayoutCoordinates) -> Unit, onOpen: (Panel) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Look.line))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(56.dp.grown())) {
            for (panel in Panel.entries) BarButton(panel, panel == open, allowed(panel), if (panel == Panel.PACK && pack != null) "Pack $pack" else panel.title, if (panel == Panel.PACK) onPackPlaced else null, dot = hungry && panel == Panel.PACK) { onOpen(panel) }
        }
    }
}

@Composable
private fun RowScope.BarButton(panel: Panel, open: Boolean, enabled: Boolean, title: String, onPlaced: ((LayoutCoordinates) -> Unit)?, dot: Boolean, onOpen: () -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxHeight().alpha(if (enabled) 1f else 0.42f).selectable(open, enabled, Role.Tab, onClick = onOpen).semantics(mergeDescendants = true) {},
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Box {
            Painted(panel.picture, Modifier.size(32.dp).then(if (onPlaced != null) Modifier.onGloballyPositioned(onPlaced) else Modifier))
            if (dot) Spacer(Modifier.align(Alignment.TopEnd).offset(x = 6.dp).size(12.dp).background(Look.danger, CircleShape).semantics { contentDescription = "Time to eat" })
        }
        Words(title, size = 14, color = if (open) Look.ink else Look.soft, bold = open, lines = 1, least = 9)
    }
}

/** For a moment after something moved, a tap was meant for the last turn. */
@Composable
internal fun settled(show: Show, pause: Long): Boolean {
    var quiet by remember(show) { mutableIntStateOf(0) }
    LaunchedEffect(show, show.busy) {
        if (show.busy) return@LaunchedEffect
        if (show.fresh) delay(pause)
        quiet = 1
    }
    return quiet == 1 && !show.busy
}
