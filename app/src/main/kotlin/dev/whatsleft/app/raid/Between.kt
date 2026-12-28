package dev.whatsleft.app.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.R

private val LARGE = RoundedCornerShape(18.dp)
private val DIM = Color(0xFFC9C4B8)

/** The dark over the map, for what comes between two buildings and after the last. */
@Composable
private fun Night(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().background(Look.night).statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

/** Something large to choose, which a screen reader reads as [words]. */
@Composable
private fun Modifier.choice(words: String, picked: Boolean, onPick: () -> Unit) = this
    .then(if (picked) Modifier.border(4.dp, Look.lamp, LARGE) else Modifier).clip(LARGE)
    .selectable(picked, role = Role.RadioButton, onClick = onPick)
    .clearAndSetSemantics {
        contentDescription = words
        role = Role.RadioButton
        selected = picked
        onClick { onPick(); true }
    }

/** Out of one building, before the next: something to learn if it counted, and then two buildings to choose from. */
@Composable
internal fun Between(view: RaidView, next: NextView, chosen: Int, onPick: (Int) -> Unit) = Night {
    if (next.lessons.isNotEmpty()) {
        Words("You got better.", size = 26, bold = true, color = Look.paper)
        next.lessons.forEachIndexed { index, lesson -> LessonCard(lesson, index == chosen, Modifier.weight(1f)) { onPick(index) } }
        return@Night
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Words(if (next.worth > 1) "Out. Counts double." else if (next.worth == 1) "Out. That one counts." else "Out. Didn’t count.", Modifier.alignByBaseline(), size = 26, bold = true, color = Look.paper)
        Words("Score ${next.score}", Modifier.alignByBaseline(), size = 20, bold = true, color = Look.lamp)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Health(view, Modifier.weight(1f))
        Energy(view, Modifier.weight(1f))
    }
    next.places.forEachIndexed { index, place -> PlaceCard(place, index == chosen, Modifier.weight(1f)) { onPick(index) } }
}

@Composable
private fun PlaceCard(place: NextPlace, picked: Boolean, modifier: Modifier, onPick: () -> Unit) {
    Box(modifier.fillMaxWidth().choice("${place.building}, ${if (place.risky) "risky, " else ""}${place.detail}", picked, onPick)) {
        FrontOf(place.type, place.dead.last, Modifier.fillMaxSize())
        Row(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color(0xE80D0F14)))
                .padding(start = 16.dp, end = 16.dp, top = 30.dp, bottom = 11.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Words(place.building, size = 23, bold = true, color = Look.paper, lines = 1, least = 14)
                Words(if (place.risky) "${place.prize}, counts double" else place.prize, size = 16, color = Look.lamp, lines = 1, least = 11)
            }
            Fact(R.drawable.icon_dead, if (place.dead.first == place.dead.last) "${place.dead.first}" else "${place.dead.first}–${place.dead.last}")
            Fact(R.drawable.icon_loot, if (place.risky) "more" else "usual")
        }
    }
}

@Composable
private fun Fact(picture: Int, words: String) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
    Painted(picture, Modifier.size(34.dp))
    Words(words, size = 17, color = Look.paper, lines = 1)
}

@Composable
private fun LessonCard(lesson: Lesson, picked: Boolean, modifier: Modifier, onPick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().choice("${lesson.name}, ${lesson.detail}", picked, onPick).background(if (picked) Look.card else Look.paper).padding(horizontal = 18.dp),
        Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
    ) {
        Painted(lesson.picture, Modifier.size(84.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Words(lesson.name, size = 24, bold = true, lines = 1, least = 14)
            Words(lesson.detail, size = 17, color = Look.soft, lines = 2, least = 11)
        }
    }
}

/** How far it went, what ended it, and what was in the pack. The journal has the rest. */
@Composable
internal fun RunOver(summary: RunSummary) = Night {
    Words(summary.title, size = 28, bold = true, color = Look.paper)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Words("${summary.score}", size = 88, bold = true, color = Look.lamp, lines = 1)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Words(if (summary.score == 1) "point" else "points", size = 19, color = Look.paper)
            if (summary.best.isNotEmpty()) Words(summary.best, size = 17, color = DIM)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Painted(R.drawable.icon_dead, Modifier.size(52.dp))
        Words(summary.killer, size = 19, color = Look.paper)
    }
    FrontOf(summary.building, 5, Modifier.fillMaxWidth().weight(1f).clip(LARGE))
    for (row in summary.carried.chunked(IN_A_ROW)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(GAP)) {
            for (item in row) {
                Box(
                    Modifier.weight(1f).size(60.dp).clip(RoundedCornerShape(14.dp)).background(Look.chip).clearAndSetSemantics { contentDescription = "Carried: ${item.name}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Art.of(item.item)?.let { Painted(it, Modifier.size(44.dp)) }
                    if (item.count > 1) Words("×${item.count}", Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 2.dp), size = 14, bold = true, lines = 1)
                }
            }
            repeat(IN_A_ROW - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private const val IN_A_ROW = 6

/** The run that was left, and where it stands. */
data class Unfinished(val building: String)

/** The first thing to see. Without an [unfinished] run there is only a new one to begin. */
@Composable
fun TitleScreen(unfinished: Unfinished?, best: Int, onContinue: () -> Unit, onNewRun: () -> Unit, onOpenJournal: () -> Unit, onOpenMore: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Look.night)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            NightScene(Modifier.fillMaxSize())
            Words("What’s Left", Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 44.dp), size = 60, bold = true, color = Look.paper, lines = 1, least = 40, glow = true)
        }
        Dock {
            Head(if (best > 0) "Best score $best" else "No score yet", "")
            Spacer(Modifier.size(10.dp))
            if (unfinished == null) {
                One { BigButton(plainDeed("New run", "Start with nothing", R.drawable.icon_sprint), it, true, null, {}, onAct = onNewRun) }
            } else {
                Two(
                    { BigButton(plainDeed("Continue", unfinished.building, R.drawable.icon_flashlight), it, true, null, {}, onAct = onContinue) },
                    { BigButton(plainDeed("New run", "Hold to give up", R.drawable.icon_sprint, hold = true), it, true, null, {}, onAct = onNewRun) },
                )
            }
            Bar(null, null, allowed = { it == Panel.JOURNAL || it == Panel.MORE }, onPackPlaced = {}) { if (it == Panel.JOURNAL) onOpenJournal() else onOpenMore() }
        }
    }
}
