package dev.whatsleft.engine

import dev.whatsleft.content.ActionRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.SearchCost
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Raid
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

/** Those who lie in the survivor's room, and wake if it is searched. */
internal fun Raid.sleepersHere(): List<Enemy> = enemies.filter { it.room == room && it.kind == EnemyKind.SLEEPER && !it.awake }

internal fun Draft.search(action: GameAction.Search, content: GameContent, random: RandomStream) {
    val here = raid.room
    val findsPercent = content.rules.actions.of(action.care).findsPercent
    val searched = when (action.care) {
        SearchCare.CAREFUL -> SearchState.SEARCHED_CAREFULLY
        SearchCare.FAST -> SearchState.SEARCHED_FAST
    }
    record(GameEvent.RoomSearched(here, action.care))
    val waking = raid.sleepersHere()
    wakeSleepers { it in waking }

    var pack = state.survivor.pack
    val remaining = mutableListOf<ItemStack>()
    for (stack in raid.room(here).loot) {
        val found = (1..stack.count).count { random.nextInt(100) < findsPercent }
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
    // Any weapon beats bare hands, so the first one found needs no choice.
    if (state.survivor.inHand == null) {
        pack.firstOrNull { content.items.getValue(it.item).attack != null }?.let { hold(it.item) }
    }
}

internal fun ActionRules.of(care: SearchCare): SearchCost = when (care) {
    SearchCare.CAREFUL -> searchCarefully
    SearchCare.FAST -> searchFast
}

private fun GameContent.slotsFor(stack: ItemStack): Int =
    if (items.getValue(stack.item).heavy) rules.pack.heavyItemSlots else 1

private fun List<ItemStack>.plusStack(added: ItemStack): List<ItemStack> =
    if (any { it.item == added.item }) {
        map { if (it.item == added.item) it.copy(count = it.count + added.count) else it }
    } else {
        this + added
    }
