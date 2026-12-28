package dev.whatsleft.app.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.whatsleft.app.raid.BigButton
import dev.whatsleft.app.raid.Deed
import dev.whatsleft.app.raid.Dock
import dev.whatsleft.app.raid.Energy
import dev.whatsleft.app.raid.GAP
import dev.whatsleft.app.raid.Head
import dev.whatsleft.app.raid.Health
import dev.whatsleft.app.raid.Icons
import dev.whatsleft.app.raid.Look
import dev.whatsleft.app.raid.Painted
import dev.whatsleft.app.raid.Picture
import dev.whatsleft.app.raid.Two
import dev.whatsleft.app.raid.Words
import dev.whatsleft.app.raid.grown
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Hold
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Any of these can be the button on the right. The back door is the last, and works from every side. */
private data class Way(val how: Hold?, val name: String, val deed: Deed)

private fun Hold.tile() = when (this) {
    Hold.STRIKE -> "Strike"
    Hold.NAIL -> "Nail"
    Hold.BREATHE -> "Breathe"
    Hold.BOARDS -> "Boards"
    Hold.TANK -> "Tank"
    Hold.LURE -> "Lure"
}

/** The night of the herd: four sides to choose from, a strike on the left, and on the right whatever else is chosen under it. */
@Composable
internal fun HerdScreen(game: HomeGame, onAct: (GameAction) -> Unit) {
    val view = game.view
    val herd = checkNotNull(view.herd)
    // Where most of them are is where to look first.
    var side by remember { mutableStateOf(herd.sides.maxBy { it.here.size * 2 + it.next }.side) }
    var stands by remember { mutableStateOf(FenceSide.FRONT) }
    var chosen by remember { mutableStateOf<Hold?>(Hold.NAIL) }
    var ready by remember { mutableStateOf(false) }
    val walker = remember { Walker(FenceSide.FRONT.stand) }
    val scope = rememberCoroutineScope()
    val now by rememberUpdatedState(game)
    LaunchedEffect(Unit) {
        delay(AFTER_SCREEN)
        ready = true
    }
    fun act(deed: Deed) {
        val action = deed.choice?.action ?: return
        val to = (action as? GameAction.HoldFence)?.side ?: return onAct(action)
        val doing = Doing(to.stand + (to.stand - Offset(4f, 4.5f)) * 0.2f, to.stand, loud = action.how == Hold.TANK, run = alongTheFence(stands, to))
        scope.launch {
            walker.act(doing) {
                stands = to
                val before = now.view
                onAct(action)
                val hurt = now.view.health.value - before.health.value
                listOfNotNull(if (hurt < 0) Rise("$hurt health", loud = true) else null, if (action.how == Hold.BREATHE) Rise("+${now.view.energy.value - before.energy.value} energy") else null)
            }
        }
    }
    val here = herd.sides.first { it.side == side }
    val ways = here.ways.map { (how, deed) -> Way(how, how.tile(), deed) } + Way(null, "Leave", herd.flee)
    // What was used up is no longer chosen, and what can't be done here gives way to what can.
    val way = ways.firstOrNull { it.how == chosen && (it.deed.choice != null || it.how != Hold.NAIL) } ?: ways.first { it.how == Hold.BREATHE }
    Column(Modifier.fillMaxSize().background(Look.night)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            val top = HUD.grown() + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            HomePicture(view, walker, null, Modifier.fillMaxSize(), top, NEWS.grown() + 10.dp, side, { if (walker.busy) walker.finish() else side = it }) {}
            Hud(view, herd)
            Box(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 8.dp).heightIn(max = 78.dp.grown()), contentAlignment = Alignment.BottomCenter) {
                if (!walker.busy) Words(game.news.joinToString(" "), size = 17, color = Look.paper, lines = 3, least = 11, align = TextAlign.Center, glow = true)
            }
        }
        Dock {
            Head(here.name, here.line)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(58.dp.grown()), Arrangement.spacedBy(GAP)) {
                for (each in herd.sides) {
                    val count = if (each.next > 0) "${each.here.size}, +${each.next} next" else "${each.here.size} here"
                    Tile(each.side == side, "${each.name}, $count, ${each.boards.value} boards", { if (!walker.busy) side = each.side }) { color ->
                        Words(each.side.title, size = 16, bold = true, color = color, lines = 1)
                        Words(if (each.here.isEmpty() && each.next == 0) "quiet" else count, size = 14, color = if (each.boards.value == 0 && each.here.isNotEmpty() && each.side != side) Look.danger else color, lines = 1, least = 9)
                    }
                }
            }
            val canAct = ready && !walker.busy
            Two({ BigButton(here.strike, it, canAct, null, {}) { act(here.strike) } }, { BigButton(way.deed, it, canAct, null, {}) { act(way.deed) } })
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(62.dp.grown()), Arrangement.spacedBy(GAP)) {
                for (each in ways) Tile(each === way, "Choose: ${each.deed.name}", { chosen = each.how }, Modifier.alpha(if (each.deed.choice == null) 0.42f else 1f)) { color ->
                    Painted(each.deed.picture, Modifier.size(28.dp))
                    Words(each.name, size = 14, color = color, lines = 1, least = 8)
                }
            }
        }
    }
}

@Composable
private fun RowScope.Tile(picked: Boolean, words: String, onPick: () -> Unit, modifier: Modifier = Modifier, content: @Composable (Color) -> Unit) = Column(
    modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(if (picked) Look.ink else Look.chip)
        .selectable(picked, role = Role.RadioButton, onClick = onPick)
        .clearAndSetSemantics {
            contentDescription = words
            role = Role.RadioButton
            selected = picked
            onClick { onPick(); true }
        },
    Arrangement.Center, Alignment.CenterHorizontally,
) { content(if (picked) Look.paper else Look.ink) }

@Composable
private fun Hud(view: HomeView, herd: HerdView) = Column(
    Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Look.night.copy(alpha = 0.85f), Look.night.copy(alpha = 0f)))).statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Words("The herd", Modifier.weight(1f), size = 24, bold = true, color = Look.paper, lines = 1)
        Pill("Dawn in ${herd.turnsLeft}", isDanger = false)
        Row(Modifier.clearAndSetSemantics { contentDescription = "${view.scrap} scrap" }, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            Picture(Icons.scrap, 18.dp, Look.paper)
            Words("${view.scrap}", size = 18, color = Look.paper, lines = 1)
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Health(view.health, Modifier.weight(1f))
        Energy(view.energy, Modifier.weight(1f))
    }
}
