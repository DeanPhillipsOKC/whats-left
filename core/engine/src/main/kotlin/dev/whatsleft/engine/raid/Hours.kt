package dev.whatsleft.engine.raid

import dev.whatsleft.content.HourRules
import dev.whatsleft.content.Rules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.town.lightLeft
import dev.whatsleft.model.Arrival
import dev.whatsleft.model.ArrivalKind
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Passage
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RoomId

/** How many hours have passed since the door. */
internal fun GameState.hoursInside(hour: HourRules): Int = (turn - raid.startedAt) / hour.turns

/** The turn on which the hour strikes next. */
internal fun GameState.nextHour(hour: HourRules): Int = raid.startedAt + (hoursInside(hour) + 1) * hour.turns

/** The nearest to [room] as sound travels, open or not. */
internal fun Raid.nearestExit(room: RoomId): Passage? {
    val distances = distancesFrom(room, building) { true }
    return building.passages.filter { it.to == null && it.from in distances }
        .minWithOrNull(compareBy({ distances.getValue(it.from) }, { it.id.value }))
}

/** The dead who come with the hour are on their way a little before it. */
internal fun Draft.expectTheHour(rules: Rules) {
    val strikes = state.nextHour(rules.hour)
    if (strikes - state.turn != rules.hour.noticedTurnsAhead) return
    val dead = state.deadWithTheHour(rules)
    raid.nearestExit(raid.room)?.let { exit -> repeat(dead) { expect(Arrival(ArrivalKind.WANDERER, exit.id, strikes)) } }
}

/** How many of the dead walk in when the hour strikes next, unless they find nobody. */
internal fun GameState.deadWithTheHour(rules: Rules): Int = when {
    hoursInside(rules.hour) + 1 < rules.hour.deadFrom -> 0
    lightLeft(rules.day, rules.hour) == 0 -> rules.day.deadAfterDark
    else -> rules.hour.dead
}

internal fun Draft.expect(arrival: Arrival) {
    changeRaid { it.copy(arrivals = it.arrivals + arrival) }
    record(RaidEvent.ArrivalExpected(arrival))
}
