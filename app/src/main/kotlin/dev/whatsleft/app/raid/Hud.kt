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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/** The same moment while [show] is still on its way there: whatever it has taken so far is gone already. */
@Composable
internal fun moving(before: RaidView, show: Show): RaidView {
    // These only change a few times during a motion, and not on every frame.
    val motion = show.motion.takeIf { show.busy } ?: return before
    val damage by remember(motion) { derivedStateOf { motion.damageTaken(show.now) } }
    val tired by remember(motion) { derivedStateOf { motion.energySpent(show.now) } }
    val turns by remember(motion) { derivedStateOf { motion.turnsOver(show.now) } }
    val (loud, new) = remember(motion) { derivedStateOf { motion.noise(show.now, before.noise.value, before.noiseNew) } }.value
    fun Meter.less(by: Int) = copy(value = (value - by).coerceAtLeast(0))
    return before.copy(
        noise = before.noise.copy(value = loud), noiseNew = new, turn = before.turn + turns, hour = before.hour.copy(left = (before.hour.left - turns).coerceAtLeast(0)),
        people = before.people.map { if (it.isYou) it.copy(health = it.health.less(damage), energy = it.energy?.less(tired), risk = 0) else it.copy(risk = 0) },
    )
}

/** On top of the map: what you are here for, with the [pack], and how loud it is. [noiseAfter] is where the noise would go with the button under the finger. */
@Composable
internal fun Hud(view: RaidView, noiseAfter: Int?, modifier: Modifier = Modifier, pack: @Composable () -> Unit = {}) {
    Column(modifier.fillMaxWidth().height(HUD.grown()).padding(horizontal = 14.dp), Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
        // A long name has to fit beside the clock, also in the largest letters.
        CompositionLocalProvider(LocalDensity provides LocalDensity.current.run { Density(density, minOf(fontScale, 1.1f)) }) { Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Words(view.goal, Modifier.weight(1f), size = 17, bold = true, color = Look.paper, lines = 2, least = 8)
            Hour(view)
            pack()
        } }
        // What this turn sets off comes before what is on its way already.
        val passes = view.noiseMarks.lastOrNull { it.at in view.noise.value + 1..view.noise.value + view.noiseNew }
        NoiseBar(
            "Noise", view.noise, view.noiseMarks, passes?.what ?: view.drawn ?: view.noiseMarks.firstOrNull { view.noise.value < it.at }?.what.orEmpty(),
            isDanger = passes != null || view.drawn != null, noiseAfter, view.noiseNew, inOneLine = true,
        )
    }
}

/** What the two lines at the top take, without the phone's own bar. */
internal val HUD = 82.dp

@Composable
internal fun Health(health: Meter, modifier: Modifier, onPaper: Boolean = false) = Points("Health", Icons.heart, health, health.value <= LOW, modifier, onPaper)

@Composable
internal fun Energy(energy: Meter, modifier: Modifier, onPaper: Boolean = false) = Points("Energy", Icons.bolt, energy, energy.value <= TIRED, modifier, onPaper)

/** The only clock: a ring that fills until the hour strikes. Just before, it says what that takes. */
@Composable
private fun Hour(view: RaidView) {
    val hour = view.hour
    val tired = view.energy.value < hour.energy
    val words = listOfNotNull("Turn ${view.turn}", "The hour strikes in ${turns(hour.left)} and takes ${hour.energy} ${if (tired) "health" else "energy"}", if (hour.light == 0) "It is dark" else "${hour.light} hours of light left", view.warning).joinToString(". ")
    Row(
        Modifier.clip(RoundedCornerShape(15.dp)).background(if (hour.isClose) Look.danger else Look.paper.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 5.dp).clearAndSetSemantics { contentDescription = words },
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        Ring(hour, if (hour.isClose) Look.paper else Look.lamp)
        Words("Hour in ${hour.left}", color = Look.paper, lines = 1)
        if (!hour.isClose && hour.light <= LATE) Words(if (hour.light == 0) "· dark" else "· ${hour.light} h light", color = Look.paper.copy(alpha = 0.75f), lines = 1)
        if (hour.isClose) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                Words("−${hour.energy}", color = Look.paper, bold = true, lines = 1)
                // Without energy it is health that goes next.
                Picture(if (tired) Icons.heart else Icons.bolt, 14.dp, Look.paper)
            }
        }
    }
}

