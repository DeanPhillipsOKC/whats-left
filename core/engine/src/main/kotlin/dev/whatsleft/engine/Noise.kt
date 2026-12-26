package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.NoiseRules
import dev.whatsleft.model.Arrival
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.Building
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.RoomId

/**
 * Moves the clock, brings in whatever was due by then, and changes the noise.
 * The building quietens while the turns pass, and the action's own noise lands at the end.
 */
internal fun Draft.spend(cost: ActionCost, rules: NoiseRules) {
    val before = state.turn
    val now = before + cost.turns
    setTurn(now)
    raid.arrivals.filter { it.turn in before + 1..now }.sortedBy { it.turn }
        .forEach { record(GameEvent.ArrivalReached(it)) }

    // Counted on the game's clock, so ten short actions quieten the building as much as one long one.
    val falls = now / rules.fallsEveryTurns - before / rules.fallsEveryTurns
    val quieter = (raid.noise - falls * rules.fallsBy).coerceAtLeast(0)
    changeNoise((quieter + cost.noise).coerceAtMost(rules.max), rules)
}

/** Sets off each threshold that noise rises past, lowest first. */
private fun Draft.changeNoise(to: Int, rules: NoiseRules) {
    val from = raid.noise
    if (to == from) return
    changeRaid { it.copy(noise = to) }
    record(GameEvent.NoiseChanged(from, to))

    // Compared across the whole action: noise that holds at a threshold has not crossed it again.
    fun crossed(threshold: Int) = (threshold in from + 1..to).also {
        if (it) record(GameEvent.NoiseThresholdCrossed(threshold))
    }

    val distances = distancesFrom(raid.room, raid.building)
    val exits = raid.building.passages.filter { it.to == null }
    if (crossed(rules.wakeSleepers.at)) {
        wakeSleepers { enemy -> distances[enemy.room].let { it != null && it <= rules.wakeSleepers.withinRooms } }
    }
    if (crossed(rules.drawGroup.at)) {
        exits.filter { it.from in distances }
            .minWithOrNull(compareBy({ distances.getValue(it.from) }, { it.id.value }))
            ?.let { expect(Arrival(ArrivalKind.GROUP, it.id, state.turn + rules.drawGroup.arrivesInTurns)) }
    }
    if (crossed(rules.swarm.at) && raid.arrivals.none { it.kind == ArrivalKind.SWARM }) {
        exits.forEach { expect(Arrival(ArrivalKind.SWARM, it.id, state.turn + rules.swarm.arrivesInTurns)) }
    }
}

private fun Draft.expect(arrival: Arrival) {
    changeRaid { it.copy(arrivals = it.arrivals + arrival) }
    record(GameEvent.ArrivalExpected(arrival))
}

/** Rooms to walk through to reach each room. Noise carries through closed doors, so they do not count. */
private fun distancesFrom(start: RoomId, building: Building): Map<RoomId, Int> {
    val distances = mutableMapOf(start to 0)
    val queue = ArrayDeque(listOf(start))
    while (queue.isNotEmpty()) {
        val room = queue.removeFirst()
        for (passage in building.passages) {
            val next = when (room) {
                passage.from -> passage.to
                passage.to -> passage.from
                else -> null
            }
            if (next != null && next !in distances) {
                distances[next] = distances.getValue(room) + 1
                queue += next
            }
        }
    }
    return distances
}
