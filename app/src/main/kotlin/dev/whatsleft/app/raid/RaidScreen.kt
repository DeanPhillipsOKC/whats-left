package dev.whatsleft.app.raid

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.whatsleft.app.R
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.RaidStatus
import kotlinx.coroutines.delay

/** Height of a line of text, as a share of the size of its letters. */
private const val LINE = 1.05f

/** Status at the top to read, the floor plan in the middle, and every button within reach of a thumb. */
@Composable
fun RaidScreen(game: RaidGame, onGoIn: () -> Unit, onChoose: (Choice) -> Unit, onNewRun: () -> Unit, onOpenLog: () -> Unit) {
    val show = play(game)
    // Everything but the map waits for the motion to end, and a tap ends it.
    val shown = if (show.busy) show.before else game
    val view = shown.view
    val summary = shown.summary
    Column(
        Modifier.fillMaxSize().background(colorResource(R.color.paper)).tapFinishes(show).safeDrawingPadding().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Status(view)
        FloorPlan(game.view.plan, game.traces, game.motion, show::now, Modifier.fillMaxWidth().weight(1f).padding(vertical = 4.dp))
        News(if (shown.opening == null && !show.busy) game.news else emptyList())
        // Always the same height, so the map never moves or changes size during a run.
        Box(Modifier.fillMaxWidth().height(450.dp), contentAlignment = Alignment.BottomStart) {
            if (shown.opening != null) {
                Opening(shown.opening, onGoIn)
            } else if (view.status == RaidStatus.ACTIVE) {
                Actions(shown, onChoose, onOpenLog)
            } else if (view.next != null) {
                Between(view.building, view.next, onChoose)
            } else if (summary != null) {
                RunOver(summary, onNewRun, onOpenLog)
            }
        }
    }
}

@Composable
private fun Status(view: RaidView) {
    val danger = colorResource(R.color.danger)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Words("${view.building} ${view.place.words()}", size = 18, bold = true)
        Words("Turn ${view.turn} · more dead at ${view.moreDeadAt}")
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val hurt = view.health.value * 2 <= view.health.max
        Words("Health ${view.health.words()}", color = if (hurt) danger else null, bold = hurt)
        Words("Stamina ${view.stamina.words()}")
        Words("Pack ${view.packSlots.words()}")
    }
    // The arrow comes from another font with taller lines. A fixed height keeps that from pushing the map down.
    val line = with(LocalDensity.current) { (14 * LINE).sp.toDp() }
    Row(Modifier.fillMaxWidth().height(line), horizontalArrangement = Arrangement.SpaceBetween) {
        for (stat in view.stats) {
            val arrow = if (stat.raised) " ↑" else ""
            Words("${stat.name} ${stat.value}$arrow", Modifier.alignByBaseline().wrapContentHeight(unbounded = true), bold = stat.raised)
        }
    }
    Box(Modifier.height(34.dp)) { Words(view.pack.joinToString().ifEmpty { "Nothing in the pack yet" }, size = 12, lines = 2) }
    NoiseMeter(view.noise, view.noiseMarks)
    // Always takes a line, so the map does not jump when it appears.
    Words(view.warning.orEmpty(), color = danger, bold = true)
}

@Composable
private fun NoiseMeter(noise: Meter, marks: List<NoiseMark>) {
    val ink = colorResource(R.color.ink)
    val danger = colorResource(R.color.danger)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Words("Noise ${noise.value}", bold = true)
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(16.dp).inkBox("Noise")) {
                fun across(value: Int) = size.width * value / noise.max
                val passed = marks.any { noise.value >= it.at }
                inkBar(Size(across(noise.value), size.height), if (passed) danger else ink)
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
                        Words("${mark.at} ${mark.what}", size = 11, lines = 1)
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
    Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.CenterStart) {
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
private fun Actions(game: RaidGame, onChoose: (Choice) -> Unit, onOpenLog: () -> Unit) {
    val view = game.view
    // Sorting out the pack takes several taps, so it stays open for them. When a fight starts, the dead come first.
    var packOpen by remember(view.fighting) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomStart) {
            if (packOpen) {
                Pack(view) { choice ->
                    packOpen = choice.action.sortsPack()
                    onChoose(choice)
                }
            } else {
                // A new list starts at its top, where the dead are.
                key(game) { Subjects(view, onChoose) }
            }
        }
        // Another weapon can nearly always be taken in hand, and anything can be dropped, so counting those would say nothing.
        val usable = view.packItems.count { item -> item.choices.any { it.action !is GameAction.HoldItem && !it.action.sortsPack() } }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val ready = if (usable > 0) ", $usable to use now" else ""
            val pack = if (packOpen) "Close pack" else "Open pack (${view.packSlots.words()}$ready)"
            PlainButton(pack, Modifier.weight(4f)) { packOpen = !packOpen }
            PlainButton("Log", Modifier.weight(1f), onClick = onOpenLog)
        }
    }
}

