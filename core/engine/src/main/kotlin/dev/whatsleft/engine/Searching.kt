package dev.whatsleft.engine

import dev.whatsleft.content.ActionRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.RunRules
import dev.whatsleft.content.SearchCost
import dev.whatsleft.model.Enemy
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SearchState

/** A fast search can be followed by a careful one. Anything else would search the same spots again. */
internal fun searchActions(state: GameState): List<GameAction> =
    when (state.raid.room(state.raid.room).search) {
        SearchState.UNTOUCHED -> listOf(SearchCare.CAREFUL, SearchCare.FAST)
        SearchState.SEARCHED_FAST -> listOf(SearchCare.CAREFUL)
        SearchState.SEARCHED_CAREFULLY -> emptyList()
    }.map(GameAction::Search)

/** Only where the survivor knows their way around, and never while one of the dead that they can see is awake. */
internal fun lieLowActions(state: GameState): List<GameAction> =
    if (state.raid.room(state.raid.room).search != SearchState.UNTOUCHED && !state.raid.seesTheDead()) listOf(GameAction.LieLow) else emptyList()

private fun Raid.seesTheDead(): Boolean = inSight().let { rooms -> enemies.any { it.awake && it.room in rooms } }

/** In the cellar, the room above it is out of sight. Anywhere else, the cellar is. */
fun Raid.outOfSight(): RoomId? = building.rooms.firstOrNull { it.under != null }?.let { if (it.id == room) it.under else it.id }

/** The rooms that can be seen now, which are all those that have been seen, but for one. */
fun Raid.inSight(): Set<RoomId> = building.rooms.filter { it.seen }.map { it.id }.toSet() - setOfNotNull(outOfSight())

/** Those the survivor can see asleep in this room, who wake if it is searched. */
internal fun Raid.sleepersHere(): List<Enemy> = enemies.filter { it.room == room && it.kind == EnemyKind.SLEEPER && !it.awake }

internal fun Draft.search(action: GameAction.Search, content: GameContent, random: RandomStream) {
    val here = raid.room
    val findsPercent = content.rules.actions.of(action.care).findsPercent
    val searched = when (action.care) {
        SearchCare.CAREFUL -> SearchState.SEARCHED_CAREFULLY
        SearchCare.FAST -> SearchState.SEARCHED_FAST
    }
    record(GameEvent.RoomSearched(here, action.care))
    wake { it.room == raid.room }

    val hidden = mutableListOf<ItemStack>()
    for (stack in raid.room(here).loot) {
        val found = (1..stack.count).count { random.nextInt(100) < findsPercent }
        if (found > 0) find(stack.copy(count = found), content)
        if (stack.count > found) hidden += stack.copy(count = stack.count - found)
    }
    changeRoom(here) { it.copy(search = searched, loot = hidden) }
    fillEmptyHands(content)
}

/** Puts it in the pack, and on the floor of this room as far as there is no space. */
private fun Draft.find(stack: ItemStack, content: GameContent) {
    val here = raid.room
    val taken = stack.count.coerceAtMost(content.slotsFree(state.survivor) / content.slotsFor(stack.item))
    if (taken > 0) {
        val takenStack = stack.copy(count = taken)
        changeSurvivor { it.copy(pack = it.pack.plusStack(takenStack)) }
        record(GameEvent.ItemFound(here, takenStack))
    }
    if (stack.count > taken) {
        val leftStack = stack.copy(count = stack.count - taken)
        changeRoom(here) { it.copy(floor = it.floor.plusStack(leftStack)) }
        record(GameEvent.ItemLeftBehind(here, leftStack))
    }
}

internal fun prizeActions(state: GameState): List<GameAction> =
    if (state.raid.building.prize.let { it.room == state.raid.room && !it.opened }) listOf(GameAction.OpenPrize) else emptyList()

/** Everything in it is found for certain. It wakes whoever sleeps in the room, as a search does. */
internal fun Draft.openPrize(content: GameContent) {
    val prize = raid.building.prize
    changeRaid { it.copy(building = it.building.copy(prize = prize.copy(holds = emptyList(), opened = true))) }
    record(GameEvent.PrizeOpened(prize.room))
    wake { it.room == raid.room }
    prize.holds.forEach { find(it, content) }
    fillEmptyHands(content)
}

/** What leaving now adds to the score. */
internal fun Raid.worth(rules: RunRules): Int = when {
    building.prize.opened -> if (risky) rules.risky.prizeCounts else 1
    roomsSearched >= rules.roomsToCount -> 1
    else -> 0
}

internal fun ActionRules.of(care: SearchCare): SearchCost = when (care) {
    SearchCare.CAREFUL -> searchCarefully
    SearchCare.FAST -> searchFast
}
