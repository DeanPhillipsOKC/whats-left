package dev.whatsleft.engine.fight

import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.MoveId
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Place
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What somebody can do with an action of their turn. */
@Serializable
sealed interface FightAction : GameAction {
    /** By the shortest way. It takes as many actions as it needs. */
    @Serializable
    @SerialName("step_to")
    data class Walk(val who: SurvivorId, val to: Place, val pace: Pace = Pace.WALK) : FightAction

    /** Walks there first when it is out of reach, which takes one action more. */
    @Serializable
    @SerialName("hit")
    data class Strike(val who: SurvivorId, val target: EnemyId) : FightAction

    /** The same. It goes a step back, or falls over whatever is behind it. */
    @Serializable
    @SerialName("push")
    data class Shove(val who: SurvivorId, val target: EnemyId) : FightAction

    /** With the gun in hand, from where they stand. Nothing may be in the way. */
    @Serializable
    @SerialName("fire")
    data class Shoot(val who: SurvivorId, val target: EnemyId) : FightAction

    /** What only their weapon can do, or later what they have learned. By hand, they walk there first when it is out of reach. */
    @Serializable
    @SerialName("special")
    data class Special(val who: SurvivorId, val move: MoveId, val target: EnemyId) : FightAction

    /** Something from the pack at one of the dead. It lies on the floor afterwards. */
    @Serializable
    @SerialName("throw_at")
    data class ThrowAt(val who: SurvivorId, val item: ItemTypeId, val target: EnemyId) : FightAction

    /** Something from the pack that breaks where it lands, and draws them there. */
    @Serializable
    @SerialName("throw_to")
    data class ThrowTo(val who: SurvivorId, val item: ItemTypeId, val to: Place) : FightAction

    /** Gets a hold of it, for somebody else to strike. It does nothing in its next turn, unless they let go before. */
    @Serializable
    @SerialName("grip")
    data class Hold(val who: SurvivorId, val target: EnemyId) : FightAction

    /** All of the dead in view go for them, and not for whoever is with them. */
    @Serializable
    @SerialName("call")
    data class Call(val who: SurvivorId) : FightAction

    /** Throws off the next one that bites. */
    @Serializable
    @SerialName("guard")
    data class Guard(val who: SurvivorId) : FightAction

    /** Now the dead have their turn. */
    @Serializable
    @SerialName("end_turn")
    data object EndTurn : FightAction
}
