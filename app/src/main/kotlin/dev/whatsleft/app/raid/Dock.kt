package dev.whatsleft.app.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.R
import kotlin.math.ceil
import kotlinx.coroutines.delay

/** How long a finger has to stay on a button that asks for it. */
internal const val HOLD = 400L

private val BUTTON = 102.dp
internal val CHIP = 50.dp

/** With more than this many, the row scrolls. */
private const val MOST_CHIPS = 5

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
internal fun Head(name: String, line: String, warning: Boolean = false) {
    Row(Modifier.fillMaxWidth().height(30.dp.grown()), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Words(name, Modifier.alignByBaseline(), size = 22, bold = true, lines = 1)
        Words(line, Modifier.weight(1f).alignByBaseline(), size = 16, color = if (warning) Look.danger else Look.soft, lines = 1, least = 8)
    }
}

/** Everything in reach, one chip each. All are equally wide. When they don't all fit, the next one peeks in. */
@Composable
internal fun Chips(chips: List<Subject>, chosen: Pick, onPick: (Pick) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(CHIP.grown())) {
        val shown = if (chips.size > MOST_CHIPS) MOST_CHIPS - 0.5f else chips.size.toFloat().coerceAtLeast(3f)
        val wide = (maxWidth - GAP * (ceil(shown) - 1)) / shown
        val scroll = rememberScrollState()
        val at = chips.indexOfFirst { it.pick == chosen }
        val step = with(LocalDensity.current) { (wide + GAP).toPx() }
        // Whatever is chosen on the map comes into view.
        LaunchedEffect(chosen, chips.size) { if (at >= 0) scroll.scrollTo((step * (at - 1.5f)).toInt().coerceAtLeast(0)) }
        Row(
            if (chips.size > MOST_CHIPS) Modifier.horizontalScroll(scroll) else Modifier,
            Arrangement.spacedBy(GAP),
        ) {
            for (chip in chips) {
                Box(Modifier.width(wide).fillMaxHeight()) { Chip(chip, chip.pick == chosen, tight = wide < 96.dp) { onPick(chip.pick) } }
            }
        }
    }
}

@Composable
private fun Chip(chip: Subject, chosen: Boolean, tight: Boolean, onPick: () -> Unit) {
    val foe = chip.foe
    val back = if (foe != null) (if (chosen) Look.danger else Look.deadChip) else if (chosen) Look.ink else Look.chip
    val front = if (foe != null) (if (chosen) Color.White else Look.deadInk) else if (chosen) Look.paper else Look.ink
    val label = listOfNotNull(chip.title.takeIf { chip.pick != Pick.Here } ?: "This room", chip.label, chip.detail).joinToString()
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(back)
            .selectable(chosen, role = Role.RadioButton, onClick = onPick)
            .clearAndSetSemantics {
                contentDescription = label
                selected = chosen
                role = Role.RadioButton
                onClick { onPick(); true }
            }
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            foe != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badge(chip.label.orEmpty(), 20.dp, back = if (chosen) Color.White else Look.deadInk, front = if (chosen) Look.danger else Color.White)
                    Words(foe.soon, size = 15, bold = true, color = front, lines = 1, least = 10)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(foe.most) { Spacer(Modifier.size(11.dp, 6.dp).background(front.copy(alpha = if (it < foe.health) 1f else 0.28f), RoundedCornerShape(2.dp))) }
                }
            }
            chip.pick == Pick.Prize || chip.pick == Pick.Feature -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Painted(chip.offer?.left?.picture?.takeIf { chip.pick == Pick.Feature } ?: R.drawable.icon_loot, Modifier.size(26.dp))
                Words(chip.title.replaceFirst(' ', '\n'), size = 14, color = front, lines = 2, least = 8, wraps = false)
            }
            chip.pick == Pick.Here -> Words("This room", color = front, lines = 2, least = 11, align = TextAlign.Center)
            tight -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                LetterBadge(chip, chosen, 21.dp)
                Words(chip.chipName(), size = 14, color = front, lines = 1, least = 8)
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                LetterBadge(chip, chosen, 24.dp)
                // Two words go on two lines, and no word is ever broken.
                Words(chip.chipName().replaceFirst(' ', '\n'), size = 15, color = front, lines = 2, least = 8, wraps = false)
            }
        }
    }
}

private fun Subject.chipName() = if (title == UNSEEN) "Unseen" else title

