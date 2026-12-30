package dev.whatsleft.engine.raid

import dev.whatsleft.content.HourRules
import dev.whatsleft.content.Rules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.distancesFrom
import dev.whatsleft.engine.town.lightLeft
import dev.whatsleft.model.Arrival
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Passage
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RoomId

/** How many hours have passed since the door. */
internal fun GameState.hoursInside(hour: HourRules): Int = (turn - raid.startedAt) / hour.turns

/** The turn on which the hour strikes next. */
internal fun GameState.nextHour(hour: HourRules): Int = raid.startedAt + (hoursInside(hour) + 1) * hour.turns

internal fun Draft.expect(arrival: Arrival) {
    changeRaid { it.copy(arrivals = it.arrivals + arrival) }
    record(RaidEvent.ArrivalExpected(arrival))
}
