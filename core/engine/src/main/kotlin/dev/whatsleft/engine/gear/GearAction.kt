package dev.whatsleft.engine.gear

import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RecipeId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What can be done at home with what somebody carries, wears and has put away. */
@Serializable
sealed interface GearAction : GameAction {
    /** Eats, drinks or applies one from the pack or the stash. */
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

    /** Puts all of it from the pack in the stash. */
    @Serializable
    @SerialName("put_away")
    data class PutAway(val item: ItemTypeId) : GearAction

    /** Puts one from the stash in the pack. */
    @Serializable
    @SerialName("take_along")
    data class TakeAlong(val item: ItemTypeId) : GearAction
}
