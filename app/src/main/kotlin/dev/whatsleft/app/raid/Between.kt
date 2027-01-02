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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.R
import dev.whatsleft.app.home.hours
import dev.whatsleft.model.GameState

internal val LARGE = RoundedCornerShape(18.dp)
private val DIM = Color(0xFFC9C4B8)

/** The dark over the map, for what comes after a building. */
@Composable
internal fun Night(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().background(Look.night).statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

/** Something large to choose, which a screen reader reads as [words]. */
@Composable
internal fun Modifier.choice(words: String, picked: Boolean, onPick: () -> Unit) = this
    .then(if (picked) Modifier.border(4.dp, Look.lamp, LARGE) else Modifier).clip(LARGE)
    .selectable(picked, role = Role.RadioButton, onClick = onPick)
    .clearAndSetSemantics {
        contentDescription = words
        role = Role.RadioButton
        selected = picked
        onClick { onPick(); true }
    }

/** Out of the building: what is in the pack now, and how much of the day is left. */
@Composable
internal fun GotOut(view: RaidView, state: GameState, farewell: String? = null) = Night {
    Words("You got out.", size = 28, bold = true, color = Look.paper)
    Words(if (view.hour.light == 0) "It is dark. They’re on the road." else "There are ${hours(view.hour.light)} of light left.".replace("are 1 ", "is 1 "), size = 19, color = DIM)
    farewell?.let { Words(it, size = 19, color = Look.paper) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Health(view.health, Modifier.weight(1f))
        Energy(view.energy, Modifier.weight(1f))
    }
    FrontOf(state.raid.building.type, 5, Daylight.of(view.hour.light), Modifier.fillMaxWidth().weight(1f).clip(LARGE))
    Carrying(view.packItems.mapNotNull { item -> item.item?.let { Carried(it, item.title, item.count) } })
}

/** How far it went, what ended it, and what was in the pack. The journal has the rest. */
@Composable
internal fun RunOver(summary: RunSummary) = Night {
    Words(summary.title, size = 28, bold = true, color = Look.paper)
    if (summary.home == null) {
        Days(summary.days, "in this house", 88)
    } else {
        Days(summary.home.days, "this house stood", 88)
        Days(summary.home.longest, "the longest life in it, ${summary.home.name}’s", 56)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Painted(R.drawable.icon_dead, Modifier.size(52.dp))
        Words(summary.killer, size = 19, color = Look.paper)
    }
    FrontOf(summary.building, 5, summary.light, Modifier.fillMaxWidth().weight(1f).clip(LARGE))
    Carrying(summary.carried)
}

/** Down, but not dead: how they get home, and what that costs. */
@Composable
internal fun LeftForDead(fall: Fall) = Night {
    Words(fall.title, size = 28, bold = true, color = Look.paper)
    Words(fall.home, size = 19, color = DIM)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Picture(Icons.heart, 30.dp, Look.alarm)
        Words(fall.wounded, size = 19, color = Look.paper)
    }
    FallenPicture(fall, Modifier.fillMaxWidth().weight(1f).clip(LARGE))
    Carrying(fall.lost)
}

@Composable
private fun Days(days: Int, what: String, size: Int) = Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
    Words("$days", size = size, bold = true, color = Look.lamp, lines = 1)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Words(if (days == 1) "day" else "days", size = 19, color = Look.paper)
        Words(what, size = 17, color = DIM)
    }
}

/** What comes after the end of a life: somebody else, or another home. */
@Composable
internal fun ColumnScope.AfterLife(summary: RunSummary, ready: Boolean, onGoOn: () -> Unit) {
    if (summary.home == null) Head("The house stands", "") else Head("The house is lost", "Nothing is left to live in")
    Spacer(Modifier.size(10.dp))
    One { BigButton(if (summary.home == null) plainDeed("The next morning", "", R.drawable.icon_walk) else plainDeed("New home", "Choose who you are", R.drawable.icon_sprint), it, ready, null, {}, onAct = onGoOn) }
}

@Composable
private fun Carrying(items: List<Carried>) {
    for (row in items.chunked(IN_A_ROW)) {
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

/** The home that was left, and [where] the survivor is. */
data class Unfinished(val day: Int, val where: String)

/** The first thing to see. Without an [unfinished] home there is only a new one to begin. [best] is the most days that anybody lived. */
@Composable
fun TitleScreen(unfinished: Unfinished?, best: Int, onContinue: () -> Unit, onNewHome: () -> Unit, onOpenJournal: () -> Unit, onOpenMore: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Look.night)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            NightScene(Modifier.fillMaxSize())
            Words("What’s Left", Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 44.dp), size = 60, bold = true, color = Look.paper, lines = 1, least = 40, glow = true)
        }
        Dock {
            Head(if (best > 0) "Longest life: $best ${if (best == 1) "day" else "days"}" else "Nobody has lived here yet", "")
            Spacer(Modifier.size(10.dp))
            if (unfinished == null) {
                One { BigButton(plainDeed("New home", "Choose who you are", R.drawable.icon_sprint), it, true, null, {}, onAct = onNewHome) }
            } else {
                Two(
                    { BigButton(plainDeed("Continue", "Day ${unfinished.day}, ${unfinished.where}", R.drawable.icon_flashlight), it, true, null, {}, onAct = onContinue) },
                    { BigButton(plainDeed("New home", "Hold to give up", R.drawable.icon_sprint, hold = true), it, true, null, {}, onAct = onNewHome) },
                )
            }
            Bar(null, null, allowed = { it == Panel.JOURNAL || it == Panel.MORE }, onPackPlaced = {}) { if (it == Panel.JOURNAL) onOpenJournal() else onOpenMore() }
        }
    }
}
