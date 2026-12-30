package dev.whatsleft.engine.fight

import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.MoveId
import dev.whatsleft.model.Place
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One choice, which is all that somebody does in a turn. Whoever is too far away for it walks there first, for as many turns as it takes, and does it
 * in the last of them.
 */
@Serializable
sealed interface FightAction : GameAction {
    val who: SurvivorId

    /** By the shortest way. */
    @Serializable
    @SerialName("step_to")
    data class Walk(override val who: SurvivorId, val to: Place) : FightAction

    @Serializable
    @SerialName("hit")
    data class Strike(override val who: SurvivorId, override val target: EnemyId) : Blow

    /** It goes a step back and falls, and so does whoever it runs into. */
    @Serializable
    @SerialName("push")
    data class Shove(override val who: SurvivorId, override val target: EnemyId) : Blow

    /** With the gun in hand. Nothing may be in the way. */
    @Serializable
    @SerialName("fire")
    data class Shoot(override val who: SurvivorId, override val target: EnemyId) : Blow

    /** What only their weapon can do. */
    @Serializable
    @SerialName("special")
    data class Special(override val who: SurvivorId, val move: MoveId, override val target: EnemyId) : Blow

    /** Something from the pack at one of the dead. It lies on the floor afterwards. */
    @Serializable
    @SerialName("throw_at")
    data class ThrowAt(override val who: SurvivorId, val item: ItemTypeId, override val target: EnemyId) : Blow

    /** Something from the pack that breaks where it lands, and draws them there. */
    @Serializable
    @SerialName("throw_to")
    data class ThrowTo(override val who: SurvivorId, val item: ItemTypeId, val to: Place) : FightAction

    /** All of the dead in view go for them, and not for whoever is with them. */
    @Serializable
    @SerialName("call")
    data class Call(override val who: SurvivorId) : FightAction

    /** Nobody bites them in this turn, and the first one that tries falls. */
    @Serializable
    @SerialName("guard")
    data class Guard(override val who: SurvivorId) : FightAction

    /** Meant for one of the dead. */
    @Serializable
    sealed interface Blow : FightAction {
        val target: EnemyId
    }
}
