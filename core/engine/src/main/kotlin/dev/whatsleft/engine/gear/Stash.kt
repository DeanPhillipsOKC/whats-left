package dev.whatsleft.engine.gear

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.minusOne
import dev.whatsleft.engine.plusStack
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack

/** Anything can be put away, and whatever fits in the pack can be taken along. */
internal fun stashActions(state: GameState, content: GameContent): List<GearAction> {
    return state.survivor.pack.map { GearAction.PutAway(it.item) } +
        state.home.stash.filter { content.roomFor(state.survivor, it.item) > 0 }.map { GearAction.TakeAlong(it.item) }
}

internal fun Draft.putAway(action: GearAction.PutAway) {
    val stack = state.survivor.pack.first { it.item == action.item }
    changeSurvivor { it.copy(pack = it.pack - stack, inHand = it.inHand.takeIf { held -> held != action.item }, worn = it.worn - action.item) }
    changeHome { it.copy(stash = it.stash.plusStack(stack)) }
    record(GearEvent.ItemPutAway(stack))
}

internal fun Draft.takeAlong(action: GearAction.TakeAlong, content: GameContent) {
    changeHome { it.copy(stash = it.stash.minusOne(action.item)) }
    changeSurvivor { it.copy(pack = it.pack.plusStack(ItemStack(action.item, 1))) }
    record(GearEvent.ItemTakenAlong(action.item))
    useAtOnce(action.item, content)
    fillEmptyHands(content)
}
