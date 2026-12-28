package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack

/** Anything can be put away, and whatever fits in the pack can be taken along. */
internal fun stashActions(state: GameState, content: GameContent): List<GameAction> {
    val free = content.slotsFree(state.survivor)
    return state.survivor.pack.map { GameAction.PutAway(it.item) } +
        state.home.stash.filter { content.slotsFor(it.item) <= free }.map { GameAction.TakeAlong(it.item) }
}

internal fun Draft.putAway(action: GameAction.PutAway) {
    val stack = state.survivor.pack.first { it.item == action.item }
    changeSurvivor { it.copy(pack = it.pack - stack, inHand = it.inHand.takeIf { held -> held != action.item }, worn = it.worn - action.item) }
    changeHome { it.copy(stash = it.stash.plusStack(stack)) }
    record(GameEvent.ItemPutAway(stack))
}

internal fun Draft.takeAlong(action: GameAction.TakeAlong, content: GameContent) {
    changeHome { it.copy(stash = it.stash.minusOne(action.item)) }
    changeSurvivor { it.copy(pack = it.pack.plusStack(ItemStack(action.item, 1))) }
    record(GameEvent.ItemTakenAlong(action.item))
    fillEmptyHands(content)
}
