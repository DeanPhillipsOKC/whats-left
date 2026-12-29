package dev.whatsleft.engine.raid

import dev.whatsleft.content.HourRules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.Toll
import dev.whatsleft.engine.pay
import dev.whatsleft.engine.priceOf
import dev.whatsleft.model.GameState
import dev.whatsleft.model.RaidStatus

/** An hour in the building wears the survivor down, and one who has nothing left dies of it. */
internal fun Draft.feelTheHour(hour: HourRules) {
    if (raid.status != RaidStatus.ACTIVE || (state.turn - raid.startedAt) % hour.turns != 0) return
    pay(priceOf(hour.energy, state.survivor).let { it.copy(health = it.health.coerceAtMost(state.survivor.health)) }, Toll.CLOCK)
    if (state.survivor.health == 0) die()
}

/** How many hours have passed since the door. */
internal fun GameState.hoursInside(hour: HourRules): Int = (turn - raid.startedAt) / hour.turns

/** The turn on which the hour strikes next. */
internal fun GameState.nextHour(hour: HourRules): Int = raid.startedAt + (hoursInside(hour) + 1) * hour.turns

internal fun Draft.die() {
    changeRaid { it.copy(status = RaidStatus.DIED) }
    record(RaidEvent.SurvivorDied(state.survivor.id, raid.room))
}
