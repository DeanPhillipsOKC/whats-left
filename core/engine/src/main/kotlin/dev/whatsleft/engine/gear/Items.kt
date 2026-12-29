package dev.whatsleft.engine.gear

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.limitsOf
import dev.whatsleft.engine.minusOne
import dev.whatsleft.engine.restore
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemTypeId

/** Everything in the pack, and at home in the stash, that would do some good now. An item that would change nothing is not offered. */
internal fun itemActions(state: GameState, content: GameContent): List<GearAction> {
    val survivor = state.survivor
    val most = content.limitsOf(survivor)
    val within = if (state.isAtHome) (survivor.pack + state.home.stash).distinctBy { it.item } else survivor.pack
    return within.filter { stack ->
        val use = content.items.getValue(stack.item).use
        use != null && ((use.health > 0 && survivor.health < most.health) || (use.energy > 0 && survivor.energy < most.energy))
    }.map { GearAction.UseItem(it.item) }
}

/** Works at once, before the turns it takes have passed. */
internal fun Draft.useItem(action: GearAction.UseItem, content: GameContent) {
    val use = checkNotNull(content.items.getValue(action.item).use)
    if (state.survivor.pack.any { it.item == action.item }) {
        takeOneFromPack(action.item)
    } else {
        changeHome { it.copy(stash = it.stash.minusOne(action.item)) }
        record(GearEvent.ItemUsed(action.item))
    }
    restore(use.health, use.energy, content)
}

internal fun Draft.takeOneFromPack(item: ItemTypeId) {
    changeSurvivor { it.copy(pack = it.pack.minusOne(item)) }
    record(GearEvent.ItemUsed(item))
}
