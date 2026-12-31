package dev.whatsleft.app.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.people.portrait
import dev.whatsleft.model.SurvivorId

/** You, and whoever is with you. With two of them, a tap on a face makes the next order for that one only, and a second tap for everybody again. */
@Composable
internal fun Party(people: List<PersonView>, to: SurvivorId?, onTo: (SurvivorId?) -> Unit) = Row(Modifier.fillMaxWidth().height(PARTY.grown()), Arrangement.spacedBy(8.dp)) {
    val others = people.filter { !it.isYou && it.health.value > 0 }
    for (person in people) Member(person, isMeant = person.id == to, Modifier.weight(1f), if (person in others && others.size > 1) ({ onTo(person.id.takeIf { it != to }) }) else null)
}

private val PARTY = 60.dp

/** The orders, in one row. The one that counts is dark. */
@Composable
internal fun Orders(orders: List<OrderView>, ready: Boolean, onAct: (Deed) -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(44.dp.grown()), Arrangement.spacedBy(6.dp)) {
    for (order in orders) Row(
        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(if (order.isOn) Look.ink else Look.card).border(1.5.dp, if (order.isOn) Look.ink else Look.line, RoundedCornerShape(12.dp))
            .clickable(enabled = ready, role = Role.Button) { onAct(order.deed) }.clearAndSetSemantics {
                contentDescription = order.deed.name
                role = Role.Button
                selected = order.isOn
                onClick { if (ready) onAct(order.deed); ready }
            }.padding(horizontal = 6.dp),
        Arrangement.Center, Alignment.CenterVertically,
    ) { Words(order.deed.name, size = 15, bold = true, color = if (order.isOn) Look.paper else Look.ink, lines = 1, least = 9) }
}

/** A face with a name, health, and for you energy too. */
@Composable
private fun Member(person: PersonView, isMeant: Boolean, modifier: Modifier, onTap: (() -> Unit)?) {
    val words = "${person.name}, health ${person.health.value} of ${person.health.max}" + (if (person.risk > 0) ", ${person.risk} at risk" else "") + (person.warning?.let { ", $it" } ?: "") + (person.energy?.let { ", energy ${it.value} of ${it.max}" } ?: "") + if (person.doing.isEmpty()) "" else ", ${person.doing}"
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.fillMaxHeight().clip(shape).background(Look.line.copy(alpha = 0.55f)).then(if (isMeant) Modifier.border(2.5.dp, Look.lamp, shape) else Modifier)
            .then(if (onTap != null) Modifier.clickable(role = Role.Button, onClick = onTap) else Modifier)
            .clearAndSetSemantics {
                contentDescription = words
                if (onTap != null) {
                    role = Role.Button
                    selected = isMeant
                    onClick { onTap(); true }
                }
            }.padding(horizontal = 6.dp, vertical = 4.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Portrait(person.figure, Modifier.size(42.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Words(if (person.isYou) "You" else person.name, size = 15, bold = true, lines = 1, least = 10)
                person.warning?.let { Words(it, Modifier.weight(1f), size = 13, bold = true, color = Look.danger, lines = 1, least = 8) }
                if (person.doing.isNotEmpty()) Words(person.doing, Modifier.weight(1f), size = 13, color = Look.soft, lines = 1, least = 8)
            }
            Points("Health", Icons.heart, person.health, person.health.value <= LOW, Modifier.fillMaxWidth(), onPaper = true, risk = person.risk, small = true)
            person.energy?.let { Points("Energy", Icons.bolt, it, it.value <= TIRED, Modifier.fillMaxWidth(), onPaper = true, small = true) }
        }
    }
}

/** A face in a circle. */
@Composable
internal fun Portrait(figure: Figure, modifier: Modifier) = Spacer(modifier.clip(RoundedCornerShape(10.dp)).background(Look.soft).drawWithCache { onDrawBehind { portrait(figure) } })
