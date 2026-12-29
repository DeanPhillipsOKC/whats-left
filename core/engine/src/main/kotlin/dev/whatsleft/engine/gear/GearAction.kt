package dev.whatsleft.engine.gear

import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RecipeId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What can be done with what somebody carries, wears and has put away. */
@Serializable
sealed interface GearAction : GameAction {
    /** Eats, drinks or applies one from the pack, or at home from the stash. */
    @Serializable
    @SerialName("use_item")
    data class UseItem(val item: ItemTypeId) : GearAction

    /** Takes a weapon from the pack in hand, in place of the one there now. */
    @Serializable
    @SerialName("hold_item")
    data class HoldItem(val item: ItemTypeId) : GearAction

    @Serializable
    @SerialName("wear_item")
    data class WearItem(val item: ItemTypeId) : GearAction

    /** Only for armor, because nothing else worn has a drawback. */
    @Serializable
    @SerialName("take_off")
    data class TakeOffItem(val item: ItemTypeId) : GearAction

    /** Puts one from the pack on the floor of this room. Also takes it out of hand or off if it was the last one. */
    @Serializable
    @SerialName("drop_item")
    data class DropItem(val item: ItemTypeId) : GearAction

    /** Puts one from the floor of this room in the pack. */
    @Serializable
    @SerialName("take_item")
    data class TakeItem(val item: ItemTypeId) : GearAction

    /** Makes something from the pack. [door] is what it goes on, and null for what is made in the room itself. */
    @Serializable
    @SerialName("craft")
    data class Craft(val recipe: RecipeId, val door: PassageId?) : GearAction

    /** Puts all of it from the pack in the stash. */
    @Serializable
    @SerialName("put_away")
    data class PutAway(val item: ItemTypeId) : GearAction

    /** Puts one from the stash in the pack. */
    @Serializable
    @SerialName("take_along")
    data class TakeAlong(val item: ItemTypeId) : GearAction
}
