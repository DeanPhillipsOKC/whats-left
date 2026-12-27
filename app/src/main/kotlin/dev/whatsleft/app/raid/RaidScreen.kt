package dev.whatsleft.app.raid

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import dev.whatsleft.app.R
import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.RaidStatus
import kotlin.math.ceil
import kotlinx.coroutines.delay

/** Height of a line of text, as a share of the size of its letters. */
private const val LINE = 1.05f

/** As wide as the phone, and always the same height. So the map never moves or changes size. */
private val MAP = 372.dp

/** With this much health or less, it is shown as danger. */
internal const val LOW = 3

/** The floor plan comes first, with a little status above it and every button within reach of a thumb. */
@Composable
fun RaidScreen(game: RaidGame, onGoIn: () -> Unit, onChoose: (Choice) -> Unit, onNewRun: () -> Unit, onOpenMore: () -> Unit, speaker: Speaker = Silence) {
    val show = play(game, speaker)
    var map by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var pack by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // The words and buttons wait for the motion to end, and a tap ends it. The meters follow it.
    val shown = if (show.busy) show.before else game
    val view = shown.view
    val summary = shown.summary
    Column(
        Modifier.fillMaxSize().background(colorResource(R.color.paper)).flashes(show).tapFinishes(show).safeDrawingPadding().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Status(view, show)
        // Loot falls from the plan into the pack, in front of whatever is between them.
        FloorPlan(
            game.view.plan, game.traces, game.motion, show::now,
            Modifier.fillMaxWidth().height(MAP).zIndex(1f).onGloballyPositioned { map = it },
            pack = { map?.takeIf { it.isAttached }?.let { from -> pack?.takeIf { it.isAttached }?.let { from.localPositionOf(it, it.size.center.toOffset()) } } },
        )
        News(if (shown.opening == null && !show.busy) game.news else emptyList())
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomStart) {
            if (shown.opening != null) {
                Opening(shown.opening, onGoIn)
            } else if (view.status == RaidStatus.ACTIVE) {
                CompositionLocalProvider(LocalShow provides show) { Actions(shown, onChoose, onOpenMore, onPackPlaced = { pack = it }) }
            } else if (view.next != null) {
                // Choosing what to learn puts new buttons under the finger.
                key(view.next.lessons.isEmpty()) { Between(view.next, onChoose) }
            } else if (summary != null) {
                RunOver(summary, onNewRun, onOpenMore)
            }
        }
    }
}

/** The edge of the screen turns red for a moment when a hit lands. */
@Composable
private fun Modifier.flashes(show: Show): Modifier {
    val danger = colorResource(R.color.danger)
    return drawWithContent {
        drawContent()
        val alpha = (show.motion?.flash(show.now) ?: 0f) * 0.75f
        if (alpha <= 0f) return@drawWithContent
        val deep = 56.dp.toPx()
        val colors = listOf(danger, danger.copy(alpha = 0f))
        drawRect(Brush.verticalGradient(colors, 0f, deep), Offset.Zero, Size(size.width, deep), alpha)
        drawRect(Brush.verticalGradient(colors, size.height, size.height - deep), Offset(0f, size.height - deep), Size(size.width, deep), alpha)
        drawRect(Brush.horizontalGradient(colors, 0f, deep), Offset.Zero, Size(deep, size.height), alpha)
        drawRect(Brush.horizontalGradient(colors, size.width, size.width - deep), Offset(size.width - deep, 0f), Size(deep, size.height), alpha)
    }
}

/** All in pictures, with the same in words for a screen reader. */
@Composable
private fun Status(before: RaidView, show: Show) {
    val ink = colorResource(R.color.ink)
    val danger = colorResource(R.color.danger)
    // These only change a few times during a motion, and not on every frame.
    val motion = show.motion.takeIf { show.busy }
    val damage by remember(motion) { derivedStateOf { motion?.damageTaken(show.now) ?: 0 } }
    val turns by remember(motion) { derivedStateOf { motion?.turnsOver(show.now) ?: 0 } }
    val view = before.copy(
        turn = before.turn + turns, moreDeadIn = (before.moreDeadIn - turns).coerceAtLeast(0), health = before.health.copy(value = before.health.value - damage),
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth().height(22.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Words("${view.place}. ${view.building}", size = 18, bold = true)
            if (view.status == RaidStatus.ACTIVE) MoreDead(view)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
            Dabs("Health", Icons.heart, view.health, if (view.health.value <= LOW) danger else ink, Modifier.weight(1f))
            Dabs("Stamina", Icons.bolt, view.stamina, ink, Modifier.weight(1f))
        }
        NoiseMeter(view.noise, view.noiseMarks)
    }
}

