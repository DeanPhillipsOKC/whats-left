package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.SurvivorRules
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId

/** Everything in the pack that would do some good now. An item that would change nothing is not offered. */
internal fun itemActions(state: GameState, content: GameContent): List<GameAction> {
    val most = content.rules.survivor
    val survivor = state.survivor
    return survivor.pack.filter { stack ->
        val use = content.items.getValue(stack.item).use
        use != null && ((use.health > 0 && survivor.health < most.health) || (use.stamina > 0 && survivor.stamina < most.stamina))
    }.map { GameAction.UseItem(it.item) }
}

/** Works at once, before the turns it takes have passed. */
internal fun Draft.useItem(action: GameAction.UseItem, content: GameContent) {
    val use = checkNotNull(content.items.getValue(action.item).use)
    takeOneFromPack(action.item)
    restore(use.health, use.stamina, content.rules.survivor)
}

internal fun Draft.restore(health: Int, stamina: Int, most: SurvivorRules) {
    val before = state.survivor
    changeSurvivor {
        it.copy(health = (it.health + health).coerceAtMost(most.health), stamina = (it.stamina + stamina).coerceAtMost(most.stamina))
    }
    val after = state.survivor
    // A meal on the way is eaten even by one who needs nothing.
    if (after != before) record(GameEvent.SurvivorRestored(after.health - before.health, after.stamina - before.stamina))
}

internal fun Draft.takeOneFromPack(item: ItemTypeId) {
    changeSurvivor { it.copy(pack = it.pack.minusOne(item)) }
    record(GameEvent.ItemUsed(item))
}
