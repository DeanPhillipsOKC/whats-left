package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Step
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Toll
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.Serializable

/** What has to be counted while a run goes on, because the state only holds what is true now. */
@Serializable
data class Tally(
    val peakNoise: Int = 0,
    val damage: Int = 0,
    /** Everything searches turned up, whether or not there was room for it. */
    val found: Map<ItemTypeId, Int> = emptyMap(),
    /** The last to take health, as a title. */
    val lastHitBy: String? = null,
    /** The time in a building has taken health before. */
    val hungry: Boolean = false,
    /** The kinds of the dead that were seen in this run. */
    val met: Set<EnemyKind> = emptySet(),
) {
    fun after(before: GameState, step: Step): Tally {
        val hits = step.events.filterIsInstance<GameEvent.SurvivorHurt>()
        val finds = step.events.filterIsInstance<GameEvent.ItemFound>().map { it.found } +
            step.events.filterIsInstance<GameEvent.ItemLeftBehind>().map { it.left }
        val kinds = (before.raid.enemies + step.state.raid.enemies).associate { it.id to it.kind }
        val hungry = step.starves()
        return copy(
            peakNoise = maxOf(peakNoise, step.state.raid.noise),
            damage = damage + hits.sumOf { it.damage },
            hungry = this.hungry || hungry,
            found = finds.fold(found) { all, stack -> all + (stack.item to (all[stack.item] ?: 0) + stack.count) },
            lastHitBy = if (step.events.any { it is GameEvent.RoomBurned } && step.state.isOver) FIRE else if (hungry && step.state.isOver) HUNGER else hits.lastOrNull()?.let { kinds.getValue(it.by).title.lowercase() } ?: lastHitBy,
        )
    }
}

/** Time took health, because there was no energy left. */
internal fun Step.starves() = events.any { it is GameEvent.EnergySpent && it.toll == Toll.CLOCK && it.health > 0 }

/** What killed somebody whose last health went to the clock. */
private const val HUNGER = "hunger"

/** What killed somebody who shot in the middle of the gas. */
private const val FIRE = "fire"

/** How a run ended. */
data class RunSummary(
    val title: String,
    /** Where it ended. */
    val building: BuildingTypeId,
    val score: Int,
    /** Next to the best run before it. */
    val best: String,
    /** Who did it. */
    val killer: String,
    /** What was in the pack. */
    val carried: List<Carried>,
    /** All that came of it, on one line. */
    val record: String,
)

data class Carried(val item: ItemTypeId, val name: String, val count: Int)

internal fun summaryOf(state: GameState, tally: Tally, best: Int, content: GameContent): RunSummary {
    val raid = state.raid
    val number = state.run.behind.size + 1
    val score = state.run.score
    val buildings = (state.run.behind + raid.building.type).joinToString { content.buildings.getValue(it).name }
    val room = content.rooms.getValue(raid.building.rooms.first { it.id == raid.room }.type).name
    fun names(stacks: List<ItemStack>) = stacks.joinToString { content.nameOf(it) }.ifEmpty { "nothing" }
    val found = names(tally.found.map { (item, count) -> ItemStack(item, count) })
    val pack = names(state.survivor.pack)
    return RunSummary(
        title = "You died in the $room, in building $number.",
        building = raid.building.type,
        score = score,
        best = if (score > best) "Your best yet" else if (best > 0) "Your best is $best" else "",
        killer = if (tally.lastHitBy == FIRE) "The gas got you." else if (tally.lastHitBy == HUNGER) "You had nothing left to go on." else "A ${tally.lastHitBy} got you.",
        carried = state.survivor.pack.map { Carried(it.item, content.nameOf(it), it.count) },
        record = listOfNotNull(
            buildings,
            "died in the $room to ${if (tally.lastHitBy == HUNGER) HUNGER else "a ${tally.lastHitBy}"}, building $number",
            "score $score",
            "prizes ${state.run.prizes}",
            turns(state.turn),
            "peak noise ${tally.peakNoise}",
            "damage ${tally.damage}",
            "found $found",
            "still had $pack",
            content.learned(state.survivor)?.let { "learned $it" },
        ).joinToString(" · "),
    )
}

/** One line of the journal. Only [all] is known of a line from before the game kept score. */
internal class PastRun(line: String) {
    private val parts = line.split(" · ")
    private val end = parts.firstNotNullOfOrNull(DIED::matchEntire)
    private val starved = parts.firstNotNullOfOrNull(STARVED::matchEntire)
    private val rest = parts.drop(1).filter { !DIED.matches(it) && !STARVED.matches(it) && !it.startsWith(SCORE) }

    val score = parts.firstOrNull { it.startsWith(SCORE) }?.removePrefix(SCORE)
    val killer = (end?.groupValues?.get(2) ?: "hunger".takeIf { starved != null })?.replaceFirstChar { it.uppercase() }

    /** The room and the building it ended in. */
    val where = listOfNotNull(end?.groupValues?.get(1), rest.firstOrNull()?.substringAfterLast(", ")).joinToString(", ")
    val day = runCatching { LocalDate.parse(line.take(10)).format(DAY) }.getOrNull()
    val isKnown = score != null && killer != null && day != null
    val all = if (isKnown) rest.map { part -> part.replaceFirstChar { it.uppercase() } } else listOf(line)

    private companion object {
        val DIED = Regex("died in the (.+) to (?:an? )?(.+), building \\d+")
        /** From before hunger stopped at 1 health. */
        val STARVED = Regex("starved after building \\d+")
        const val SCORE = "score "
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    }
}
