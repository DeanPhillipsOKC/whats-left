package dev.whatsleft.engine.indoors

import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.Order
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RecipeId
import dev.whatsleft.model.RoomId
import dev.whatsleft.model.SearchCare
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Everything in a building that isn't a fight. It goes on until it is done or something stops it. Whoever is too far away walks there first. */
@Serializable
sealed interface IndoorAction : GameAction {
    /** What one person does. */
    @Serializable
    sealed interface Deed : IndoorAction {
        val who: SurvivorId
    }

    /** What is done at a door or a window. */
    @Serializable
    sealed interface AtDoor : Deed {
        val door: PassageId
    }

    /**
     * The room that [who] is in, or one that they have to walk to first. When a search of it was broken off, this goes on with it. It begins with
     * whatever stands at the [first] index of the furniture.
     */
    @Serializable
    @SerialName("search_room")
    data class Search(override val who: SurvivorId, val care: SearchCare, val room: RoomId? = null, val first: Int? = null) : Deed

    /** Eats, drinks or applies one from their pack. */
    @Serializable
    @SerialName("use_up")
    data class Use(override val who: SurvivorId, val item: ItemTypeId) : Deed

    /** Something that is made in the hands: a lure for this spot, or armor. */
    @Serializable
    @SerialName("make")
    data class Make(override val who: SurvivorId, val recipe: RecipeId) : Deed

    /** Takes everything out of the prize of this building. */
    @Serializable
    @SerialName("open_the_prize")
    data class OpenPrize(override val who: SurvivorId) : Deed

    /** Uses what only this kind of building has. */
    @Serializable
    @SerialName("use_the_feature")
    data class UseFeature(override val who: SurvivorId) : Deed

    /** Takes a weapon from the pack in hand. */
    @Serializable
    @SerialName("take_in_hand")
    data class Hold(override val who: SurvivorId, val item: ItemTypeId) : Deed

    @Serializable
    @SerialName("put_on")
    data class Wear(override val who: SurvivorId, val item: ItemTypeId) : Deed

    @Serializable
    @SerialName("put_off")
    data class TakeOff(override val who: SurvivorId, val item: ItemTypeId) : Deed

    /** Takes no time at all. */
    @Serializable
    @SerialName("let_go")
    data class Drop(override val who: SurvivorId, val item: ItemTypeId) : Deed

    @Serializable
    @SerialName("pick_up")
    data class PickUp(override val who: SurvivorId, val item: ItemTypeId) : Deed

    /** With the key. */
    @Serializable
    @SerialName("unlock")
    data class Unlock(override val who: SurvivorId, override val door: PassageId) : AtDoor

    @Serializable
    @SerialName("pick_lock")
    data class PickLock(override val who: SurvivorId, override val door: PassageId) : AtDoor

    @Serializable
    @SerialName("force")
    data class Force(override val who: SurvivorId, override val door: PassageId) : AtDoor

    @Serializable
    @SerialName("smash_window")
    data class SmashWindow(override val who: SurvivorId, override val door: PassageId) : AtDoor

    /** Behind them or in front of somebody. The dead have to break it. */
    @Serializable
    @SerialName("shut_door")
    data class Shut(override val who: SurvivorId, override val door: PassageId) : AtDoor

    @Serializable
    @SerialName("open_door")
    data class Open(override val who: SurvivorId, override val door: PassageId) : AtDoor

    @Serializable
    @SerialName("board_up")
    data class BoardUp(override val who: SurvivorId, override val door: PassageId) : AtDoor

    @Serializable
    @SerialName("unboard")
    data class TakeDownBoards(override val who: SurvivorId, override val door: PassageId) : AtDoor

    /** Out of the building. */
    @Serializable
    @SerialName("leave")
    data class Leave(override val who: SurvivorId, override val door: PassageId) : AtDoor

    /** Whoever was found in here comes along. */
    @Serializable
    @SerialName("bring_along")
    data class BringAlong(override val who: SurvivorId) : Deed

    /** Whoever was found in here has to manage without them, and is gone. */
    @Serializable
    @SerialName("leave_behind")
    data class LeaveBehind(override val who: SurvivorId) : Deed

    /** Pulls over what stands at this [index] in the [room], onto whoever is in front of it. */
    @Serializable
    @SerialName("pull_over")
    data class PullOver(override val who: SurvivorId, val room: RoomId, val index: Int) : Deed

    /** Takes what fits out of the pack at this [index], which somebody lost in here. The rest stays in it. */
    @Serializable
    @SerialName("take_the_pack")
    data class TakePack(override val who: SurvivorId, val index: Int) : Deed

    /** Stays beside [whom] until they stand again. */
    @Serializable
    @SerialName("help_up")
    data class HelpUp(override val who: SurvivorId, val whom: SurvivorId) : Deed

    /** An order for whoever is with you, or for everybody when [to] is null. It takes no time. */
    @Serializable
    @SerialName("shout")
    data class Shout(val order: Order, val to: SurvivorId? = null) : IndoorAction

    /** Until it is quiet, or somebody finds them. */
    @Serializable
    @SerialName("hide")
    data object LieLow : IndoorAction

    /** One turn in a fight. Without one it is until something happens, or the hour strikes. */
    @Serializable
    @SerialName("wait")
    data object Wait : IndoorAction
}
