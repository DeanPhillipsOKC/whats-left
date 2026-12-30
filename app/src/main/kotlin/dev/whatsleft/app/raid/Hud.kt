package dev.whatsleft.app.raid

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.whatsleft.model.RaidStatus

/** On top of the map: where you are, and how you are doing. [noiseAfter] is where the noise would go with the button under the finger. */
@Composable
internal fun Hud(before: RaidView, show: Show, noiseAfter: Int?, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    // These only change a few times during a motion, and not on every frame.
    val motion = show.motion.takeIf { show.busy }
    val damage by remember(motion) { derivedStateOf { motion?.damageTaken(show.now) ?: 0 } }
    val tired by remember(motion) { derivedStateOf { motion?.energySpent(show.now) ?: 0 } }
    val turns by remember(motion) { derivedStateOf { motion?.turnsOver(show.now) ?: 0 } }
    val view = before.copy(
        turn = before.turn + turns, hour = before.hour.copy(left = (before.hour.left - turns).coerceAtLeast(0)),
        energy = before.energy.copy(value = (before.energy.value - tired).coerceAtLeast(0)), health = before.health.copy(value = before.health.value - damage),
    )
    Column(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Words(view.building, Modifier.weight(1f), size = 21, bold = true, color = Look.paper, lines = 1, least = 11)
            if (view.status == RaidStatus.ACTIVE) Hour(view)
            end()
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            Points("Health", Icons.heart, view.health, view.health.value <= LOW, Modifier.weight(1f), onPaper = false, risk = if (show.busy) 0 else view.risk)
            Energy(view.energy, Modifier.weight(1f))
        }
        NoiseBar(view.noise, view.noiseMarks, view.drawn ?: view.noiseMarks.firstOrNull { view.noise.value < it.at }?.what ?: "${view.noiseMarks.last().what} here", isDanger = view.drawn != null, noiseAfter)
    }
}

@Composable
internal fun Health(health: Meter, modifier: Modifier, onPaper: Boolean = false) = Points("Health", Icons.heart, health, health.value <= LOW, modifier, onPaper)

@Composable
internal fun Energy(energy: Meter, modifier: Modifier, onPaper: Boolean = false) = Points("Energy", Icons.bolt, energy, energy.value <= TIRED, modifier, onPaper)

/** The only clock: a ring that fills until the hour strikes. Just before, it says what that brings. */
@Composable
private fun Hour(view: RaidView) {
    val hour = view.hour
    val tired = view.energy.value < hour.energy
    val brings = listOfNotNull(if (hour.dead > 0) "${hour.dead} more dead" else null, "takes ${hour.energy} ${if (tired) "health" else "energy"}").joinToString(" and ")
    val words = listOfNotNull("Turn ${view.turn}", "The hour strikes in ${turns(hour.left)}: $brings", if (hour.light == 0) "It is dark" else "${hour.light} hours of light left", view.warning).joinToString(". ")
    Row(
        Modifier.clip(RoundedCornerShape(15.dp)).background(if (hour.isClose) Look.danger else Look.paper.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 5.dp).clearAndSetSemantics { contentDescription = words },
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        Ring(hour, if (hour.isClose) Look.paper else Look.lamp)
        Words("Hour in ${hour.left}", color = Look.paper, lines = 1)
        if (!hour.isClose) Words(if (hour.light == 0) "· dark" else "· ${hour.light} h light", color = Look.paper.copy(alpha = 0.75f), lines = 1)
        if (hour.isClose) {
            if (hour.dead > 0) Words("+${hour.dead} dead", color = Look.paper, bold = true, lines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                Words("−${hour.energy}", color = Look.paper, bold = true, lines = 1)
                // Without energy it is health that goes next.
                Picture(if (tired) Icons.heart else Icons.bolt, 14.dp, Look.paper)
            }
        }
    }
}

/** One part for each turn that has passed, around the sun. */
@Composable
private fun Ring(hour: HourView, color: Color) = Canvas(Modifier.size(20.dp)) {
    val wide = 3.dp.toPx()
    val part = 360f / hour.turns
    drawCircle(color, size.width * 0.2f)
    for (turn in 0 until hour.turns) {
        drawArc(
            if (turn < hour.turns - hour.left) color else Look.paper.copy(alpha = 0.28f), -90 + turn * part + 4, part - 8, useCenter = false,
            Offset(wide, wide) / 2f, Size(size.width - wide, size.height - wide), style = Stroke(wide),
        )
    }
}

private val TRACK = Look.paper.copy(alpha = 0.17f)

/** One part for each point, in red when there are few left. The last ones are striped when they are at [risk]. It is light on the map and dark [onPaper]. */
@Composable
private fun Points(name: String, icon: Icon, meter: Meter, few: Boolean, modifier: Modifier, onPaper: Boolean, risk: Int = 0) {
    val color = if (onPaper) (if (few) Look.danger else Look.ink) else if (few) Look.alarm else Look.paper
    val track = if (onPaper) Look.line else TRACK
    Row(
        modifier.clearAndSetSemantics { contentDescription = "$name ${meter.value} of ${meter.max}" + if (risk > 0) ", $risk at risk" else "" },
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
                if (index < meter.value && index >= meter.value - risk) clipRect(index * wide, 0f, index * wide + wide - last, size.height) {
                    drawRect(Look.danger)
                    for (line in 0..(wide / (3 * gap)).toInt() + 2) drawLine(Look.paper, Offset(index * wide + line * 3 * gap, 0f), Offset(index * wide + line * 3 * gap - size.height, size.height), gap)
                }
            }
        }
    }
}

/** How loud it is, with a line at each of the [marks] where that has consequences. It [says] which ones, in red when they are here already. */
@Composable
internal fun NoiseBar(noise: Meter, marks: List<NoiseMark>, says: String, isDanger: Boolean, after: Int?) {
    val color = if (marks.any { noise.value >= it.at }) Look.alarm else Look.paper
    val words = "Noise ${noise.value} of ${noise.max}. " + marks.joinToString { "${it.at} ${it.what}" } + if (says.isEmpty()) "" else ". $says"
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
        Words(says, Modifier.width(110.dp), size = 14, bold = isDanger, color = if (isDanger) Look.alarm else Look.paper, lines = 1, least = 10, align = TextAlign.End)
    }
}
