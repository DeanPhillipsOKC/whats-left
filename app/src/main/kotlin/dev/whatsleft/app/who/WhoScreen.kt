package dev.whatsleft.app.who

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.whatsleft.app.R
import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.people.Gallery
import dev.whatsleft.app.people.Mood
import dev.whatsleft.app.people.of
import dev.whatsleft.app.people.person
import dev.whatsleft.app.people.portrait
import dev.whatsleft.app.raid.BigButton
import dev.whatsleft.app.raid.Dock
import dev.whatsleft.app.raid.Head
import dev.whatsleft.app.raid.Icon
import dev.whatsleft.app.raid.Icons
import dev.whatsleft.app.raid.Look
import dev.whatsleft.app.raid.Newsreader
import dev.whatsleft.app.raid.Night
import dev.whatsleft.app.raid.Painted
import dev.whatsleft.app.raid.Picture
import dev.whatsleft.app.raid.Two
import dev.whatsleft.app.raid.Words
import dev.whatsleft.app.raid.choice
import dev.whatsleft.app.raid.grown
import dev.whatsleft.app.raid.plainDeed
import dev.whatsleft.content.GameContent
import dev.whatsleft.model.Features
import kotlin.math.PI

private val ROUND = RoundedCornerShape(12.dp)

/** The longest name that fits everywhere. */
internal const val LONGEST_NAME = 12

/**
 * Before a new home: a face with a name, and then what they were. [dice] gives another number each time, for another face or name.
 * Nothing is lost by going [onBack], because the home before is only given up at the end.
 */
@Composable
internal fun WhoScreen(content: GameContent, dice: () -> Long, onBack: () -> Unit, onBegin: (Newcomer) -> Unit) {
    var features by remember { mutableStateOf(Features.of(dice())) }
    var name by remember { mutableStateOf(content.nameFor(features.looks, dice())) }
    // A name that somebody typed stays, whatever happens to the face.
    var isOwn by remember { mutableStateOf(false) }
    var part by remember { mutableStateOf(Part.HAIR) }
    var past by remember { mutableStateOf<Int?>(null) }
    val pasts = remember { content.backgrounds.values.map(content::pastOf) }
    fun back() = if (past == null) onBack() else past = null
    fun become(next: Features) {
        if (next.woman != features.woman && !isOwn) name = content.nameFor(next.looks, dice(), name)
        features = next
    }
    BackHandler(onBack = ::back)
    Column(Modifier.fillMaxSize().background(Look.night)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            val chosen = past
            if (chosen == null) Night {
                Words("Who are you?", size = 26, bold = true, color = Look.paper)
                Name(name, { name = it.take(LONGEST_NAME); isOwn = true }) {
                    name = content.nameFor(features.looks, dice(), name)
                    isOwn = false
                }
                Row(Modifier.fillMaxWidth().height(46.dp.grown()), Arrangement.spacedBy(8.dp)) {
                    for ((title, woman) in listOf("Woman" to true, "Man" to false)) Chip(title, features.woman == woman, Modifier.weight(1f)) { become(features.withSex(woman, dice())) }
                }
                Portraits(features, part, Modifier.fillMaxWidth().weight(1f)) { features = part.turned(features, it) }
                Parts(Part.entries.filter { it != Part.BEARD || !features.woman }, part.takeIf { it != Part.BEARD || !features.woman } ?: Part.HAIR) { part = it }
            } else {
                Pasts("What did you do before?", pasts, chosen) { past = it }
            }
        }
        Dock {
            val chosen = past
            if (chosen == null) Head(name.trim().ifEmpty { "Nobody yet" }, if (features.woman) "Woman" else "Man") else Head("$name, ${pasts[chosen].name.lowercase()}", "")
            Spacer(Modifier.size(10.dp))
            Two(
                { BigButton(if (chosen == null) plainDeed("Another face", "All of it", R.drawable.icon_search_fast) else plainDeed("Back", "To the face", R.drawable.icon_back), it, true, null, {}) { if (chosen == null) become(Features.of(dice(), features.looks)) else back() } },
                {
                    val next = if (chosen == null) plainDeed("That’s me", "And before all this?", R.drawable.icon_walk) else plainDeed("Begin", "Day 1", R.drawable.icon_walk)
                    BigButton(if (name.isBlank()) next.copy(choice = null, line = "Needs a name") else next, it, true, null, {}) { if (chosen == null) past = 0 else onBegin(Newcomer(name.trim(), features, pasts[chosen].id)) }
                },
            )
            Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(50.dp.grown()).clip(ROUND).clickable(role = Role.Button, onClick = onBack), contentAlignment = Alignment.Center) { Words("Not now", size = 16, bold = true, color = Look.soft) }
        }
    }
}

