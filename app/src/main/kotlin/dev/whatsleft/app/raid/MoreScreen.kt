package dev.whatsleft.app.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.home.FallOption
import dev.whatsleft.app.journal.Told
import dev.whatsleft.model.GameAction

/** A screen on paper, with one button at the bottom to go back. */
@Composable
private fun Page(title: String, onClose: () -> Unit, share: (() -> Unit)? = null, content: LazyListScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Look.paper).safeDrawingPadding().padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Words(title, Modifier.padding(top = 10.dp), size = 26, bold = true)
        LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (share != null) PlainButton("Share", Modifier.weight(1f), onClick = share)
            PlainButton("Close", Modifier.weight(1f), onClick = onClose)
        }
    }
}

/** Every move and every life that ended, with the newest first. [moves] is null while they are read. */
@Composable
internal fun JournalScreen(moves: List<Told>?, runs: List<String>, onShare: () -> Unit, onClose: () -> Unit) {
    val pages = remember(moves, runs) { pagesOf(moves.orEmpty(), runs) }
    Page("Journal", onClose, onShare.takeIf { pages.isNotEmpty() }) {
        if (pages.isEmpty() && moves != null) item { Words("Nothing has happened yet") }
        for (page in pages) {
            if (page.day != null) item { Words(page.day, Modifier.padding(top = 6.dp), size = 20, bold = true) }
            items(page.moves) { Words(it.text) }
            if (page.life != null) item {
                Entry(remember(page.life) { PastRun(page.life) })
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(Look.line))
            }
        }
    }
}

/** The moves of one day at home, or a [life] that ended. */
private class JournalPage(val day: String?, val moves: List<Told>, val life: String?)

/** Both begin with their date and time. A life ends with its last move, so it stands above it. */
private fun pagesOf(moves: List<Told>, lives: List<String>): List<JournalPage> {
    fun minute(text: String) = text.take(16).replace('T', ' ')
    val left = ArrayDeque(moves)
    val pages = mutableListOf<JournalPage>()
    fun turnTo(isLater: (Told) -> Boolean) {
        while (left.isNotEmpty() && isLater(left.first())) {
            val first = left.first()
            val same = left.takeWhile { it.day == first.day && it.at.take(10) == first.at.take(10) && isLater(it) }
            repeat(same.size) { left.removeFirst() }
            pages += JournalPage("Day ${first.day}", same, life = null)
        }
    }
    for (life in lives.asReversed()) {
        turnTo { minute(it.at) > minute(life) }
        pages += JournalPage(null, emptyList(), life)
    }
    turnTo { true }
    return pages
}

/** What matters on one line, and the rest after a tap. */
@Composable
private fun Entry(run: PastRun) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        if (run.isKnown) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Words(run.number!!, Modifier.width(44.dp.grown()).semantics { contentDescription = if (run.isScore) "Score ${run.number}" else "Day ${run.number}" }, size = 34, bold = true, lines = 1, least = 18, align = TextAlign.Center)
                Column(Modifier.weight(1f)) {
                    Words(run.killer!!, size = 19, bold = true)
                    Words(if (run.isScore) run.where else "Day ${run.number}, ${run.where}", color = Look.soft)
                }
                Words(run.day!!, color = Look.soft)
            }
        }
        if (open || !run.isKnown) for (line in run.all) Words(line, Modifier.padding(start = if (run.isKnown) 58.dp else 0.dp))
    }
}

/** The switch for sound, and who made what is in the game. [sounds] is the license list of the sounds. Its first lines are the credit that one pack asks for, and the packs follow. */
@Composable
fun MoreScreen(sounds: List<String>, sound: Boolean, onSound: (Boolean) -> Unit, falls: List<FallOption>?, onFalls: (GameAction) -> Unit, onClose: () -> Unit) = Page("More", onClose) {
    item { PlainButton(if (sound) "Sound is on" else "Sound is off", Modifier.fillMaxWidth()) { onSound(!sound) } }
    // It is about the next time somebody goes out, so it is chosen at home.
    if (falls != null) {
        item { Words("Getting up after a fall", Modifier.padding(top = 10.dp), size = 20, bold = true) }
        items(falls) { FallChoice(it) { onFalls(it.choose) } }
    }
    item { Words("Credits", Modifier.padding(top = 10.dp), size = 20, bold = true) }
    item { Words("Pictures by Dean.", color = Look.soft) }
    items(sounds.takeWhile { it.isNotEmpty() }) { Words(it, color = Look.soft) }
    items(sounds.dropWhile { it.isNotEmpty() }.drop(2).map { it.split(" | ") }.map { "${it[1]} · ${it[2]}" }.distinct().sorted()) { Words(it, color = Look.soft) }
    item { Words("Letters: Newsreader, by Production Type, under the SIL Open Font License 1.1.", color = Look.soft) }
}

@Composable
private fun FallChoice(option: FallOption, onChoose: () -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (option.isOn) Look.ink else Look.card).border(1.dp, if (option.isOn) Look.ink else Look.edge, RoundedCornerShape(14.dp))
        .selectable(option.isOn, role = Role.RadioButton, onClick = onChoose).padding(horizontal = 14.dp, vertical = 10.dp),
) {
    Words(option.name, size = 17, bold = true, color = if (option.isOn) Look.paper else Look.ink)
    Words(option.line, size = 15, color = if (option.isOn) Look.paper else Look.soft)
}
