package dev.whatsleft.app.raid

import dev.whatsleft.app.people.Figure
import dev.whatsleft.app.people.Mood
import dev.whatsleft.engine.Engine
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.SharedEvent
import dev.whatsleft.engine.Step
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.fight.FightEvent
import dev.whatsleft.engine.raid.RaidEvent
import dev.whatsleft.model.BuildingTypeId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Life
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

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
    /** Where you fell, while somebody else went on. */
    val fellIn: RoomId? = null,
    /** How many buildings they went into, and how many of the dead they put down. */
    val buildings: Int = 0,
    val killed: Int = 0,
) {
    fun after(before: GameState, step: Step): Tally {
        val hits = step.events.mapNotNull { event ->
            when (event) {
                is FightEvent.PersonBitten -> (event.by to event.damage).takeIf { event.who == before.you }
                is FightEvent.PersonHurt -> (event.by to event.damage).takeIf { event.who == before.you }
                else -> null
            }
        }
        val finds = step.events.filterIsInstance<RaidEvent.ItemFound>().map { it.found } +
            step.events.filterIsInstance<RaidEvent.ItemLeftBehind>().map { it.left }
        val kinds = kindsIn(before, step)
        val hungry = step.starves(before.you)
        val fell = step.state.survivor.health == 0 && before.survivor.health > 0
        return copy(
            peakNoise = maxOf(peakNoise, step.state.raid.noise),
            damage = damage + hits.sumOf { it.second },
            hungry = this.hungry || hungry,
            killed = killed + step.killsOf(before.you),
            fellIn = fellIn ?: before.raid.room.takeIf { fell },
            found = finds.fold(found) { all, stack -> all + (stack.item to (all[stack.item] ?: 0) + stack.count) },
            lastHitBy = if (fell && step.events.any { it is RaidEvent.RoomBurned }) FIRE else if (fell && hungry) HUNGER else hits.lastOrNull()?.let { kinds.getValue(it.first).title.lowercase() } ?: lastHitBy,
        )
    }
}

/** Whoever goes down after a blow went down by it. */
private fun Step.killsOf(who: SurvivorId): Int {
    var by: SurvivorId? = null
    return events.count { event ->
        if (event is FightEvent.PersonStruck) by = event.action.who
        event is FightEvent.DeadHurt && event.dies && by == who
    }
}

/** Time took health, because there was no energy left. */
internal fun Step.starves(who: SurvivorId) = events.any { it is SharedEvent.EnergySpent && it.who == who && it.toll == Toll.CLOCK && it.health > 0 }

/** What killed somebody whose last health went to the clock. */
private const val HUNGER = "hunger"

/** What killed somebody who shot in the middle of the gas. */
private const val FIRE = "fire"

/** How a run ended. */
data class RunSummary(
    val title: String,
    /** Where it ended. */
    val building: BuildingTypeId,
    /** How light it was then. */
    val light: Daylight,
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

/** Down, and still alive. */
data class Fall(
    val title: String,
    val you: Figure,
    /** Whoever carries them home. */
    val helper: Figure?,
    /** How they get home. */
    val home: String,
    val wounded: String,
    /** What stays behind. Empty when somebody carries it home. */
    val lost: List<Carried>,
)

/** What a fall costs. So many more are [left] before the next one is the end. */
internal fun fallOf(state: GameState, content: GameContent, left: Int, helper: Figure?): Fall {
    val raid = state.raid
    val by = raid.broughtBy
    val nights = content.rules.falls.nights
    return Fall(
        "You went down in the ${roomOf(state, content)}.",
        state.survivor.figure(Mood.OUT, content, stained = 2), helper,
        if (by != null) "$by carries you home." else if (state.survivor.pack.isEmpty()) "You crawl home." else "Your pack stays there.",
        "Wounded for $nights nights." + if (left <= 1) " Another fall kills." else "",
        if (by != null) emptyList() else state.survivor.pack.map { Carried(it.item, content.nameOf(it), it.count) },
    )
}

/** Where you went down. */
private fun roomOf(state: GameState, content: GameContent): String {
    val raid = state.raid
    val at = raid.fellAt
    val room = raid.building.rooms.firstOrNull { at != null && it.area.holds(at.squares()) } ?: raid.building.rooms.first { it.id == raid.room }
    return content.rooms.getValue(room.type).name.lowercase()
}

data class Carried(val item: ItemTypeId, val name: String, val count: Int)

/** How many hours of light there are in the building, also after the survivor died in there. */
internal fun Engine.lightInside(state: GameState) = lightLeft(state.copy(raid = state.raid.copy(status = RaidStatus.ACTIVE)))

/** The end of one life, with so many hours of [light] left. [isLost] says that nobody can move in after it. */
internal fun summaryOf(state: GameState, tally: Tally, content: GameContent, isLost: Boolean, light: Int): RunSummary {
    val raid = state.raid
    val home = state.home
    val days = home.day - state.survivor.movedIn + 1
    val inside = raid.status == RaidStatus.DIED
    val building = if (inside) content.nameOf(raid.building) else "Home"
    val room = if (inside) content.rooms.getValue(raid.building.rooms.first { it.id == (tally.fellIn ?: raid.room) }.type).name else "house"
    fun names(stacks: List<ItemStack>) = stacks.joinToString { content.nameOf(it) }.ifEmpty { "nothing" }
    val found = names(tally.found.map { (item, count) -> ItemStack(item, count) })
    val pack = names(state.survivor.pack)
    val end = (home.former + Life(state.survivor.name, days)).maxBy { it.days }.let { HomeEnd(home.day, it.days, it.name) }.takeIf { isLost }
    return RunSummary(
        title = if (inside) "You died in the $room, on day ${home.day}." else "You died at home, on day ${home.day}.",
        building = if (inside) raid.building.type else HOUSE,
        light = if (inside) Daylight.of(light) else Daylight.NIGHT,
        days = days,
        home = end,
        killer = if (!inside) "You held out as long as you could." else if (tally.lastHitBy == FIRE) "The gas got you." else if (tally.lastHitBy == HUNGER) "You had nothing left to go on." else "A ${tally.lastHitBy} got you.",
        carried = state.survivor.pack.map { Carried(it.item, content.nameOf(it), it.count) },
        record = listOfNotNull(
            building,
            "died in the $room to ${if (!inside) "the dead" else if (tally.lastHitBy == HUNGER) HUNGER else "a ${tally.lastHitBy}"}, day $days",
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