/** With so few hours of light left, it is time to think of the way home. */
private const val LATE = 3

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
internal fun Points(name: String, icon: Icon, meter: Meter, few: Boolean, modifier: Modifier, onPaper: Boolean, risk: Int = 0, small: Boolean = false) {
    val color = if (onPaper) (if (few) Look.danger else Look.ink) else if (few) Look.alarm else Look.paper
    val track = if (onPaper) Look.line else TRACK
    Row(
        modifier.clearAndSetSemantics { contentDescription = "$name ${meter.value} of ${meter.max}" + if (risk > 0) ", $risk at risk" else "" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (small) 5.dp else 8.dp),
    ) {
        Picture(icon, if (small) 13.dp else 18.dp, color)
        Canvas(Modifier.weight(1f).height(if (small) 8.dp else 10.dp).clip(RoundedCornerShape(5.dp))) {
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

/**
 * How loud it is, with a line at each of the [marks] where that has consequences. It [says] which ones, in red when they are here already.
 * [new] comes on top when the turn is over, and has another shade until then.
 */
@Composable
internal fun NoiseBar(title: String, noise: Meter, marks: List<NoiseMark>, says: String, isDanger: Boolean, after: Int?, new: Int = 0, inOneLine: Boolean = false) {
    val isLoud = marks.any { noise.value + new >= it.at }
    val words = "$title: ${noise.value} of ${noise.max}. " + (if (new > 0) "$new more from this turn. " else "") + marks.joinToString { "${it.at} ${it.what}" } + if (says.isEmpty()) "" else ". $says"
    val bar = @Composable { modifier: Modifier -> Bar(noise, marks, after, new, isLoud, modifier) }
    if (inOneLine) return Row(Modifier.fillMaxWidth().height(20.dp.grown()).clearAndSetSemantics { contentDescription = words }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Picture(Icons.sound, 16.dp, Look.paper)
        bar(Modifier.weight(1f))
        Words(says, Modifier.width(96.dp), size = 14, bold = isDanger, color = if (isDanger) Look.alarm else Look.paper, lines = 1, least = 9, align = TextAlign.End)
    }
    Column(Modifier.clearAndSetSemantics { contentDescription = words }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Picture(Icons.sound, 16.dp, Look.paper)
            Words(title, Modifier.weight(1f), size = 14, color = Look.paper, lines = 1, least = 10)
            Words(says, Modifier.weight(0.8f), size = 14, bold = isDanger, color = if (isDanger) Look.alarm else Look.paper, lines = 1, least = 10, align = TextAlign.End)
        }
        bar(Modifier.fillMaxWidth())
    }
}

@Composable
private fun Bar(noise: Meter, marks: List<NoiseMark>, after: Int?, new: Int, isLoud: Boolean, modifier: Modifier) =
    Canvas(modifier.height(10.dp).clip(RoundedCornerShape(5.dp))) {
        fun across(value: Int) = size.width * value.coerceAtMost(noise.max) / noise.max
        drawRect(TRACK)
        if (after != null && after > noise.value) drawRect(Look.lamp, size = Size(across(after), size.height))
        if (new > 0) drawRect(if (isLoud) NEW_LOUD else NEW, size = Size(across(noise.value + new), size.height))
        drawRoundRect(if (isLoud) Look.alarm else Look.paper, size = Size(across(noise.value), size.height), cornerRadius = CornerRadius(5.dp.toPx()))
        for (mark in marks) drawRect(Look.night, Offset(across(mark.at) - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
    }

/** What this turn adds to the noise. */
private val NEW = Color(0xFF9C978C)
private val NEW_LOUD = Color(0xFFB9796B)
