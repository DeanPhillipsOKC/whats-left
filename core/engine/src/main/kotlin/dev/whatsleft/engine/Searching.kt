package dev.whatsleft.engine

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState

/** A fast search can be followed by a careful one. Anything else would search the same spots again. */
internal fun searchActions(state: GameState): List<GameAction> =
    when (state.raid.room(state.raid.room).search) {
        SearchState.UNTOUCHED -> listOf(SearchCare.CAREFUL, SearchCare.FAST)
        SearchState.SEARCHED_FAST -> listOf(SearchCare.CAREFUL)
        SearchState.SEARCHED_CAREFULLY -> emptyList()
    }.map(GameAction::Search)

internal fun Draft.search(action: GameAction.Search, content: GameContent, random: RandomStream): ActionCost {
    val here = raid.room
    val (cost, searched) = when (action.care) {
        SearchCare.CAREFUL -> content.rules.actions.searchCarefully to SearchState.SEARCHED_CAREFULLY
        SearchCare.FAST -> content.rules.actions.searchFast to SearchState.SEARCHED_FAST
    }
    record(GameEvent.RoomSearched(here, action.care))
    wakeSleepers { it.room == here }

    var pack = state.survivor.pack
    val remaining = mutableListOf<ItemStack>()
    for (stack in raid.room(here).loot) {
        val found = (1..stack.count).count { random.nextInt(100) < cost.findsPercent }
        val slotsFree = content.rules.pack.slots - pack.sumOf { it.count * content.slotsFor(it) }
        val taken = found.coerceAtMost(slotsFree.coerceAtLeast(0) / content.slotsFor(stack))
        if (taken > 0) {
            val takenStack = stack.copy(count = taken)
            pack = pack.plusStack(takenStack)
            record(GameEvent.ItemFound(here, takenStack))
        }
        if (found > taken) record(GameEvent.ItemLeftBehind(here, stack.copy(count = found - taken)))
        if (stack.count > taken) remaining += stack.copy(count = stack.count - taken)
    }
    changeSurvivor { it.copy(pack = pack) }
    changeRoom(here) { it.copy(search = searched, loot = remaining) }
    return ActionCost(cost.turns, cost.noise)
}

private fun GameContent.slotsFor(stack: ItemStack): Int =
    if (items.getValue(stack.item).heavy) rules.pack.heavyItemSlots else 1

private fun List<ItemStack>.plusStack(added: ItemStack): List<ItemStack> =
    if (any { it.item == added.item }) {
        map { if (it.item == added.item) it.copy(count = it.count + added.count) else it }
    } else {
        this + added
    }
