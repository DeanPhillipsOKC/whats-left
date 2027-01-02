package dev.whatsleft.engine.raid

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.ActionRules
import dev.whatsleft.content.FeatureType
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Lever
import dev.whatsleft.content.SearchCost
import dev.whatsleft.content.Vault
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.gear.roomFor
import dev.whatsleft.engine.gear.useAtOnce
import dev.whatsleft.engine.plusStack
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.Raid
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.RoomTypeId
import dev.whatsleft.model.SearchCare

/** In the cellar or the loft, the room above it is out of sight. Anywhere else, the other one is. */
fun Raid.outOfSight(): RoomId? = building.rooms.firstOrNull { it.under != null }?.let { if (it.id == room) it.under else it.id }

/** The rooms that can be seen now, which are all those that have been seen, but for one. */
fun Raid.inSight(): Set<RoomId> = building.rooms.filter { it.seen }.map { it.id }.toSet() - setOfNotNull(outOfSight())

/** Puts it in the pack, straight into the hand or on when there is only room there, and on the floor of this room as far as there is no space. */
internal fun Draft.find(stack: ItemStack, content: GameContent, here: RoomId = raid.room) {
    val taken = stack.count.coerceAtMost(content.roomFor(state.survivor, stack.item))
    if (taken > 0) {
        val takenStack = stack.copy(count = taken)
        changeSurvivor { it.copy(pack = it.pack.plusStack(takenStack)) }
        record(RaidEvent.ItemFound(here, takenStack, state.you))
        useAtOnce(stack.item, content)
    }
    if (stack.count > taken) {
        val leftStack = stack.copy(count = stack.count - taken)
        changeRoom(here) { it.copy(floor = it.floor.plusStack(leftStack)) }
        record(RaidEvent.ItemLeftBehind(here, leftStack, state.you))
    }
}

internal fun ActionRules.of(care: SearchCare): SearchCost = when (care) {
    SearchCare.CAREFUL -> searchCarefully
    SearchCare.FAST -> searchFast
}

/** What only this kind of building has, until it is used up. */
internal fun GameContent.featureOf(raid: Raid): FeatureType? = raid.building.feature?.takeIf { !it.used }?.let { buildings.getValue(raid.building.type).feature }

/** What the prize takes to open while it is still locked, or null when it is not. */
internal fun GameContent.forcedPrize(raid: Raid): ActionCost? = when (val feature = featureOf(raid)) {
    is Lever -> feature.forced
    is Vault -> feature.forced
    else -> null
}

internal fun Raid.roomOf(type: RoomTypeId) = building.rooms.first { it.type == type }.id
