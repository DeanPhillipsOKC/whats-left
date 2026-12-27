package dev.whatsleft.app.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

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

/** Every past run, with the newest first. */
@Composable
fun JournalScreen(runs: List<String>, onShare: () -> Unit, onClose: () -> Unit) = Page("Journal", onClose, onShare.takeIf { runs.isNotEmpty() }) {
    if (runs.isEmpty()) item { Words("No run has ended yet") }
    items(runs.asReversed()) { run ->
        Words(run)
        Spacer(Modifier.fillMaxWidth().padding(top = 10.dp).height(1.dp).background(Look.line))
    }
}

/** The switch for sound, and who made what is in the game. [sounds] is the license list of the sounds. Its first lines are the credit that one pack asks for, and the packs follow. */
@Composable
fun MoreScreen(sounds: List<String>, sound: Boolean, onSound: (Boolean) -> Unit, onClose: () -> Unit) = Page("More", onClose) {
    item { PlainButton(if (sound) "Sound is on" else "Sound is off", Modifier.fillMaxWidth()) { onSound(!sound) } }
    item { Words("Credits", Modifier.padding(top = 10.dp), size = 20, bold = true) }
    item { Words("Pictures by Dean.", color = Look.soft) }
    items(sounds.takeWhile { it.isNotEmpty() }) { Words(it, color = Look.soft) }
    items(sounds.dropWhile { it.isNotEmpty() }.drop(2).map { it.split(" | ") }.map { "${it[1]} · ${it[2]}" }.distinct().sorted()) { Words(it, color = Look.soft) }
    item { Words("Letters: Newsreader, by Production Type, under the SIL Open Font License 1.1.", color = Look.soft) }
}
