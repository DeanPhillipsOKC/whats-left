package dev.whatsleft.engine.fight

import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.ItemTypeId
import dev.whatsleft.model.MoveId
import dev.whatsleft.model.Place
import dev.whatsleft.model.SurvivorId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What happens between the dead and the living, in places. */
@Serializable
sealed interface FightEvent : GameEvent {
    @Serializable
    @SerialName("person_walked")
    data class PersonWalked(val who: SurvivorId, val path: List<Place>) : FightEvent

    @Serializable
    @SerialName("person_guards")
    data class PersonGuards(val who: SurvivorId) : FightEvent

    /** Those who come for them now, and went for somebody else before. */
    @Serializable
    @SerialName("person_called")
    data class PersonCalled(val who: SurvivorId, val targets: List<EnemyId>) : FightEvent

    /** Somebody tries this from where they stand. What comes of it follows. */
    @Serializable
    @SerialName("person_struck")
    data class PersonStruck(val action: FightAction.Blow) : FightEvent

    /** Out of the hand or the pack, and to where it came down. [target] is who it was meant for. */
    @Serializable
    @SerialName("thrown")
    data class Thrown(val who: SurvivorId, val item: ItemTypeId, val to: Place, val target: EnemyId? = null) : FightEvent

    /** They know it from now on. [by] is the weapon that taught them. */
    @Serializable
    @SerialName("technique_learned")
    data class TechniqueLearned(val who: SurvivorId, val move: MoveId, val by: ItemTypeId) : FightEvent

    @Serializable
    @SerialName("dead_hurt")
    data class DeadHurt(val target: EnemyId, val damage: Int, val dies: Boolean) : FightEvent

    /** Shoved from where it stood to another place. */
    @Serializable
    @SerialName("dead_pushed")
    data class DeadPushed(val target: EnemyId, val to: Place) : FightEvent

    @Serializable
    @SerialName("dead_fell")
    data class DeadFell(val target: EnemyId) : FightEvent

    @Serializable
    @SerialName("dead_got_up")
    data class DeadGotUp(val target: EnemyId) : FightEvent

    @Serializable
    @SerialName("dead_noticed")
    data class DeadNoticed(val target: EnemyId, val who: SurvivorId) : FightEvent

    /** It hasn't seen anybody for a while, and doesn't look for them any more. */
    @Serializable
    @SerialName("dead_lost")
    data class DeadLost(val target: EnemyId) : FightEvent

    @Serializable
    @SerialName("dead_walked")
    data class DeadWalked(val target: EnemyId, val path: List<Place>) : FightEvent

    /** [blocked] is what armor took off it. */
    @Serializable
    @SerialName("person_bitten")
    data class PersonBitten(val who: SurvivorId, val by: EnemyId, val damage: Int, val blocked: Int = 0) : FightEvent

    /** Whoever was on guard threw it off. */
    @Serializable
    @SerialName("bite_stopped")
    data class BiteStopped(val who: SurvivorId, val by: EnemyId) : FightEvent

    /** A strike has killed it, and everybody within reach gets hurt. */
    @Serializable
    @SerialName("dead_burst")
    data class DeadBurst(val target: EnemyId) : FightEvent

    /** By something that isn't a bite. [blocked] is what armor took off it. */
    @Serializable
    @SerialName("person_hurt")
    data class PersonHurt(val who: SurvivorId, val by: EnemyId, val damage: Int, val blocked: Int = 0) : FightEvent

    @Serializable
    @SerialName("person_fell")
    data class PersonFell(val who: SurvivorId) : FightEvent
}
