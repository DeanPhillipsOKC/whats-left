package dev.whatsleft.app.raid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Paper over the map, for as long as one of the bar's lists is open. */
@Composable
internal fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Look.paper).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Words(title, Modifier.weight(1f), size = 26, bold = true)
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Look.chip).clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Close" },
                contentAlignment = Alignment.Center,
            ) { Picture(Icons.close, 22.dp, Look.ink) }
        }
        content()
    }
}

private const val COLUMNS = 4

/** One square of the pack. Something heavy takes two of them. */
private class Cell(val item: Subject?, val wide: Int)

/** Rows of squares, filled in order. Something heavy that no longer fits in a row starts the next one, and a lighter thing takes the hole it leaves. */
private fun rows(cells: List<Cell>, slots: Int): List<List<Cell>> {
    val left = cells.toMutableList()
    val rows = mutableListOf<List<Cell>>()
    var free = slots - cells.sumOf { it.wide }
    while (left.isNotEmpty() || free > 0) {
        val row = mutableListOf<Cell>()
        var space = COLUMNS
        while (space > 0) {
            val next = left.firstOrNull { it.wide <= space }
            if (next != null) {
                left -= next
                row += next
            } else if (free > 0) {
                free--
                row += Cell(null, 1)
            } else {
                break
            }
            space -= row.last().wide
        }
        rows += row
    }
    return rows
}

/** Everything carried, one square for each slot, and what lies within reach. [sorting] stands between the two. */
@Composable
internal fun PackSheet(view: PackView, chosen: Pick, onPick: (Pick) -> Unit, onClose: () -> Unit, sorting: @Composable () -> Unit = {}) = Sheet("Your pack", onClose) {
    // They are under the paper now, and what to eat depends on them.
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Health(view.health, Modifier.weight(1f), onPaper = true)
        Energy(view.energy, Modifier.weight(1f), onPaper = true)
    }
    if (view.used.isNotEmpty()) {
        Words("In use, takes no room", size = 19, bold = true)
        Grid(view.used, 0, chosen, onPick)
        Words("In the pack", size = 19, bold = true)
    }
    Grid(view.stowed, view.slots.max, chosen, onPick)
    // Its line is there whatever is chosen, so nothing moves.
    if (view.items.any { it.note != null }) Words((view.items + view.others).firstOrNull { it.pick == chosen }?.note ?: " ", Modifier.fillMaxWidth().height(24.dp.grown()), size = 17, lines = 1, least = 9, align = TextAlign.Center)
    sorting()
    if (view.others.isNotEmpty()) {
        Words(view.where, size = 19, bold = true)
        Grid(view.others, 0, chosen, onPick)
    }
    Row(Modifier.fillMaxWidth()) {
        for (stat in view.stats) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
                Words("${stat.value}${if (stat.raised) " ↑" else ""}", size = 24, bold = true)
                Words(stat.name, color = Look.soft, lines = 1)
            }
        }
    }
    view.learned?.let { Words("Learned: $it", Modifier.fillMaxWidth(), color = Look.soft, align = TextAlign.Center) }
}

@Composable
private fun Grid(items: List<Subject>, slots: Int, chosen: Pick, onPick: (Pick) -> Unit) {
    val cells = items.flatMap { item -> List(if (item.heavy) item.count else 1) { Cell(item, if (item.heavy) 2 else 1) } }
    // Several light ones share a square on the screen, whatever they take in the pack.
    val more = items.filter { !it.heavy }.sumOf { it.slots - 1 }
    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
        for (row in rows(cells, slots - more)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(GAP)) {
                for (cell in row) Square(cell, chosen, Modifier.weight(cell.wide.toFloat()), onPick)
                val rest = COLUMNS - row.sumOf { it.wide }
                if (rest > 0) Spacer(Modifier.weight(rest.toFloat()))
            }
        }
    }
}

private val ROUND = RoundedCornerShape(14.dp)

@Composable
private fun Square(cell: Cell, chosen: Pick, modifier: Modifier, onPick: (Pick) -> Unit) {
    // The gap between two squares belongs to whatever covers both.
    val shape = modifier.aspectRatio(if (cell.wide == 1) 1f else 2.09f)
    val item = cell.item
    if (item == null) {
        Spacer(
            shape.drawBehind {
                val wide = 2.dp.toPx()
                val dashes = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
                drawRoundRect(Look.line, Offset(wide, wide) / 2f, Size(size.width - wide, size.height - wide), CornerRadius(14.dp.toPx()), style = Stroke(wide, pathEffect = dashes))
            },
        )
        return
    }
    val picked = item.pick == chosen
    Box(
        shape.clip(ROUND).background(if (picked) Look.card else Look.chip).then(if (picked) Modifier.border(3.dp, Look.ink, ROUND) else Modifier)
            .selectable(picked, role = Role.RadioButton) { onPick(item.pick) }
            .clearAndSetSemantics {
                contentDescription = "${item.title}, ${item.detail}"
                role = Role.RadioButton
                selected = picked
                onClick { onPick(item.pick); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        item.item?.let { Art.of(it) }?.let { Painted(it, Modifier.fillMaxSize(0.76f)) }
        item.tag?.let { Words(it, Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 5.dp), size = 13, bold = true, color = Look.danger, lines = 1) }
        if (item.count > 1 && !item.heavy) Words("×${item.count}", Modifier.align(Alignment.BottomEnd).padding(end = 9.dp, bottom = 5.dp), size = 17, bold = true, lines = 1)
    }
}

/** What can be built, and what is missing for the rest. */
@Composable
internal fun BuildSheet(plans: List<BuildPlan>, chosen: Pick, onPick: (Pick) -> Unit, onClose: () -> Unit, above: @Composable () -> Unit = {}) = Sheet("Build", onClose) {
    above()
    plans.forEachIndexed { index, plan ->
        val pick = Pick.Plan(index)
        val picked = pick == chosen
        Row(
            Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(ROUND).background(if (picked) Look.card else Look.chip)
                .then(if (picked) Modifier.border(3.dp, Look.ink, ROUND) else Modifier)
                .selectable(picked, role = Role.RadioButton) { onPick(pick) }
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 12.dp, vertical = 8.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            Painted(plan.picture, Modifier.size(48.dp))
            Column {
                Words(plan.offer.head, size = 19, bold = true)
                Words(plan.missing ?: plan.offer.line, color = if (plan.missing != null) Look.danger else Look.soft)
            }
        }
    }
}

/** A quiet button on paper, outside the dock. */
@Composable
internal fun PlainButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 52.dp).clip(ROUND).background(Look.card).border(1.dp, Look.edge, ROUND).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Words(text, size = 17, bold = true) }
}