/** One dot for each turn until then. */
@Composable
private fun MoreDead(view: RaidView) {
    val close = view.moreDeadIn <= CLOSE
    val color = colorResource(if (close) R.color.danger else R.color.ink)
    val words = listOfNotNull("Turn ${view.turn}", "More dead in ${turns(view.moreDeadIn)}", view.warning).joinToString(". ")
    Row(
        Modifier.clearAndSetSemantics { contentDescription = words },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Words("More dead", color = color, bold = close)
        Dots(view.moreDeadIn, color)
    }
}

@Composable
private fun Dots(count: Int, color: Color) {
    val (dot, gap) = 6.dp to 2.5.dp
    Canvas(Modifier.size(((dot + gap) * count - gap).coerceAtLeast(0.dp), dot)) {
        repeat(count) { drawCircle(color, size.height / 2, Offset(size.height / 2 + it * (dot + gap).toPx(), size.height / 2)) }
    }
}

/** An ink dab for each point, and a pale one for each that is missing. */
@Composable
private fun Dabs(name: String, icon: Icon, meter: Meter, color: Color, modifier: Modifier) {
    val tone = colorResource(R.color.tone)
    Row(
        modifier.clearAndSetSemantics { contentDescription = "$name ${meter.value} of ${meter.max}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Picture(icon, 18.dp, color)
        Canvas(Modifier.weight(1f).height(13.dp)) {
            val wide = size.width / meter.max
            for (index in 0 until meter.max) {
                val hand = Hand(name.hashCode() + index)
                val dab = Rect(Offset(index * wide + density, 0f), Size(wide - 3 * density, size.height))
                shape(hand.shake(dab.corners(), 0.9f * density, 7 * density, closed = true), if (index < meter.value) color else tone, if (index < meter.value) 1f else 0.2f)
            }
        }
    }
}

@Composable
private fun NoiseMeter(noise: Meter, marks: List<NoiseMark>) {
    val ink = colorResource(R.color.ink)
    val danger = colorResource(R.color.danger)
    val color = if (marks.any { noise.value >= it.at }) danger else ink
    val words = "Noise ${noise.value} of ${noise.max}. " + marks.joinToString { "${it.at} ${it.what}" }
    Row(
        Modifier.clearAndSetSemantics { contentDescription = words },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Picture(Icons.sound, 18.dp, color)
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Canvas(Modifier.fillMaxWidth().height(14.dp).inkBox("Noise")) {
                fun across(value: Int) = size.width * value / noise.max
                inkBar(Size(across(noise.value), size.height), color)
                for (mark in marks) {
                    val x = across(mark.at)
                    brush(Hand(mark.at), listOf(Offset(x, -3.dp.toPx()), Offset(x, size.height + 3.dp.toPx())), 2.2.dp.toPx(), ink)
                }
            }
            // Each label ends under its own mark.
            Row(Modifier.fillMaxWidth()) {
                marks.forEachIndexed { index, mark ->
                    val width = mark.at - if (index == 0) 0 else marks[index - 1].at
                    Box(Modifier.weight(width.toFloat()), contentAlignment = Alignment.CenterEnd) {
                        Words(mark.what, size = 12, lines = 1)
                    }
                }
                val rest = noise.max - marks.last().at
                if (rest > 0) Spacer(Modifier.weight(rest.toFloat()))
            }
        }
    }
}

@Composable
private fun News(news: List<String>) {
    Box(Modifier.fillMaxWidth().height(46.dp), contentAlignment = Alignment.CenterStart) {
        Words(news.joinToString(" "), lines = 3)
    }
}