@Composable
private fun Name(name: String, onType: (String) -> Unit, onDraw: () -> Unit) = Row(Modifier.fillMaxWidth().height(54.dp.grown()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    BasicTextField(
        name, onType, Modifier.weight(1f).fillMaxHeight().clip(ROUND).background(Look.paper).padding(horizontal = 14.dp).semantics { contentDescription = "Name" },
        textStyle = TextStyle(fontFamily = Newsreader, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Look.ink), singleLine = true, cursorBrush = SolidColor(Look.ink),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { if (name.isEmpty()) Words("A name", size = 24, color = Look.soft); field() } },
    )
    Box(Modifier.fillMaxHeight().clip(ROUND).background(Look.chip).clickable(role = Role.Button, onClick = onDraw).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Words("Another name", size = 16, bold = true, lines = 1) }
}

@Composable
private fun Chip(title: String, picked: Boolean, modifier: Modifier, onPick: () -> Unit) = Box(
    modifier.fillMaxHeight().clip(ROUND).background(if (picked) Look.lamp else Look.chip).selectable(picked, role = Role.RadioButton, onClick = onPick).clearAndSetSemantics {
        contentDescription = title
        role = Role.RadioButton
        selected = picked
        onClick { onPick(); true }
    },
    contentAlignment = Alignment.Center,
) { Words(title, Modifier.padding(horizontal = 4.dp), size = 16, bold = true, lines = 1, least = 9) }

/** The face, with an arrow on each side that changes the chosen [part], and the whole figure as it will walk around. */
@Composable
private fun Portraits(features: Features, part: Part, modifier: Modifier, onTurn: (Int) -> Unit) = Column(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    val gallery = remember { Gallery() }
    val figure = Figure(features, mood = Mood.CALM)
    Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Arrow(Icons.before, "${part.title}, the one before") { onTurn(-1) }
        Box(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(Look.soft, Look.ink))).semantics { contentDescription = "The face" }.drawWithCache {
                onDrawBehind {
                    val side = minOf(size.height, size.width * 0.72f)
                    drawContext.transform.inset(0f, (size.height - side) / 2, 0f, 0f)
                    portrait(figure, side)
                    drawContext.transform.inset(0f, -(size.height - side) / 2, 0f, 0f)
                    person(gallery, figure, Offset(size.width * 0.84f, size.height * 0.93f), minOf(size.height * 0.8f, size.width * 0.55f), PI.toFloat() / 2)
                }
            },
        )
        Arrow(Icons.after, "${part.title}, the next one") { onTurn(1) }
    }
    Words("${part.title} ${part.of(features) + 1} of ${part.count}", size = 17, color = Look.paper, lines = 1)
}

@Composable
private fun Arrow(icon: Icon, words: String, onTap: () -> Unit) = Box(
    Modifier.size(56.dp).clip(CircleShape).background(Look.chip).clickable(role = Role.Button, onClick = onTap).semantics { contentDescription = words }, contentAlignment = Alignment.Center,
) { Picture(icon, 28.dp, Look.ink) }

@Composable
private fun Parts(parts: List<Part>, chosen: Part, onPick: (Part) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    for (row in parts.chunked(IN_A_ROW)) Row(Modifier.fillMaxWidth().height(42.dp.grown()), Arrangement.spacedBy(6.dp)) {
        for (part in row) Chip(part.title, part == chosen, Modifier.weight(1f)) { onPick(part) }
        repeat(IN_A_ROW - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

private const val IN_A_ROW = 4

/** What somebody can have been, with all that it gives. */
@Composable
internal fun Pasts(title: String, pasts: List<Past>, chosen: Int, onPick: (Int) -> Unit) = Night {
    Words(title, size = 26, bold = true, color = Look.paper)
    pasts.forEachIndexed { index, past -> PastCard(past, index == chosen, Modifier.weight(1f)) { onPick(index) } }
}

@Composable
private fun PastCard(past: Past, picked: Boolean, modifier: Modifier, onPick: () -> Unit) = Row(
    modifier.fillMaxWidth().choice("${past.name}. You start with: ${past.starts}. ${past.goodAt}", picked, onPick).background(if (picked) Look.card else Look.paper).padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Painted(past.picture, Modifier.size(72.dp))
    Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
        Words(past.name, size = 23, bold = true, lines = 1)
        Words(past.starts + ".", size = 16, color = Look.soft, lines = 2, least = 10)
        Words(past.goodAt + ".", size = 16, bold = true, lines = 2, least = 10)
    }
}
