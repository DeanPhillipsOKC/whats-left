package dev.whatsleft.engine.raid

import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Pace
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.SearchCare
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What can be done in a building while none of the dead is in the way. */
@Serializable
sealed interface RaidAction : GameAction {
    @Serializable
    @SerialName("move")
    data class Move(val through: PassageId, val pace: Pace) : RaidAction

    @Serializable
    @SerialName("search")
    data class Search(val care: SearchCare) : RaidAction

    /** Takes everything out of the prize of this building. */
    @Serializable
    @SerialName("open_prize")
    data object OpenPrize : RaidAction

    /** Keeps still in a room that was searched, so that the noise dies down sooner. */
    @Serializable
    @SerialName("lie_low")
    data object LieLow : RaidAction

    /** Uses what only this kind of building has. */
    @Serializable
    @SerialName("use_feature")
    data object UseFeature : RaidAction

    @Serializable
    @SerialName("unlock_door")
    data class UnlockDoor(val door: PassageId) : RaidAction

    @Serializable
    @SerialName("force_door")
    data class ForceDoor(val door: PassageId) : RaidAction

    @Serializable
    @SerialName("break_window")
    data class BreakWindow(val window: PassageId) : RaidAction

    /** Gets out of the building through a passage to the street. */
    @Serializable
    @SerialName("leave")
    data class Leave(val through: PassageId) : RaidAction

    /** Also opens a door again that was only shut. */
    @Serializable
    @SerialName("take_down_boards")
    data class TakeDownBoards(val door: PassageId) : RaidAction
}