@Composable
private fun LetterBadge(chip: Subject, chosen: Boolean, size: Dp) =
    Badge(chip.label.orEmpty(), size, back = if (chosen) Look.lamp else Look.ink, front = if (chosen) Look.ink else Look.paper)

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
 * for the last turn does nothing. [onTouch] hears when a finger goes down and up. [swap] sits in the corner, beside the price.
 */
@Composable
internal fun BigButton(
    deed: Deed, modifier: Modifier, ready: Boolean, show: Show?, onTouch: (Boolean) -> Unit, swap: (@Composable () -> Unit)? = null, onAct: () -> Unit,
) {
    val enabled = deed.choice != null
    val canAct by rememberUpdatedState(ready && enabled)
    val act by rememberUpdatedState(onAct)
    val touch by rememberUpdatedState(onTouch)
    var down by remember { mutableStateOf(false) }
    val motion = show?.motion?.takeIf { deed.choice != null && show.pressed == deed.choice.action }
    Box(modifier.fillMaxHeight()) {
        Box(
            Modifier.fillMaxSize().padding(bottom = EDGE).offset(y = if (down) EDGE else 0.dp)
                .pointerInput(deed.hold, enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown()
                        down = true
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
                            down = false
                            touch(false)
                        }
                    }
                }
                .clearAndSetSemantics {
                    contentDescription = deed.words
                    role = Role.Button
                    testTag = "big"
                    // One who listens to the screen has heard what it does, so there a tap is enough.
                    if (enabled) onClick { if (canAct) act(); canAct } else disabled()
                }
                .alpha(if (enabled) 1f else 0.42f)
                .drawBehind { drawRoundRect(Look.edge, Offset(0f, if (down) 0f else EDGE.toPx()), size, CornerRadius(16.dp.toPx())) }
                .clip(CARD).background(Look.card)
                .then(if (motion != null && show != null) Modifier.fills(motion, show::now) else Modifier)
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
        if (swap != null) Box(Modifier.align(Alignment.BottomEnd).padding(bottom = EDGE)) { swap() }
    }
}

/** A dot for each turn, the noise, the energy, and in red the health that pays for missing energy. */
@Composable
private fun Price(deed: Deed) {
    Row(Modifier.padding(start = 3.dp).height(20.dp.grown()), Arrangement.spacedBy(if (deed.price.energy > 0 && deed.price.health > 0) 9.dp else 13.dp), Alignment.CenterVertically) {
        if (deed.turns > 0) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(deed.turns) { Spacer(Modifier.size(8.dp).background(Look.ink, CircleShape)) } }
        if (deed.hours > 0) Amount(Icons.sun, "${deed.hours} h")
        if (deed.scrap > 0) Amount(Icons.scrap, "−${deed.scrap}")
        if (deed.quiet) Amount(Icons.hush, "Quiet", Look.quiet)
        if (deed.noise > 0) Amount(Icons.sound, "+${deed.noise}")
        if (deed.price.energy > 0) Amount(Icons.bolt, "−${deed.price.energy}")
        if (deed.price.health > 0) Amount(Icons.heart, "−${deed.price.health}", Look.danger)
    }
}

@Composable
private fun Amount(icon: Icon, amount: String, color: Color = Look.ink) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Picture(icon, 17.dp, color)
        Words(amount, color = color, bold = true, lines = 1, least = 11)
    }
}

/** The lamp's light sweeps over the button while its action is shown, one part for each turn. */
private fun Modifier.fills(motion: Motion, now: () -> Int) = drawBehind {
    val share = if (motion.strokes.isEmpty()) 1f else motion.drawn(now()) / motion.strokes.size
    drawRect(Look.lamp, size = Size(size.width * share, size.height), alpha = 0.45f)
}

/** Changes what the button beside it does, and shows what it would do then: a picture, the letter of a door, or a target. */
@Composable
internal fun Switch(next: Swap, onSwitch: () -> Unit) {
    val words = next.words
    Box(
        Modifier.size(48.dp).clickable(onClick = onSwitch, role = Role.Switch)
            .clearAndSetSemantics {
                contentDescription = words
                role = Role.Switch
                onClick { onSwitch(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(37.dp, 34.dp).background(Look.chip, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            when {
                next.letter != null -> Badge(next.letter, 24.dp, back = Look.ink, front = Look.paper)
                next.picture != null -> Painted(next.picture, Modifier.size(28.dp))
                else -> Picture(Icons.target, 24.dp, Look.ink)
            }
        }
    }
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
