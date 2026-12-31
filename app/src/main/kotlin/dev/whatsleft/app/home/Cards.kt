package dev.whatsleft.app.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.R
import dev.whatsleft.app.raid.FrontOf
import dev.whatsleft.app.raid.Icons
import dev.whatsleft.app.raid.Look
import dev.whatsleft.app.raid.Night
import dev.whatsleft.app.raid.Painted
import dev.whatsleft.app.raid.Picture
import dev.whatsleft.app.raid.Words
import dev.whatsleft.app.raid.choice

/** Something to learn from the prize that was brought home. */
@Composable
internal fun Lessons(lessons: List<Lesson>, chosen: Int, onPick: (Int) -> Unit) = Night {
    Words("You got better.", size = 26, bold = true, color = Look.paper)
    lessons.forEachIndexed { index, lesson -> LessonCard(lesson, index == chosen, Modifier.weight(1f)) { onPick(index) } }
}

/** Where to go today. */
@Composable
internal fun Places(places: List<Place>, chosen: Int, warning: String?, onPick: (Int) -> Unit) = Night {
    Words("Where to?", size = 26, bold = true, color = Look.paper)
    if (warning != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Picture(Icons.heart, 22.dp, Look.alarm)
        Words(warning, size = 18, bold = true, color = Look.alarm, lines = 2)
    }
    places.forEachIndexed { index, place -> PlaceCard(place, index == chosen, Modifier.weight(1f)) { onPick(index) } }
}

@Composable
private fun PlaceCard(place: Place, picked: Boolean, modifier: Modifier, onPick: () -> Unit) {
    Box(modifier.fillMaxWidth().choice("${place.building}, ${place.detail}", picked, onPick)) {
        FrontOf(place.type, place.dead.last, Modifier.fillMaxSize())
        Row(
            Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color(0xE80D0F14)))
                .padding(start = 16.dp, end = 16.dp, top = 30.dp, bottom = 11.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Words(place.building, size = 23, bold = true, color = Look.paper, lines = 1, least = 14)
                // What it is known for is in the dock too, and a pack comes before that.
                if (place.left == null) Words(if (place.risky) "${place.prize}, more to find" else place.prize, size = 16, color = Look.lamp, lines = 1, least = 10) else Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Painted(R.drawable.icon_pack, Modifier.size(24.dp))
                    Words(place.left, size = 17, bold = true, color = Look.lamp, lines = 1, least = 9)
                }
            }
            if (place.forHome != null) Painted(place.forHome, Modifier.size(46.dp))
            Painted(place.mealPicture, Modifier.size(34.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Painted(R.drawable.icon_dead, Modifier.size(34.dp))
                Words(if (place.dead.first == place.dead.last) "${place.dead.first}" else "${place.dead.first}–${place.dead.last}", size = 17, color = Look.paper, lines = 1)
            }
        }
    }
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
