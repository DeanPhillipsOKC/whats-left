package dev.whatsleft.app.raid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Everything stops for this. It lies over the whole screen, and a tap anywhere goes on once it is [ready]. */
@Composable
internal fun Learned(lesson: Lesson, ready: Boolean, onClose: () -> Unit) {
    val size = remember(lesson) { Animatable(0.7f) }
    LaunchedEffect(lesson) { size.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) }
    fun close() {
        if (ready) onClose()
    }
    Box(
        Modifier.fillMaxSize().background(Look.night.copy(alpha = 0.8f)).clickable(onClick = ::close, role = Role.Button).clearAndSetSemantics {
            contentDescription = "Learned: ${lesson.name}. ${lesson.line} The first one is free."
            role = Role.Button
            onClick { close(); true }
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(36.dp).fillMaxWidth().graphicsLayer { scaleX = size.value; scaleY = size.value }.background(Look.paper, RoundedCornerShape(22.dp)).padding(horizontal = 22.dp, vertical = 26.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
        ) {
            Words("You have learned", size = 17, color = Look.soft)
            Box(Modifier.size(148.dp).background(Look.lamp.copy(alpha = 0.35f), CircleShape), Alignment.Center) { Painted(lesson.picture, Modifier.size(112.dp)) }
            Words(lesson.name, size = 32, bold = true, lines = 1)
            Words(lesson.line, size = 19, align = TextAlign.Center)
            Words("The first one is free.", size = 17, bold = true, align = TextAlign.Center)
        }
    }
}
