package dev.whatsleft.engine.gear

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.limitsOf
import dev.whatsleft.engine.minusOne
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.room
import dev.whatsleft.model.GameState
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Survivor

/** Anything can be dropped, and anything on the floor here can be taken if there is room for it. */
internal fun carryActions(state: GameState, content: GameContent): List<GearAction> {
    val pack = state.survivor.pack
    return pack.map { GearAction.DropItem(it.item) } +
        state.raid.room(state.raid.room).floor.filter { content.roomFor(state.survivor, it.item) > 0 }.map { GearAction.TakeItem(it.item) }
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
    record(GearEvent.ItemDropped(raid.room, item))
}

internal fun Draft.take(item: ItemTypeId, content: GameContent) {
    changeRoom(raid.room) { it.copy(floor = it.floor.minusOne(item)) }
    changeSurvivor { it.copy(pack = it.pack.plusStack(ItemStack(item, 1))) }
    record(GearEvent.ItemTaken(raid.room, item))
    fillEmptyHands(content)
}

/** Small things share a slot. */
internal fun GameContent.slotsUsed(stack: ItemStack): Int = items.getValue(stack.item).let { (stack.count + it.perSlot - 1) / it.perSlot * if (it.heavy) rules.pack.heavyItemSlots else 1 }

internal fun GameContent.slotsUsed(pack: List<ItemStack>): Int = pack.sumOf(::slotsUsed)

/** How many more of these fit in the pack. The last slot with some of them can have room left. */
internal fun GameContent.roomFor(survivor: Survivor, item: ItemTypeId): Int {
    val type = items.getValue(item)
    val free = (limitsOf(survivor).packSlots - slotsUsed(survivor.pack)).coerceAtLeast(0)
    val has = survivor.pack.firstOrNull { it.item == item }?.count ?: 0
    return free / (if (type.heavy) rules.pack.heavyItemSlots else 1) * type.perSlot + (type.perSlot - has % type.perSlot) % type.perSlot
}
