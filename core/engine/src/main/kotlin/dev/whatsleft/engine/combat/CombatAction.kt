package dev.whatsleft.engine.combat

import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.PassageId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What can be done about the dead. */
@Serializable
sealed interface CombatAction : GameAction {
    /** One that is [sure] always hits as hard as it can, and takes more energy. */
    @Serializable
    @SerialName("strike")
    data class Strike(val enemy: EnemyId, val sure: Boolean = false) : CombatAction

    /** Pushes it out by the door [through] and shuts that behind it, or only off balance when that is null. */
    @Serializable
    @SerialName("shove")
    data class Shove(val enemy: EnemyId, val through: PassageId? = null) : CombatAction

    @Serializable
    @SerialName("shoot")
    data class Shoot(val enemy: EnemyId) : CombatAction

    @Serializable
    @SerialName("slip_past")
    data class SlipPast(val through: PassageId) : CombatAction

    /** Gets past everything in the way for certain, at a price in energy. */
    @Serializable
    @SerialName("sprint_past")
    data class SprintPast(val through: PassageId) : CombatAction
}
