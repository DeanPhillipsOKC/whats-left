package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId

/** Everything in the pack, and at home in the stash, that would do some good now. An item that would change nothing is not offered. */
internal fun itemActions(state: GameState, content: GameContent): List<GameAction> {
    val survivor = state.survivor
    val most = content.limitsOf(survivor)
    val within = if (state.isAtHome) (survivor.pack + state.home.stash).distinctBy { it.item } else survivor.pack
    return within.filter { stack ->
        val use = content.items.getValue(stack.item).use
        use != null && ((use.health > 0 && survivor.health < most.health) || (use.energy > 0 && survivor.energy < most.energy))
    }.map { GameAction.UseItem(it.item) }
}

/** Works at once, before the turns it takes have passed. */
internal fun Draft.useItem(action: GameAction.UseItem, content: GameContent) {
    val use = checkNotNull(content.items.getValue(action.item).use)
    if (state.survivor.pack.any { it.item == action.item }) {
        takeOneFromPack(action.item)
    } else {
        changeHome { it.copy(stash = it.stash.minusOne(action.item)) }
        record(GameEvent.ItemUsed(action.item))
    }
    restore(use.health, use.energy, content)
}

internal fun Draft.restore(health: Int, energy: Int, content: GameContent) {
    val most = content.limitsOf(state.survivor)
    val before = state.survivor
    changeSurvivor {
        it.copy(health = (it.health + health).coerceAtMost(most.health), energy = (it.energy + energy).coerceAtMost(most.energy))
    }
    val after = state.survivor
    if (after != before) record(GameEvent.SurvivorRestored(after.health - before.health, after.energy - before.energy))
}

internal fun Draft.takeOneFromPack(item: ItemTypeId) {
    changeSurvivor { it.copy(pack = it.pack.minusOne(item)) }
    record(GameEvent.ItemUsed(item))
}
