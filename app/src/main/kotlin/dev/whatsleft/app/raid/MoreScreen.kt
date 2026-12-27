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
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.R

/** The switch for sound, the way to the credits, and every past run with the newest first. */
@Composable
fun MoreScreen(runs: List<String>, sound: Boolean, onSound: (Boolean) -> Unit, onAbout: () -> Unit, onShare: () -> Unit, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(colorResource(R.color.paper)).safeDrawingPadding().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PlainButton(if (sound) "Sound is on" else "Sound is off", Modifier.weight(1f)) { onSound(!sound) }
            PlainButton("About", Modifier.weight(1f), onClick = onAbout)
        }
        Words("Raid log", size = 22, bold = true)
        LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (runs.isEmpty()) item { Words("No run has ended yet") }
            items(runs.asReversed()) { run ->
                Words(run)
                Spacer(Modifier.fillMaxWidth().height(12.dp).inkRule(run))
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (runs.isNotEmpty()) PlainButton("Share", Modifier.weight(1f), onClick = onShare)
            PlainButton("Close", Modifier.weight(1f), onClick = onClose)
        }
    }
}

/** [sounds] is the license list of the sounds. Its first lines are the credit that one pack asks for, and the packs follow. */
@Composable
fun AboutScreen(sounds: List<String>, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(colorResource(R.color.paper)).safeDrawingPadding().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Words("What's Left", size = 22, bold = true)
        LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { Words("Sounds", size = 18, bold = true) }
            items(sounds.takeWhile { it.isNotEmpty() }) { Words(it) }
            items(sounds.dropWhile { it.isNotEmpty() }.drop(2).map { it.split(" | ") }.map { "${it[1]} · ${it[2]}" }.distinct().sorted()) { Words(it) }
            item { Words("Letters", size = 18, bold = true) }
            item { Words("Newsreader, by Production Type, under the SIL Open Font License 1.1.") }
        }
        PlainButton("Close", Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = onClose)
    }
}
