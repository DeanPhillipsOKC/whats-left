package dev.whatsleft.app.town

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.R
import dev.whatsleft.app.home.AFTER_SCREEN
import dev.whatsleft.app.home.hours
import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.raid.Bar
import dev.whatsleft.app.raid.BigButton
import dev.whatsleft.app.raid.Dock
import dev.whatsleft.app.raid.Energy
import dev.whatsleft.app.raid.Head
import dev.whatsleft.app.raid.Health
import dev.whatsleft.app.raid.Look
import dev.whatsleft.app.raid.Meter
import dev.whatsleft.app.raid.NoButton
import dev.whatsleft.app.raid.Painted
import dev.whatsleft.app.raid.Panel
import dev.whatsleft.app.raid.Two
import dev.whatsleft.app.raid.Words
import dev.whatsleft.app.raid.grown
import dev.whatsleft.app.raid.plainDeed
import dev.whatsleft.model.GameAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The pictures of the town. They are read while somebody is still at home, so they are there when the map opens. */
@Composable
internal fun rememberTown(): TownArt? {
    val resources = LocalResources.current
    return produceState(TownArt.ready) { value = TownArt.load(resources) }.value
}

/** What is said on the map besides where things are. */
internal data class Traveler(val figure: Figure, val dayNumber: Int, val health: Meter, val energy: Meter, val wounded: String?, /** Before going out. */ val warning: String?, val news: String)

/**
 * The map: the whole city first, and a neighborhood once it is tapped. From home it can be closed again. Whoever stands outside sees
 * where they are, and can go on from there.
 */
@Composable
internal fun TownScreen(art: TownArt?, view: TownView, you: Traveler, onAct: (GameAction) -> Unit, onClose: () -> Unit, onOpenJournal: () -> Unit, onOpenMore: () -> Unit) {
    val trip = remember { Trip(view.here.takeIf { view.at != null }, view.home) }
    var chosen by remember(view) { mutableStateOf<Target.Place?>(null) }
    var news by remember(you.news) { mutableStateOf(you.news) }
    var ready by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(view) {
        ready = false
        delay(AFTER_SCREEN)
        ready = true
    }
    val isHome = view.at == null
    fun whole() {
        chosen = null
        scope.launch { trip.whole() }
    }
    BackHandler(chosen != null || trip.isInside || isHome) { if (trip.isWalking) trip.finish() else if (chosen != null) chosen = null else if (trip.isInside) whole() else onClose() }

    fun travel(to: PlaceView?) {
        val action = (if (to == null) view.goHome else to.go)?.choice?.action ?: return
        val hours = if (to == null) view.homeHours else to.there
        if (art == null) return onAct(action)
        scope.launch { trip.walk(art.way(view, view.at, to), hours, to?.part ?: view.home) { onAct(action) } }
    }

    fun tap(target: Target) {
        news = ""
        when (target) {
            is Target.Part -> {
                chosen = null
                scope.launch { trip.into(target.part.id) }
            }
            // Where somebody stands already, there is nowhere to go.
            is Target.Place -> chosen = target.takeIf { it.place != view.at }
            Target.Nothing -> if (trip.isWalking) trip.finish() else chosen = null
        }
    }

    Column(Modifier.fillMaxSize().background(Look.night)) {
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 8.dp), Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().height(30.dp.grown()), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Words("Day ${you.dayNumber}", size = 22, bold = true, color = Look.paper, lines = 1)
                Words(clock(view.hour + trip.passed.toInt()), Modifier.weight(0.8f), size = 17, color = Look.paper, lines = 1, least = 9)
                Health(you.health, Modifier.weight(1f))
                Energy(you.energy, Modifier.weight(1f))
            }
            you.wounded?.let { Words(it, size = 15, bold = true, color = Look.alarm, lines = 1, least = 10) }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (art != null) TownPicture(art, view, trip, chosen, you.figure, Modifier.fillMaxSize(), onTap = ::tap)
            if (trip.isInside && !trip.isWalking) Box(
                Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xE812151C)).clickable(role = Role.Button) { whole() }.heightIn(min = 48.dp).padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Words("Whole city", size = 17, bold = true, color = Look.paper, lines = 1) }
            val said = if (trip.isWalking) "" else news.ifEmpty { if (chosen?.place != null || isHome && !trip.isInside) you.warning.orEmpty() else "" }
            if (said.isNotEmpty()) Words(
                said, Modifier.align(Alignment.BottomCenter).padding(10.dp).background(Color(0xD812151C), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 7.dp),
                size = 17, color = if (said == you.warning) Look.alarm else Look.paper, lines = 4, least = 11, align = TextAlign.Center,
            )
        }
        Dock {
            val place = chosen?.place
            val goesHome = chosen != null && place == null
            val part = view.parts.first { it.id == trip.part }.takeIf { trip.isInside && it.id != view.here }
            when {
                trip.isWalking -> Head(if (goesHome) "Going home" else "On the way", "You walk, and you listen")
                place != null -> Head(place.name, if (place.emptyFor > 0) "Nothing new for ${if (place.emptyFor == 1) "1 day" else "${place.emptyFor} days"}" else if (place.id == view.light) "Somebody has a light on" else place.kind.takeIf { it != place.name }.orEmpty())
                goesHome -> Head("Home", "Everything is safe there")
                part != null -> Head(part.name, part.line)
                isHome -> Head("Where to?", if (trip.isInside) "Tap a building, or look at the whole city" else "Tap a neighborhood")
                else -> Head("Outside", view.at!!.name)
            }
            Facts(view, place, part, goesHome, trip.isWalking)
            val canAct = ready && !trip.isWalking
            Two(
                { left ->
                    if (trip.isWalking) NoButton(left)
                    else if (chosen != null) BigButton(plainDeed("Not now", "", R.drawable.icon_back), left, canAct, null, {}) { chosen = null }
                    else if (isHome) BigButton(plainDeed("Stay home", "", R.drawable.icon_sleep), left, canAct, null, {}) { onClose() }
                    else NoButton(left)
                },
                { right ->
                    val deed = if (trip.isWalking) null else if (place != null) place.go else if (isHome) null else view.goHome
                    if (deed == null) NoButton(right) else BigButton(deed, right, canAct, null, {}) { travel(place) }
                },
            )
            Bar(null, null, allowed = { !trip.isWalking && (it == Panel.JOURNAL || it == Panel.MORE) }, onPackPlaced = {}) { if (it == Panel.JOURNAL) onOpenJournal() else onOpenMore() }
        }
    }
}

