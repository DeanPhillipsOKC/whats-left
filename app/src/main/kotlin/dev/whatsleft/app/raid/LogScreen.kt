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

/** Every past run, newest first. */
@Composable
fun LogScreen(runs: List<String>, onShare: () -> Unit, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(colorResource(R.color.paper)).safeDrawingPadding().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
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
