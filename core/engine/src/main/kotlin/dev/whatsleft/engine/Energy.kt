package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.model.Survivor

/** What something takes: [energy], and [health] for every point of energy that is missing. */
data class Price(val energy: Int, val health: Int)

internal fun priceOf(cost: Int, survivor: Survivor): Price =
    cost.coerceAtMost(survivor.energy).let { Price(it, cost - it) }

/** Nobody can choose to give their last health. */
internal fun canPay(cost: Int, survivor: Survivor): Boolean = priceOf(cost, survivor).health < survivor.health

internal fun Draft.pay(price: Price, toll: Toll) {
    if (price.energy == 0 && price.health == 0) return
    changeSurvivor { it.copy(energy = it.energy - price.energy, health = it.health - price.health) }
    record(SharedEvent.EnergySpent(price.energy, price.health, toll, state.you))
}

internal fun Draft.restore(health: Int, energy: Int, content: GameContent) {
    val most = content.limitsOf(state.survivor)
    val before = state.survivor
    changeSurvivor {
        it.copy(health = (it.health + health).coerceAtMost(most.health), energy = (it.energy + energy).coerceAtMost(most.energy))
    }
    val after = state.survivor
    if (after != before) record(SharedEvent.SurvivorRestored(after.health - before.health, after.energy - before.energy, state.you))
}
