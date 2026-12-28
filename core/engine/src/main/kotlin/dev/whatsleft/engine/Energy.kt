package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.HourRules
import dev.whatsleft.model.Defense
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Hold
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.Toll

/** What something takes: [energy], and [health] for every point of energy that is missing. */
data class Price(val energy: Int, val health: Int)

internal fun priceOf(cost: Int, survivor: Survivor): Price =
    cost.coerceAtMost(survivor.energy).let { Price(it, cost - it) }

/** Nobody can choose to give their last health. */
internal fun canPay(cost: Int, survivor: Survivor): Boolean = priceOf(cost, survivor).health < survivor.health

/** The energy [action] is worth, before it is known who pays. */
internal fun GameContent.energyFor(action: GameAction, survivor: Survivor): Int = when (action) {
    is GameAction.Strike -> strikeOf(survivor).energy + if (action.sure) rules.energyCosts.sureStrike else 0
    is GameAction.SprintPast -> rules.energyCosts.sprintPast
    is GameAction.Shove -> rules.energyCosts.shove
    is GameAction.ForceDoor -> rules.energyCosts.forceDoor
    is GameAction.Sleep -> rules.home.sleep.energy
    is GameAction.HoldFence -> when (action.how) {
        Hold.STRIKE -> rules.home.intruders.strikeEnergy
        Hold.NAIL -> rules.home.herd.nail.energy
        Hold.BOARDS -> rules.home.herd.boards.energy
        else -> 0
    }
    is GameAction.Defend -> if (action.how == Defense.STRIKE) rules.home.intruders.strikeEnergy else 0
    else -> 0
}

/** Everybody has to be able to sleep, so a night leaves the last health alone. */
internal fun GameContent.priceOf(action: GameAction, survivor: Survivor): Price =
    priceOf(energyFor(action, survivor), survivor).let { if (action is GameAction.Sleep) it.copy(health = it.health.coerceAtMost(survivor.health - 1)) else it }

internal fun Draft.pay(price: Price, toll: Toll) {
    if (price.energy == 0 && price.health == 0) return
    changeSurvivor { it.copy(energy = it.energy - price.energy, health = it.health - price.health) }
    record(GameEvent.EnergySpent(price.energy, price.health, toll))
}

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
    record(GameEvent.SurvivorDied(state.survivor.id, raid.room))
}