/** The building's story, read at the door. */
@Composable
private fun Opening(story: String, onGoIn: () -> Unit) {
    val ready = readyToTap()
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Words(story, size = 20)
        BigButton("Go in", ready, onGoIn)
    }
}

/** The list of actions or the open pack, with the button that switches between them always in the same place. */
@Composable
private fun Actions(game: RaidGame, onChoose: (Choice) -> Unit, onOpenMore: () -> Unit, onPackPlaced: (LayoutCoordinates) -> Unit) {
    val view = game.view
    // Sorting out the pack takes several taps, so it stays open for them. When a fight starts, the dead come first.
    var packOpen by remember(view.fighting) { mutableStateOf(false) }
    // Stays with the one that was tapped as long as that is within reach. Until then the most urgent one is chosen.
    var picked by remember(view.fighting) { mutableStateOf<EnemyId?>(null) }
    Column(Modifier.fillMaxSize().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomStart) {
            if (packOpen) {
                Pack(view) { choice ->
                    packOpen = choice.action.sortsPack()
                    onChoose(choice)
                }
            } else {
                // A new list starts at its top, where the dead are.
                key(game) { Subjects(view, picked, onChoose, onPick = { picked = it }) }
            }
        }
        // Another weapon can nearly always be taken in hand, and anything can be dropped, so counting those would say nothing.
        val usable = view.packItems.count { item -> item.choices.any { it.action !is GameAction.HoldItem && !it.action.sortsPack() } }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val ready = if (usable > 0) ", $usable to use now" else ""
            val pack = if (packOpen) "Close pack" else "Open pack (${view.packSlots.words()}$ready)"
            PlainButton(pack, Modifier.weight(4f).onGloballyPositioned(onPackPlaced)) { packOpen = !packOpen }
            PlainButton("More", Modifier.weight(1f), onClick = onOpenMore)
        }
    }
}

@Composable
private fun Pack(view: RaidView, onChoose: (Choice) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (stat in view.stats) {
                Words("${stat.name} ${stat.value}${if (stat.raised) " ↑" else ""}", Modifier.alignByBaseline(), bold = stat.raised)
            }
        }
        view.learned?.let { Words("Learned: $it") }
        if (view.floorItems.isNotEmpty()) {
            Words("On the floor here", size = 16, bold = true)
            for (item in view.floorItems) ItemRow(item, onChoose)
            Words("In your pack", size = 16, bold = true)
        }
        if (view.packItems.isEmpty()) Words("Nothing in the pack yet")
        for (item in view.packItems) ItemRow(item, onChoose)
    }
}

@Composable
private fun ItemRow(item: Subject, onChoose: (Choice) -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item.item?.let(Icons::of)?.let { Picture(it, 28.dp, colorResource(R.color.ink)) }
        Column(Modifier.weight(1.3f)) {
            Words(item.title, bold = true)
            Words(item.detail, size = 12)
        }
        // Dropping is always the last column, so it is never where another button was.
        val used = item.choices.size + if (item.blocked == null) 0 else 1
        if (used < 2) Spacer(Modifier.weight(2f - used))
        item.blocked?.let { Box(Modifier.weight(1f)) { Words(it, size = 12) } }
        item.choices.forEach { choice -> ChoiceButton(choice, Modifier.weight(1f)) { onChoose(choice) } }
    }
}

/** Only moves things between the pack and the floor. */
private fun GameAction.sortsPack(): Boolean = this is GameAction.DropItem || this is GameAction.TakeItem

/**
 * Short lists sit at the bottom, near the thumb. The dead within reach are chips, and one set of buttons works on the
 * [chosen] one. In a fight whoever is out of reach scrolls, and otherwise a long list of ways does.
 */
