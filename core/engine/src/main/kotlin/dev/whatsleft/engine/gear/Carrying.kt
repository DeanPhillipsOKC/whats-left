package dev.whatsleft.engine.gear

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.content.Recipe
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.limitsOf
import dev.whatsleft.engine.minusOne
import dev.whatsleft.engine.plusStack
import dev.whatsleft.engine.room
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Survivor

internal fun Draft.drop(item: ItemTypeId) {
    takeOut(item)
    changeRoom(raid.room) { it.copy(floor = it.floor.plusStack(ItemStack(item, 1))) }
    record(GearEvent.ItemDropped(raid.room, item))
}

/** One less in the pack. What is gone is neither held nor worn. */
internal fun Draft.takeOut(item: ItemTypeId) {
    changeSurvivor {
        val pack = it.pack.minusOne(item)
        val isGone = pack.none { stack -> stack.item == item }
        it.copy(
            pack = pack,
            inHand = it.inHand.takeUnless { held -> isGone && held == item },
            worn = if (isGone) it.worn - item else it.worn,
        )
    }
}

internal fun Draft.take(item: ItemTypeId, content: GameContent) {
    changeRoom(raid.room) { it.copy(floor = it.floor.minusOne(item)) }
    changeSurvivor { it.copy(pack = it.pack.plusStack(ItemStack(item, 1))) }
    record(GearEvent.ItemTaken(raid.room, item))
    useAtOnce(item, content)
    fillEmptyHands(content)
}

/** Small things share a slot. */
internal fun GameContent.slotsUsed(stack: ItemStack): Int = items.getValue(stack.item).let { (stack.count + it.perSlot - 1) / it.perSlot * if (it.heavy) rules.pack.heavyItemSlots else 1 }

internal fun GameContent.slotsUsed(pack: List<ItemStack>): Int = pack.sumOf(::slotsUsed)

/** What is really in the pack. The weapon in hand and everything worn are still carried, but take no room in it. Of two of the same, only one is in use. */
internal fun Survivor.stowed(): List<ItemStack> = (worn + listOfNotNull(inHand)).fold(pack) { left, used -> left.minusOne(used) }

internal fun GameContent.slotsUsed(survivor: Survivor): Int = slotsUsed(survivor.stowed())

/** The hand or the place on the body for this [item] is free. */
private fun GameContent.canUseAtOnce(survivor: Survivor, item: ItemTypeId): Boolean {
    val type = items.getValue(item)
    return if (type.attack != null) survivor.inHand == null else ItemTag.CLOTHING in type.tags && item !in survivor.worn && (type.armor == null || armorOf(survivor) == null)
}

/** Something for which there was no room in the pack goes straight into the free hand, or on. */
internal fun Draft.useAtOnce(item: ItemTypeId, content: GameContent) {
    // Nobody knows before a search that there is armor in it, so what is shown of the next bites has to be without it.
    if (trial != null) return
    val person = state.survivor
    if (content.slotsUsed(person) <= content.limitsOf(person).packSlots || !content.canUseAtOnce(person, item)) return
    if (content.items.getValue(item).attack != null) hold(item) else wear(item, content)
}

/** What has no room in the pack once somebody takes this [item] in hand or puts it on, or null. It stays behind. */
internal fun GameContent.leftFor(survivor: Survivor, item: ItemTypeId): ItemTypeId? {
    val isWeapon = items.getValue(item).attack != null
    val old = (if (isWeapon) survivor.inHand else survivor.worn.firstOrNull { items.getValue(item).armor != null && items.getValue(it).armor != null }) ?: return null
    return old.takeIf { it != item && isTooMuch(if (isWeapon) survivor.copy(inHand = item) else survivor.copy(worn = survivor.worn - old + item)) }
}

/** The same for taking this [item] off. */
internal fun GameContent.leftWithout(survivor: Survivor, item: ItemTypeId): ItemTypeId? = item.takeIf { isTooMuch(survivor.copy(worn = survivor.worn - item)) }

private fun GameContent.isTooMuch(survivor: Survivor) = slotsUsed(survivor) > limitsOf(survivor).packSlots

/** On the floor here, or in the stash at home. */
internal fun Draft.leave(item: ItemTypeId) {
    if (!state.isAtHome) return drop(item)
    takeOut(item)
    changeHome { it.copy(stash = it.stash.plusStack(ItemStack(item, 1))) }
    record(GearEvent.ItemPutAway(ItemStack(item, 1)))
}

/** How many more of these somebody can carry. The last slot with some of them can have room left, and one can go straight into the hand or on. */
internal fun GameContent.roomFor(survivor: Survivor, item: ItemTypeId): Int {
    val type = items.getValue(item)
    val free = (limitsOf(survivor).packSlots - slotsUsed(survivor)).coerceAtLeast(0)
    val has = survivor.stowed().firstOrNull { it.item == item }?.count ?: 0
    return free / (if (type.heavy) rules.pack.heavyItemSlots else 1) * type.perSlot + (type.perSlot - has % type.perSlot) % type.perSlot + if (canUseAtOnce(survivor, item)) 1 else 0
}

internal fun Survivor.canMake(recipe: Recipe): Boolean =
    recipe.uses.all { part -> pack.any { it.item == part.item && it.count >= part.count } } &&
        (recipe.tools.isEmpty() || pack.any { it.item in recipe.tools })
