package dev.whatsleft.app.who

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.home.count
import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.people.portrait
import dev.whatsleft.app.raid.Look
import dev.whatsleft.app.raid.Sheet
import dev.whatsleft.app.raid.Tally
import dev.whatsleft.app.raid.Words
import dev.whatsleft.app.raid.learned
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.lineOf
import dev.whatsleft.model.GameState

/** Everything there is to say about somebody: who they are, what they are good at, and what they did. */
data class PersonPage(
    val name: String,
    /** "Woman, was a nurse". */
    val who: String,
    val line: String?,
    val figure: Figure,
    /** A title and what belongs under it. */
    val facts: List<Pair<String, String>>,
)

internal fun personPage(state: GameState, tally: Tally, figure: Figure, content: GameContent): PersonPage {
    val survivor = state.survivor
    val background = survivor.background?.let(content.backgrounds::getValue)
    val days = state.home.day - survivor.movedIn + 1
    return PersonPage(
        survivor.name, (if (figure.features.woman) "Woman" else "Man") + (background?.let { ", was a ${it.name.lowercase()}" } ?: ""), content.lineOf(survivor, state), figure,
        listOfNotNull(
            "Here for" to count(days, "day"),
            background?.let { "Good at" to content.goodAt(it) },
            "Skills" to (content.learned(survivor) ?: "None yet"),
            "Techniques" to survivor.techniques.joinToString { content.moves.getValue(it).name }.ifEmpty { "None yet" },
            "Buildings" to if (tally.buildings == 0) "None yet" else "${tally.buildings}, and ${count(survivor.prizes, "prize")} out of them",
            "Put down" to if (tally.killed == 0) "None of the dead yet" else "${tally.killed} of the dead",
            (if (survivor.falls == 0) null else "Left for dead" to count(survivor.falls, "time") + if (survivor.healsIn > 0) ". Wounded for ${count(survivor.healsIn, "more night")}" else ""),
            "Took" to if (tally.damage == 0) "Not one bite" else "${tally.damage} damage",
        ),
    )
}

@Composable
internal fun PersonSheet(page: PersonPage, onClose: () -> Unit) = Sheet(page.name, onClose) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Spacer(Modifier.size(132.dp).clip(RoundedCornerShape(18.dp)).background(Look.soft).drawWithCache { onDrawBehind { portrait(page.figure) } })
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            Words(page.who, size = 19, bold = true)
            page.line?.let { Words("“$it”", size = 17, color = Look.soft) }
        }
    }
    for ((title, what) in page.facts) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(Look.line))
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), Arrangement.spacedBy(12.dp)) {
            Words(title, Modifier.weight(0.36f), size = 17, color = Look.soft)
            Words(what, Modifier.weight(0.64f), size = 17, bold = true)
        }
    }
}
