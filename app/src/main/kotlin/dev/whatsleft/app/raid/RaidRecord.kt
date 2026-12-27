package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Step
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RaidStatus
import kotlinx.serialization.Serializable

/** What has to be counted while a run goes on, because the state only holds what is true now. */
@Serializable
data class Tally(
    val peakNoise: Int = 0,
    val damage: Int = 0,
    /** Everything searches turned up, whether or not there was room for it. */
    val found: Map<ItemTypeId, Int> = emptyMap(),
    /** The last to land a hit, as a title. */
    val lastHitBy: String? = null,
) {
    fun after(before: GameState, step: Step): Tally {
        val hits = step.events.filterIsInstance<GameEvent.SurvivorHurt>()
        val finds = step.events.filterIsInstance<GameEvent.ItemFound>().map { it.found } +
            step.events.filterIsInstance<GameEvent.ItemLeftBehind>().map { it.left }
        val kinds = (before.raid.enemies + step.state.raid.enemies).associate { it.id to it.kind }
        return Tally(
            peakNoise = maxOf(peakNoise, step.state.raid.noise),
            damage = damage + hits.sumOf { it.damage },
            found = finds.fold(found) { all, stack -> all + (stack.item to (all[stack.item] ?: 0) + stack.count) },
            lastHitBy = hits.lastOrNull()?.let { kinds.getValue(it.by).title.lowercase() } ?: lastHitBy,
        )
    }
}

/** How a run ended, and all that came of it. */
data class RunSummary(val title: String, val lines: List<String>, /** The same on one line. */ val record: String)

internal fun searched(buildings: Int) = "$buildings ${if (buildings == 1) "building" else "buildings"} searched"

internal fun summaryOf(state: GameState, tally: Tally, best: Int, content: GameContent): RunSummary {
    val raid = state.raid
    val died = raid.status == RaidStatus.DIED
    val number = state.run.behind.size + 1
    val score = state.run.score
    val buildings = (state.run.behind + raid.building.type).joinToString { content.buildings.getValue(it).name }
    val room = content.rooms.getValue(raid.building.rooms.first { it.id == raid.room }.type).name
    fun names(stacks: List<ItemStack>) = stacks.joinToString { content.nameOf(it) }.ifEmpty { "nothing" }
    val found = names(tally.found.map { (item, count) -> ItemStack(item, count) })
    val pack = names(state.survivor.pack)
    return RunSummary(
        title = if (died) "You died in the $room, in building $number." else "You starved after building $number.",
        lines = listOfNotNull(
            "${searched(score)}${when {
                score > best -> ", your best yet."
                best > 0 -> ". Your best is $best."
                else -> "."
            }}",
            "$buildings. ${turns(state.turn)}, peak noise ${tally.peakNoise}, ${tally.damage} damage taken.",
            content.learned(state.survivor)?.let { "You got better: $it." },
            "You found: $found.",
            "Still in your pack: $pack.",
        ),
        record = listOf(
            buildings,
            if (died) "died in the $room to a ${tally.lastHitBy}, building $number" else "starved after building $number",
            "score $score",
            turns(state.turn),
            "peak noise ${tally.peakNoise}",
            "damage ${tally.damage}",
            "found $found",
            "still had $pack",
        ).joinToString(" · "),
    )
}