/** How far it is and how dangerous, over the day as a bar. It is always as high, so the map never moves. */
@Composable
private fun Facts(view: TownView, place: PlaceView?, part: PartView?, goesHome: Boolean, isWalking: Boolean) = Column(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(74.dp.grown()), Arrangement.spacedBy(8.dp)) {
    val far = if (isWalking) null else if (place != null) place.there else if (goesHome) view.homeHours else part?.hours
    val danger = if (isWalking) null else place?.danger ?: part?.danger
    Row(Modifier.fillMaxWidth().height(34.dp.grown()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (far != null) Fact { Words(if (far == 0) "Next door, no time" else "${hours(far)} away", size = 17, bold = true, lines = 1, least = 10) }
        if (danger != null) Fact {
            Row(Modifier.clearAndSetSemantics { }) { for (step in 1..3) Painted(R.drawable.icon_skull, Modifier.size(24.dp.grown()).alpha(if (step <= danger) 1f else 0.18f)) }
            Words(DANGER[danger], size = 17, bold = true, color = if (danger == 3) Look.danger else Look.ink, lines = 1, least = 10)
        }
        if (place?.left != null && !isWalking) Fact(Modifier.weight(1f, fill = false)) {
            Painted(R.drawable.icon_pack, Modifier.size(24.dp.grown()))
            Words(place.left, size = 17, bold = true, lines = 1, least = 8)
        }
    }
    Hours(view.hour, view.day, go = if (place == null || place.emptyFor > 0) 0 else place.there, back = if (place != null) place.back else if (goesHome || part == null) view.homeHours else 0)
}

@Composable
private fun Fact(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Row(modifier.fillMaxHeight().background(Look.chip, RoundedCornerShape(10.dp)).padding(horizontal = 11.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { content() }

/** The day as a bar: what is gone, the road there, what is left, and the road home. After its end it is night. */
@Composable
private fun Hours(hour: Int, day: Int, go: Int, back: Int) {
    val end = hour + go + back
    val left = day - end
    Row(
        Modifier.fillMaxWidth().height(30.dp.grown()).clip(RoundedCornerShape(9.dp)).background(Look.chip).clearAndSetSemantics { contentDescription = if (left < 0) "You would be home after dark" else "${hours(left)} of light left after the road" },
    ) {
        @Composable
        fun part(hours: Int, name: String, color: Color, ink: Color = Look.ink) {
            if (hours > 0) Box(Modifier.weight(hours.toFloat()).fillMaxHeight().background(color), Alignment.Center) { if (hours > 1) Words(name, size = 14, color = ink, lines = 1, least = 6) }
        }
        part(minOf(hour, day), "Gone", Look.edge, Look.soft)
        part(go, "There", ROAD)
        part(left, "${hours(left)} left", Look.chip)
        // So much of the way home as is walked in the dark is black.
        val dark = (-left).coerceIn(0, back)
        part(back - dark, "Home", ROAD)
        part(dark, "Dark", Look.night, Look.paper)
    }
}

private val ROAD = Color(0xFFE9BE62)

/** The first night: two lights in the whole city. Yours, and one under the cliff. */
@Composable
internal fun FirstNight(art: TownArt, view: TownView, figure: Figure, onDone: () -> Unit) {
    var glow by remember { mutableFloatStateOf(0f) }
    var over by remember { mutableStateOf(false) }
    val trip = remember { Trip(null, view.home) }
    LaunchedEffect(Unit) {
        animate(0f, NIGHT, animationSpec = tween(900)) { value, _ -> glow = value }
        delay(4_500)
        over = true
    }
    LaunchedEffect(over) { if (over) onDone() }
    BackHandler { over = true }
    Box(Modifier.fillMaxSize().background(Look.night).clickable(role = Role.Button, onClickLabel = "Sleep on") { over = true }) {
        TownPicture(art, view, trip, null, figure, Modifier.fillMaxSize(), night = { glow }) { over = true }
        Words(
            "You can’t sleep. Far out, under the cliff, somebody has a light on.", Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xD812151C)).padding(horizontal = 24.dp, vertical = 40.dp),
            size = 22, color = Look.paper, align = TextAlign.Center,
        )
        Spacer(Modifier.statusBarsPadding())
    }
}

private const val NIGHT = 0.84f