@Composable
private fun Subjects(view: RaidView, chosen: EnemyId?, onChoose: (Choice) -> Unit, onPick: (EnemyId) -> Unit) {
    val gap = Arrangement.spacedBy(if (view.fighting) 4.dp else 6.dp)
    val (foes, others) = view.subjects.partition { it.foe != null && it.choices.isNotEmpty() }
    val target = foes.firstOrNull { it.foe?.id == chosen } ?: foes.minByOrNull { it.foe!!.wait }
    Column(Modifier.fillMaxWidth(), verticalArrangement = gap) {
        val rest = Modifier.weight(1f, fill = false)
        Column(
            Modifier.fillMaxWidth().then(if (view.fighting) rest else Modifier.heightIn(max = 220.dp)).verticalScroll(rememberScrollState()),
            verticalArrangement = gap,
        ) {
            val (dead, room) = others.partition { it.foe != null }
            // In a fight, those within reach come first, so that nobody else pushes them out.
            if (!view.fighting) for (subject in dead) SubjectRow(subject, onChoose)
            for (pair in foes.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pair.forEach { foe -> Chip(foe, foe == target, Modifier.weight(1f)) { onPick(foe.foe!!.id) } }
                    if (pair.size == 1 && foes.size > 1) Spacer(Modifier.weight(1f))
                }
            }
            if (view.fighting) for (subject in dead) SubjectRow(subject, onChoose)
            if (!view.fighting) target?.let { Buttons(it.choices, onChoose) }
            for (subject in room) SubjectRow(subject, onChoose)
        }
        if (view.fighting) target?.let { Buttons(it.choices, onChoose) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            view.slip?.let {
                Words(it.name, size = 12, bold = true)
                Cost(it, to = null, colorResource(R.color.ink))
            }
            view.outrun?.let { Words(it, size = 12) }
        }
        view.sprint?.let {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Words(it.name, size = 12, bold = true)
                Cost(it, to = null, colorResource(R.color.ink))
            }
        }
        Column(
            Modifier.fillMaxWidth().then(if (view.fighting) Modifier else rest).verticalScroll(rememberScrollState()),
            verticalArrangement = gap,
        ) {
            // The ways to the street are all narrow, so they come first and never scroll away.
            val (wide, narrow) = view.ways.partition { it.choices.size > 1 && view.slip == null }
            for (pair in narrow.chunked(2)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pair.forEach { NarrowWay(it, shared = view.slip != null, Modifier.weight(1f), onChoose) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            for (way in wide) WayRow(way, onChoose)
        }
    }
}

/** One of the dead within reach: its number on the map, a dab for each health, and how close it is to hitting. */
@Composable
private fun Chip(foe: Subject, chosen: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val danger = colorResource(R.color.danger)
    val paper = colorResource(R.color.paper)
    val ink = if (chosen) paper else danger
    Row(
        modifier.heightIn(min = 48.dp).inkBox("Chip ${foe.label}", fill = if (chosen) danger else colorResource(R.color.paper_lit), line = danger)
            .selectable(chosen, role = Role.RadioButton, onClick = onPick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(24.dp).background(ink, CircleShape), contentAlignment = Alignment.Center) {
            Words(foe.label.orEmpty(), color = if (chosen) danger else paper, bold = true)
        }
        Column {
            val health = foe.foe!!.health
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Words(foe.title, bold = true, color = ink, lines = 1)
                Row(Modifier.semantics { contentDescription = "$health health" }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(health) { Box(Modifier.size(9.dp, 7.dp).background(ink)) }
                }
            }
            Words(foe.foe.next, size = 12, bold = foe.urgent, color = ink, lines = 1)
        }
    }
}

/** A way with one thing to do at most, or slipping and sprinting past during a fight. Two fit side by side. With [shared], what it takes is written above. */
@Composable
private fun NarrowWay(way: Subject, shared: Boolean, modifier: Modifier, onChoose: (Choice) -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Badge(way.label.orEmpty(), colorResource(R.color.ink))
        if (way.choices.isEmpty()) {
            Column {
                Words(way.title, bold = true)
                Words(way.detail, size = 12)
            }
        }
        way.choices.forEach { choice ->
            if (choice.action is GameAction.SprintPast) {
                SprintButton(choice, way.title) { onChoose(choice) }
            } else {
                ChoiceButton(if (shared) choice.copy(name = way.title) else choice, Modifier.weight(1f), to = way.title.takeIf { !shared }, short = shared) { onChoose(choice) }
            }
        }
    }
}

