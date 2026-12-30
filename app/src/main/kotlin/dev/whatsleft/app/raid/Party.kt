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
internal fun Party(people: List<PersonView>, to: SurvivorId?, modifier: Modifier, onTo: (SurvivorId?) -> Unit) = Row(modifier, Arrangement.spacedBy(8.dp)) {
    val others = people.filter { !it.isYou && it.health.value > 0 }
    for (person in people) Member(person, isMeant = person.id == to, if (person in others && others.size > 1) ({ onTo(person.id.takeIf { it != to }) }) else null)
}

/** The orders, in one row. The one that counts is dark. */
@Composable
internal fun Orders(orders: List<OrderView>, ready: Boolean, onAct: (Deed) -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(44.dp.grown()), Arrangement.spacedBy(6.dp)) {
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

@Composable
private fun Member(person: PersonView, isMeant: Boolean, onTap: (() -> Unit)?) {
    val words = "${person.name}, health ${person.health.value} of ${person.health.max}" + (if (person.risk > 0) ", ${person.risk} at risk" else "") + if (person.doing.isEmpty()) "" else ", ${person.doing}"
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier.clip(shape).background(Look.night.copy(alpha = 0.82f)).border(2.dp, if (person.isYou || isMeant) Look.lamp else Look.paper.copy(alpha = 0.25f), shape)
            .then(if (onTap != null) Modifier.clickable(role = Role.Button, onClick = onTap) else Modifier)
            .clearAndSetSemantics {
                contentDescription = words
                if (onTap != null) {
                    role = Role.Button
                    selected = isMeant
                    onClick { onTap(); true }
                }
            }.padding(start = 3.dp, end = 12.dp, top = 3.dp, bottom = 3.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Portrait(person.figure, Modifier.size(44.dp))
        Column(Modifier.width(if (person.isYou) 60.dp else 96.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Words(person.name, size = 15, bold = person.isYou, color = Look.paper, lines = 1, least = 10)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                val low = person.health.value - person.risk <= LOW
                Picture(Icons.heart, 13.dp, if (low) Look.alarm else Look.paper)
                Words("${person.health.value}", size = 14, bold = true, color = if (low) Look.alarm else Look.paper, lines = 1)
                if (person.doing.isNotEmpty()) Words(person.doing, size = 13, color = Look.paper.copy(alpha = 0.85f), lines = 1, least = 8)
            }
        }
    }
}

/** A face in a circle. */
@Composable
private fun Portrait(figure: Figure, modifier: Modifier) = Spacer(modifier.clip(CircleShape).background(Look.paper.copy(alpha = 0.16f)).drawWithCache { onDrawBehind { portrait(figure) } })
