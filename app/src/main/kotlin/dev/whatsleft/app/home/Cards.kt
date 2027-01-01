package dev.whatsleft.app.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.raid.Look
import dev.whatsleft.app.raid.Night
import dev.whatsleft.app.raid.Painted
import dev.whatsleft.app.raid.Words
import dev.whatsleft.app.raid.choice

/** Something to learn from the prize that was brought home. */
@Composable
internal fun Lessons(lessons: List<Lesson>, chosen: Int, onPick: (Int) -> Unit) = Night {
    Words("You got better.", size = 26, bold = true, color = Look.paper)
    lessons.forEachIndexed { index, lesson -> LessonCard(lesson, index == chosen, Modifier.weight(1f)) { onPick(index) } }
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
