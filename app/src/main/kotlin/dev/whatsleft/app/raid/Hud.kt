package dev.whatsleft.app.raid

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.whatsleft.model.RaidStatus

/** On top of the map: where you are, and how you are doing. [noiseAfter] is where the noise would go with the button under the finger. */
@Composable
internal fun Hud(before: RaidView, show: Show, noiseAfter: Int?, modifier: Modifier = Modifier) {
    // These only change a few times during a motion, and not on every frame.
    val motion = show.motion.takeIf { show.busy }
    val damage by remember(motion) { derivedStateOf { motion?.damageTaken(show.now) ?: 0 } }
    val tired by remember(motion) { derivedStateOf { motion?.energySpent(show.now) ?: 0 } }
    val turns by remember(motion) { derivedStateOf { motion?.turnsOver(show.now) ?: 0 } }
    val view = before.copy(
        turn = before.turn + turns, moreDeadIn = (before.moreDeadIn - turns).coerceAtLeast(0), tollIn = (before.tollIn - turns).coerceAtLeast(0),
        energy = before.energy.copy(value = (before.energy.value - tired).coerceAtLeast(0)), health = before.health.copy(value = before.health.value - damage),
    )
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Words("${view.place}. ${view.building}", Modifier.weight(1f), size = 21, bold = true, color = Look.paper, lines = 1, least = 15)
            if (view.status == RaidStatus.ACTIVE) MoreDead(view)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            Health(view, Modifier.weight(1f))
            Energy(view, Modifier.weight(1f))
        }
        NoiseBar(view.noise, view.noiseMarks, noiseAfter)
    }
}

@Composable
internal fun Health(view: RaidView, modifier: Modifier, onPaper: Boolean = false) = Points("Health", Icons.heart, view.health, view.health.value <= LOW, modifier, onPaper)

@Composable
internal fun Energy(view: RaidView, modifier: Modifier, onPaper: Boolean = false) = Points("Energy", Icons.bolt, view.energy, view.energy.value <= TIRED, modifier, onPaper)

/** The clock: when more of the dead come in, and when the time takes the next point. */
@Composable
private fun MoreDead(view: RaidView) {
    val close = view.moreDeadIn <= CLOSE
    val words = listOfNotNull("Turn ${view.turn}", "More dead in ${turns(view.moreDeadIn)}", view.warning, "Time takes ${if (view.energy.value > 0) "1 energy" else "1 health"} in ${turns(view.tollIn)}").joinToString(". ")
    Row(
        Modifier.clip(RoundedCornerShape(15.dp)).background(if (close) Look.danger else Look.paper.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 6.dp).clearAndSetSemantics { contentDescription = words },
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
    ) {
        Words("More dead in ${view.moreDeadIn}", color = Look.paper, lines = 1)
        Spacer(Modifier.width(5.dp))
        // Without energy it is health that goes next.
        val color = if (view.energy.value > 0 || close) Look.paper else Look.alarm
        Picture(if (view.energy.value > 0) Icons.bolt else Icons.heart, 15.dp, color)
        Words("${view.tollIn}", color = color, lines = 1)
    }
}

private val TRACK = Look.paper.copy(alpha = 0.17f)

/** One part for each point, in red when there are few left. It is light on the map and dark [onPaper]. */
@Composable
private fun Points(name: String, icon: Icon, meter: Meter, few: Boolean, modifier: Modifier, onPaper: Boolean) {
    val color = if (onPaper) (if (few) Look.danger else Look.ink) else if (few) Look.alarm else Look.paper
    val track = if (onPaper) Look.line else TRACK
    Row(
        modifier.clearAndSetSemantics { contentDescription = "$name ${meter.value} of ${meter.max}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Picture(icon, 18.dp, color)
        Canvas(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp))) {
            val wide = size.width / meter.max
            val gap = 2.dp.toPx()
            for (index in 0 until meter.max) {
                val last = if (index == meter.max - 1) 0f else gap
                drawRect(if (index < meter.value) color else track, Offset(index * wide, 0f), Size(wide - last, size.height))
            }
        }
    }
}

@Composable
private fun NoiseBar(noise: Meter, marks: List<NoiseMark>, after: Int?) {
    val color = if (marks.any { noise.value >= it.at }) Look.alarm else Look.paper
    val words = "Noise ${noise.value} of ${noise.max}. " + marks.joinToString { "${it.at} ${it.what}" }
    Row(
        Modifier.clearAndSetSemantics { contentDescription = words },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Picture(Icons.sound, 18.dp, Look.paper)
        Canvas(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp))) {
            fun across(value: Int) = size.width * value / noise.max
            drawRect(TRACK)
            if (after != null && after > noise.value) drawRect(Look.lamp, size = Size(across(after), size.height))
            drawRoundRect(color, size = Size(across(noise.value), size.height), cornerRadius = CornerRadius(5.dp.toPx()))
            for (mark in marks) drawRect(Look.night, Offset(across(mark.at) - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
        }
        val next = marks.firstOrNull { noise.value < it.at }?.what ?: "${marks.last().what} here"
        Words(next, Modifier.width(110.dp), size = 14, color = Look.paper, lines = 1, least = 10, align = TextAlign.End)
    }
}