/** Only what it takes in stamina, next to the button for slipping past the same way. */
@Composable
private fun SprintButton(choice: Choice, to: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).inkBox("${choice.name} $to", fill = colorResource(R.color.paper_lit))
            .clickable(role = Role.Button, onClickLabel = "${choice.name} to $to", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Amount(Icons.bolt, "−${choice.stamina}", colorResource(R.color.ink))
    }
}

/** A way with several things to do takes a whole line. */
@Composable
private fun WayRow(way: Subject, onChoose: (Choice) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Badge(way.label.orEmpty(), colorResource(R.color.ink))
        Column(Modifier.weight(1f)) {
            Words(way.title, bold = true)
            Words(way.detail, size = 12)
        }
        Row(Modifier.weight(if (way.choices.size < 3) 2.4f else 4.2f).heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            way.choices.forEach { choice -> ChoiceButton(choice, Modifier.weight(if (choice.effect == null) 1f else 1.4f)) { onChoose(choice) } }
        }
    }
}

@Composable
private fun SubjectRow(subject: Subject, onChoose: (Choice) -> Unit) {
    val danger = colorResource(R.color.danger)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            subject.label?.let { Badge(it, danger) }
            Words(subject.title, bold = true)
            Words(subject.detail, color = if (subject.urgent) danger else null, lines = 1)
        }
        if (subject.choices.isNotEmpty()) Buttons(subject.choices, onChoose)
    }
}

@Composable
private fun Buttons(choices: List<Choice>, onChoose: (Choice) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        choices.forEach { choice ->
            // Two always fit. Of three, one with more words gets more room.
            val weight = if (choices.size < 3) 1f else maxOf(choice.name.length, if (choice.effect == null) 10 else 14).toFloat()
            ChoiceButton(choice, Modifier.weight(weight)) { onChoose(choice) }
        }
    }
}

@Composable
private fun Badge(label: String, color: Color) {
    Box(Modifier.size(20.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Words(label, size = 12, color = colorResource(R.color.paper), bold = true)
    }
}

@Composable
private fun ChoiceButton(choice: Choice, modifier: Modifier, to: String? = null, short: Boolean = false, onClick: () -> Unit) {
    val show = LocalShow.current
    val motion = show?.motion?.takeIf { show.pressed == choice.action }
    // While it fills with ink, the words under the ink turn light.
    val (paper, ink) = colorResource(R.color.paper) to colorResource(R.color.ink)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .inkBox(choice.name, fill = colorResource(R.color.paper_lit))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        ChoiceWords(choice, to, short, ink)
        if (motion != null) {
            Box(Modifier.matchParentSize().clearAndSetSemantics {}.fillsInStrokes(motion, show::now, ink), contentAlignment = Alignment.CenterStart) {
                ChoiceWords(choice, to, short, paper)
            }
        }
    }
}

/** One brush stroke for each turn, from left to right. Only what the ink has reached is drawn. */
private fun Modifier.fillsInStrokes(motion: Motion, now: () -> Int, ink: Color) = drawWithContent {
    val drawn = motion.drawn(now())
    val wide = size.width / motion.strokes.size
    clipRect(right = wide * drawn) {
        for (index in 0 until ceil(drawn).toInt()) {
            val stroke = Rect(Offset(index * wide, 0f), Size(wide, size.height)).deflate(1.5f * density)
            shape(Hand(index).shake(stroke.corners(), 1.2f * density, 9 * density, closed = true), ink)
        }
        this@drawWithContent.drawContent()
    }
}

@Composable
private fun ChoiceWords(choice: Choice, to: String?, short: Boolean, color: Color) {
    Column(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
        val odds = choice.chance?.let { "$it%" }
        if (short) {
            // Names of rooms can be long, and the odds matter more, so they get their own line.
            Words(choice.name, bold = true, lines = 1, color = color)
            odds?.let { Words(it, size = 12, color = color) }
        } else {
            Words(listOfNotNull(choice.name, odds).joinToString(" "), size = 16, bold = true, lines = 1, color = color)
            Cost(choice, to, color)
        }
    }
}

