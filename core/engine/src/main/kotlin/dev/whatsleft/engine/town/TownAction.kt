package dev.whatsleft.engine.town

import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.GameAction
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What can be done outside, between home and the buildings. */
@Serializable
sealed interface TownAction : GameAction {
    /** Takes the road to this place, and goes in. */
    @Serializable
    @SerialName("go_out")
    data class GoOut(val to: BuildingId) : TownAction

    @Serializable
    @SerialName("go_home")
    data object GoHome : TownAction
}