@Composable
private fun Pack(view: RaidView, onChoose: (Choice) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

/** Short lists sit at the bottom, near the thumb. A long list of the dead scrolls, but the ways out never do. */
@Composable
private fun Subjects(view: RaidView, onChoose: (Choice) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (subject in view.subjects) SubjectRow(subject, onChoose)
        }
        view.outrun?.let { Words(it, size = 12) }
        // The most ways a room can have in a fight take less than this. Outside one, a rare room scrolls here too.
        Column(
            Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // The ways to the street are all narrow, so they come first and never scroll away.
            val (wide, narrow) = view.ways.partition { it.choices.size > 1 }
            for (pair in narrow.chunked(2)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pair.forEach { NarrowWay(it, Modifier.weight(1f), onChoose) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            for (way in wide) WayRow(way, onChoose)
        }
    }
}

/** A way with one thing to do at most, as all of them are during a fight. Two fit side by side. */
@Composable
private fun NarrowWay(way: Subject, modifier: Modifier, onChoose: (Choice) -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Badge(way.label.orEmpty(), colorResource(R.color.ink))
        if (way.choices.isEmpty()) {
            Column {
                Words(way.title, bold = true)
                Words(way.detail, size = 12)
            }
        }
        way.choices.forEach { choice -> ChoiceButton(choice, Modifier.weight(1f), to = way.title) { onChoose(choice) } }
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
        Row(Modifier.weight(if (way.choices.size < 3) 2.4f else 3.4f).heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            way.choices.forEach { choice -> ChoiceButton(choice, Modifier.weight(1f)) { onChoose(choice) } }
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
        if (subject.choices.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                subject.choices.forEach { choice ->
                    // Two always fit. Of three, one with a long name gets more room.
                    val weight = if (subject.choices.size < 3) 1f else choice.name.length.coerceAtLeast(10).toFloat()
                    ChoiceButton(choice, Modifier.weight(weight)) { onChoose(choice) }
                }
            }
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
private fun ChoiceButton(choice: Choice, modifier: Modifier, to: String? = null, onClick: () -> Unit) {
    Column(
        modifier
            .heightIn(min = 48.dp)
            .inkBox(choice.name, fill = colorResource(R.color.paper_lit))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Words(choice.name + choice.chance?.let { " $it%" }.orEmpty(), size = 16, bold = true, lines = 1)
        val damage = choice.damage?.let { "$it damage · " }.orEmpty()
        val stamina = if (choice.stamina > 0) " · −${choice.stamina} stamina" else ""
        val noise = if (choice.noise > 0) "+${choice.noise} noise" else "silent"
        val target = to?.let { "$it · " }.orEmpty()
        val time = if (choice.turns == 0) "no time" else turns(choice.turns)
        Words("$target$damage$time · $noise$stamina", size = 12)
        choice.effect?.let { Words(it, size = 12, bold = true) }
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
private fun Between(left: String, next: NextView, onChoose: (Choice) -> Unit) {
    val ready = readyToTap()
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Words("You got out.", size = 22, bold = true)
        Words("Behind you: $left. Next door: ${next.building}.", size = 18)
        Words("Going on keeps your pack and your wounds, and starts the noise again at 0. Dying in there ends the run.")
        // Going on is where the main button always is. Stopping cannot be taken back, so it looks different.
        val (goOn, stop) = next.choices.partition { it.action == GameAction.GoOn }
        for (choice in stop) PlainButton(choice.name, Modifier.fillMaxWidth(), ready) { onChoose(choice) }
        for (choice in goOn) BigButton("${choice.name}: ${next.building}", ready) { onChoose(choice) }
    }
}

@Composable
private fun RunOver(summary: RunSummary, onNewRun: () -> Unit, onOpenLog: () -> Unit) {
    val ready = readyToTap()
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Three buildings can fill a long list, and it must not push the buttons out.
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Words(summary.title, size = 22, bold = true)
            for (line in summary.lines) Words(line)
        }
        PlainButton("Raid log", Modifier.fillMaxWidth(), onClick = onOpenLog)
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
