package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Step
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Life
import dev.whatsleft.model.RaidStatus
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
    /** How many days they lived in this home. */
    val days: Int,
    /** Set when nobody can live in the home any more. */
    val home: HomeEnd?,
    /** Who did it. */
    val killer: String,
    /** What was in the pack. */
    val carried: List<Carried>,
    /** All that came of it, on one line. */
    val record: String,
)

/** A home that stood for so many [days], and the [longest] that one person lived in it. */
data class HomeEnd(val days: Int, val longest: Int, val name: String)

data class Carried(val item: ItemTypeId, val name: String, val count: Int)

/** The end of one life. [isLost] says that nobody can move in after it. */
internal fun summaryOf(state: GameState, tally: Tally, content: GameContent, isLost: Boolean): RunSummary {
    val raid = state.raid
    val home = state.home
    val days = home.day - home.movedIn + 1
    val inside = raid.status == RaidStatus.DIED
    val fled = !inside && state.survivor.health > 0
    val building = if (inside) content.buildings.getValue(raid.building.type).name else "Home"
    val room = if (inside) content.rooms.getValue(raid.building.rooms.first { it.id == raid.room }.type).name else "yard"
    fun names(stacks: List<ItemStack>) = stacks.joinToString { content.nameOf(it) }.ifEmpty { "nothing" }
    val found = names(tally.found.map { (item, count) -> ItemStack(item, count) })
    val pack = names(state.survivor.pack)
    val end = (home.former + Life(state.survivor.name, days)).maxBy { it.days }.let { HomeEnd(home.day, it.days, it.name) }.takeIf { isLost }
    return RunSummary(
        title = if (fled) "You got away, on day ${home.day}." else if (inside) "You died in the $room, on day ${home.day}." else "The herd got in, on day ${home.day}.",
        building = if (inside) raid.building.type else HOUSE,
        days = days,
        home = end,
        killer = if (fled) "The house belongs to the herd now." else if (!inside) "You held out as long as you could." else if (tally.lastHitBy == FIRE) "The gas got you." else if (tally.lastHitBy == HUNGER) "You had nothing left to go on." else "A ${tally.lastHitBy} got you.",
        carried = state.survivor.pack.map { Carried(it.item, content.nameOf(it), it.count) },
        record = listOfNotNull(
            building,
            if (fled) "gave up the house to the herd, day $days" else "died in the $room to ${if (!inside) "the herd" else if (tally.lastHitBy == HUNGER) HUNGER else "a ${tally.lastHitBy}"}, day $days",
            "name ${state.survivor.name}",
            "prizes ${state.survivor.prizes}",
            turns(state.turn),
            "peak noise ${tally.peakNoise}",
            "damage ${tally.damage}",
            "found $found",
            "still had $pack",
            content.learned(state.survivor)?.let { "learned $it" },
            end?.let { "the house stood ${it.days} ${if (it.days == 1) "day" else "days"}" },
        ).joinToString(" · "),
    )
}

/** What the end of a life at home is a picture of. */
private val HOUSE = BuildingTypeId("building.house")

/** One line of the journal. Before there was a home, a run had a score and no days. Of the oldest lines only [all] is known. */
internal class PastRun(line: String) {
    private val parts = line.split(" · ")
    private val end = parts.firstNotNullOfOrNull(DIED::matchEntire)
    private val starved = parts.firstNotNullOfOrNull(STARVED::matchEntire)
    private val rest = parts.drop(1).filter { !DIED.matches(it) && !STARVED.matches(it) && !it.startsWith(SCORE) }

    /** The days lived, or the score of an older run. */
    val number = end?.groupValues?.get(3)?.ifEmpty { null } ?: parts.firstOrNull { it.startsWith(SCORE) }?.removePrefix(SCORE)
    val isScore = end?.groupValues?.get(3).isNullOrEmpty()
    val killer = (end?.groupValues?.get(2) ?: "hunger".takeIf { starved != null })?.replaceFirstChar { it.uppercase() }

    /** The room and the building it ended in. */
    val where = listOfNotNull(end?.groupValues?.get(1), rest.firstOrNull()?.substringAfterLast(", ")).joinToString(", ")
    val day = runCatching { LocalDate.parse(line.take(10)).format(DAY) }.getOrNull()
    val isKnown = number != null && killer != null && day != null
    val all = if (isKnown) rest.map { part -> part.replaceFirstChar { it.uppercase() } } else listOf(line)

    private companion object {
        val DIED = Regex("(?:died in|gave up) the (.+) to (?:an? )?(.+), (?:building \\d+|day (\\d+))")
        /** From before hunger stopped at 1 health. */
        val STARVED = Regex("starved after building \\d+")
        const val SCORE = "score "
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    }
}