/** Where it leads, and what it takes: a dot for each turn, the noise, and stamina. */
@Composable
private fun Cost(choice: Choice, to: String?, color: Color) {
    val damage = choice.damage?.let { "$it damage" }
    val words = listOfNotNull(
        to,
        if (choice.turns == 0) "no time" else turns(choice.turns),
        if (choice.noise > 0) "${choice.noise} noise" else "silent",
        if (choice.stamina > 0) "${choice.stamina} stamina" else null,
        damage,
        choice.effect,
    ).joinToString()
    FlowRow(
        Modifier.clearAndSetSemantics { contentDescription = words },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        to?.let { Words(it, size = 12, color = color) }
        if (choice.turns == 0) Words("no time", size = 12, color = color) else Dots(choice.turns, color)
        if (choice.noise > 0) Amount(Icons.sound, "+${choice.noise}", color) else Words("silent", size = 12, color = color)
        if (choice.stamina > 0) Amount(Icons.bolt, "−${choice.stamina}", color)
        damage?.let { Words(it, size = 12, color = color) }
        choice.effect?.let { Words(it, size = 12, bold = true, color = color) }
    }
}

@Composable
private fun Amount(icon: Icon, amount: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Picture(icon, 13.dp, color)
        Words(amount, size = 12, color = color)
    }
}

@Composable
internal fun PlainButton(text: String, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 48.dp).inkBox("Plain button")
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Words(text, bold = true) }
}

/** Out of one building, before the next. */
@Composable
private fun Between(next: NextView, onChoose: (Choice) -> Unit) {
    val ready = readyToTap()
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Words("You got out.", size = 22, bold = true)
        Words("${if (next.counted) "That one counts." else "You searched too little of it to count."} ${searched(next.score)} so far.", size = 16)
        if (next.lessons.isNotEmpty()) {
            Words("What did you get better at?", size = 16)
            for (lesson in next.lessons) BigChoice(lesson.name, lesson.detail, ready) { onChoose(lesson.choice) }
            return@Column
        }
        Words(next.meal, size = 16, bold = next.hungry, color = if (next.hungry) colorResource(R.color.danger) else null)
        Words("Where to?", size = 16)
        for (place in next.places) {
            BigChoice(if (place.risky) "${place.building}, risky" else place.building, place.detail, ready) { onChoose(place.choice) }
        }
    }
}

@Composable
private fun BigChoice(name: String, detail: String, ready: Boolean, onChoose: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).inkBox(name)
            .clickable(enabled = ready, role = Role.Button, onClick = onChoose).padding(horizontal = 14.dp, vertical = 10.dp),
        Arrangement.spacedBy(3.dp),
    ) {
        Words(name, size = 18, bold = true)
        Words(detail)
    }
}

@Composable
private fun RunOver(summary: RunSummary, onNewRun: () -> Unit, onOpenMore: () -> Unit) {
    val ready = readyToTap()
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // A long run fills a long list, and it must not push the buttons out.
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Words(summary.title, size = 22, bold = true)
            for (line in summary.lines) Words(line)
        }
        PlainButton("Raid log", Modifier.fillMaxWidth(), onClick = onOpenMore)
        BigButton("New run", ready, onNewRun)
    }
}

/** False at first. These buttons appear where the last one was, so a double tap would skip the words above them. */
@Composable
private fun readyToTap(): Boolean {
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(700)
        ready = true
    }
    return ready
}

@Composable
private fun BigButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).inkFill("Big button")
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Words(text, size = 18, color = colorResource(R.color.paper), bold = true) }
}

private fun Meter.words() = "$value/$max"

@Composable
internal fun Words(
    text: String,
    modifier: Modifier = Modifier,
    size: Int = 14,
    bold: Boolean = false,
    color: Color? = null,
    lines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color ?: colorResource(R.color.ink),
            fontSize = size.sp,
            lineHeight = (size * LINE).sp,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            fontFamily = Newsreader,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        ),
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}
