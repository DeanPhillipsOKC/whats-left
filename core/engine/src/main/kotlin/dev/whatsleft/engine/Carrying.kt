package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Survivor

/** Anything can be dropped, and anything on the floor here can be taken if there is room for it. */
internal fun carryActions(state: GameState, content: GameContent): List<GameAction> {
    val pack = state.survivor.pack
    val free = content.slotsFree(state.survivor)
    return pack.map { GameAction.DropItem(it.item) } +
        state.raid.room(state.raid.room).floor.filter { content.slotsFor(it.item) <= free }.map { GameAction.TakeItem(it.item) }
}

internal fun Draft.drop(item: ItemTypeId) {
    changeSurvivor {
        val pack = it.pack.minusOne(item)
        val isGone = pack.none { stack -> stack.item == item }
        it.copy(
            pack = pack,
            inHand = it.inHand.takeUnless { held -> isGone && held == item },
            worn = if (isGone) it.worn - item else it.worn,
        )
    }
    changeRoom(raid.room) { it.copy(floor = it.floor.plusStack(ItemStack(item, 1))) }
    record(GameEvent.ItemDropped(raid.room, item))
}

internal fun Draft.take(item: ItemTypeId, content: GameContent) {
    changeRoom(raid.room) { it.copy(floor = it.floor.minusOne(item)) }
    changeSurvivor { it.copy(pack = it.pack.plusStack(ItemStack(item, 1))) }
    record(GameEvent.ItemTaken(raid.room, item))
    fillEmptyHands(content)
}

internal fun GameContent.slotsFor(item: ItemTypeId): Int = if (items.getValue(item).heavy) rules.pack.heavyItemSlots else 1

internal fun GameContent.slotsUsed(pack: List<ItemStack>): Int = pack.sumOf { it.count * slotsFor(it.item) }

internal fun GameContent.slotsFree(survivor: Survivor): Int = (limitsOf(survivor).packSlots - slotsUsed(survivor.pack)).coerceAtLeast(0)

internal fun List<ItemStack>.plusStack(added: ItemStack): List<ItemStack> =
    if (any { it.item == added.item }) {
        map { if (it.item == added.item) it.copy(count = it.count + added.count) else it }
    } else {
        this + added
    }

internal fun List<ItemStack>.minusOne(item: ItemTypeId): List<ItemStack> =
    mapNotNull { if (it.item != item) it else if (it.count > 1) it.copy(count = it.count - 1) else null }
