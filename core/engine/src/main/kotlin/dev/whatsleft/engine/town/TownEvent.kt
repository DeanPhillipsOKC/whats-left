package dev.whatsleft.engine.town

import dev.whatsleft.model.BuildingId
import dev.whatsleft.model.GameEvent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What happens outside. */
@Serializable
sealed interface TownEvent : GameEvent {
    /** Rooms, passages and enemies in later events are those of this building. */
    @Serializable
    @SerialName("building_entered")
    data class BuildingEntered(val building: BuildingId) : TownEvent

    /** So many [hours] of the day are over. */
    @Serializable
    @SerialName("came_home")
    data class CameHome(val hours: Int) : TownEvent
}
