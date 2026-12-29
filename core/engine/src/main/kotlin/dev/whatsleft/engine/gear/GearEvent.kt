package dev.whatsleft.engine.gear

import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.ItemStack
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RecipeId
import dev.whatsleft.model.RoomId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What happens to what somebody carries, wears and has put away. */
@Serializable
sealed interface GearEvent : GameEvent {
    @Serializable
    @SerialName("item_dropped")
    data class ItemDropped(val room: RoomId, val item: ItemTypeId) : GearEvent

    /** Picked up from the floor, where it was already seen. It was found or left behind before that. */
    @Serializable
    @SerialName("item_taken")
    data class ItemTaken(val room: RoomId, val item: ItemTypeId) : GearEvent

    /** The parts are gone, each with an [ItemUsed] of its own. */
    @Serializable
    @SerialName("crafted")
    data class Crafted(val recipe: RecipeId, val room: RoomId, val door: PassageId?) : GearEvent

    /** Fired or otherwise gone from the pack. */
    @Serializable
    @SerialName("item_used")
    data class ItemUsed(val item: ItemTypeId) : GearEvent

    /** Now the weapon in hand, by choice or because the hands were empty when it was found. */
    @Serializable
    @SerialName("item_held")
    data class ItemHeld(val item: ItemTypeId) : GearEvent

    @Serializable
    @SerialName("item_worn")
    data class ItemWorn(val item: ItemTypeId) : GearEvent

    @Serializable
    @SerialName("item_taken_off")
    data class ItemTakenOff(val item: ItemTypeId) : GearEvent

    @Serializable
    @SerialName("item_put_away")
    data class ItemPutAway(val stack: ItemStack) : GearEvent

    @Serializable
    @SerialName("item_taken_along")
    data class ItemTakenAlong(val item: ItemTypeId) : GearEvent
}
