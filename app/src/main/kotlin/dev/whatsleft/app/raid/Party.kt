package dev.whatsleft.app.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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

/** Everybody inside, with the one who is played marked. A tap plays somebody else. */
@Composable
internal fun Party(people: List<PersonView>, modifier: Modifier, onTurn: (SurvivorId) -> Unit) = Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    for (person in people) Member(person) { onTurn(person.id) }
}

@Composable
private fun Member(person: PersonView, onTurn: () -> Unit) {
    val left = person.actions?.let { ", $it ${if (it == 1) "action" else "actions"} left" }.orEmpty()
    val words = "${person.name}, health ${person.health.value} of ${person.health.max}" + (if (person.risk > 0) ", ${person.risk} at risk" else "") + left
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier.clip(shape).background(Look.night.copy(alpha = 0.82f)).border(2.dp, if (person.isPlayed) Look.lamp else Look.paper.copy(alpha = 0.25f), shape)
            .clickable(role = Role.RadioButton, onClick = onTurn).clearAndSetSemantics {
                contentDescription = words
                role = Role.RadioButton
                selected = person.isPlayed
                onClick { onTurn(); true }
            }.padding(start = 3.dp, end = 12.dp, top = 3.dp, bottom = 3.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Portrait(person.figure, Modifier.size(44.dp))
        Column(Modifier.width(62.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Words(person.name, size = 15, bold = person.isPlayed, color = Look.paper, lines = 1, least = 10)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                val low = person.health.value - person.risk <= LOW
                Picture(Icons.heart, 13.dp, if (low) Look.alarm else Look.paper)
                Words("${person.health.value}", size = 14, bold = true, color = if (low) Look.alarm else Look.paper, lines = 1)
                if (person.actions != null) Spacer(Modifier.width(3.dp))
                // One for each action that is left of this turn.
                repeat(person.actions ?: 0) { Box(Modifier.size(8.dp).background(Look.lamp, CircleShape)) }
            }
        }
    }
}

/** A face in a circle. */
@Composable
private fun Portrait(figure: Figure, modifier: Modifier) = Spacer(modifier.clip(CircleShape).background(Look.paper.copy(alpha = 0.16f)).drawWithCache { onDrawBehind { portrait(figure) } })
