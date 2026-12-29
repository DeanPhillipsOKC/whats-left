package dev.whatsleft.engine

import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What more than one part of the game can cause. */
@Serializable
sealed interface SharedEvent : GameEvent {
    /** The survivor tried [action], shown at [chance] percent. */
    @Serializable
    @SerialName("odds_rolled")
    data class OddsRolled(val action: GameAction, val chance: Int, val success: Boolean) : SharedEvent

    /** What an item or sleep gave back, after the limits. */
    @Serializable
    @SerialName("survivor_restored")
    data class SurvivorRestored(val health: Int, val energy: Int, val who: SurvivorId) : SharedEvent

    /** What [toll] took: [energy] first, and [health] for whatever was missing. */
    @Serializable
    @SerialName("energy_spent")
    data class EnergySpent(val energy: Int, val health: Int, val toll: Toll, val who: SurvivorId) : SharedEvent
}

/** What the survivor pays energy for. */
@Serializable
enum class Toll {
    /** Something the player chose to do. */
    @SerialName("deed") DEED,

    /** The time in a building. */
    @SerialName("clock") CLOCK,

    /** A night without anything to eat. */
    @SerialName("night") NIGHT,
}
