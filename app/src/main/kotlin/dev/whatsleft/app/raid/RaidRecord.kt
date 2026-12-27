package dev.whatsleft.app.raid

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Step
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.RaidStatus

/** What has to be counted while a raid goes on, because the state only holds what is true now. */
data class Tally(
    val peakNoise: Int = 0,
    val damage: Int = 0,
    val found: Map<ItemTypeId, Int> = emptyMap(),
    /** The last to land a hit, as a title. */
    val lastHitBy: String? = null,
) {
    fun after(before: GameState, step: Step): Tally {
        val hits = step.events.filterIsInstance<GameEvent.SurvivorHurt>()
        val finds = step.events.filterIsInstance<GameEvent.ItemFound>().map { it.found }
        val kinds = (before.raid.enemies + step.state.raid.enemies).associate { it.id to it.kind }
        return Tally(
            peakNoise = maxOf(peakNoise, step.state.raid.noise),
            damage = damage + hits.sumOf { it.damage },
            found = finds.fold(found) { all, stack -> all + (stack.item to (all[stack.item] ?: 0) + stack.count) },
            lastHitBy = hits.lastOrNull()?.let { kinds.getValue(it.by).title.lowercase() } ?: lastHitBy,
        )
    }
}

/** One finished raid as a line for the log. With the seed and the same build, it can be started again. */
internal fun recordOf(seed: Long, state: GameState, tally: Tally, content: GameContent): String {
    val building = state.raid.building
    val room = building.rooms.first { it.id == state.raid.room }
    fun names(stacks: List<ItemStack>) = stacks.joinToString { content.nameOf(it) }.ifEmpty { "nothing" }
    val died = state.raid.status == RaidStatus.DIED
    return listOf(
        content.buildings.getValue(building.type).name,
        if (died) "died in the ${content.rooms.getValue(room.type).name} to a ${tally.lastHitBy}" else "got out",
        turns(state.turn),
        "peak noise ${tally.peakNoise}",
        "damage ${tally.damage}",
        "found ${names(tally.found.map { (item, count) -> ItemStack(item, count) })}",
        "${if (died) "still had" else "carried out"} ${names(state.survivor.pack)}",
        "seed $seed",
    ).joinToString(" · ")
}
