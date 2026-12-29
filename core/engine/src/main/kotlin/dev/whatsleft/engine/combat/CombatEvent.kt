package dev.whatsleft.engine.combat

import dev.whatsleft.model.EnemyId
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.PassageId
import dev.whatsleft.model.RoomId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What happens between the dead and the living. */
@Serializable
sealed interface CombatEvent : GameEvent {
    /** Let out of a cell, and awake. */
    @Serializable
    @SerialName("enemy_freed")
    data class EnemyFreed(val enemy: EnemyId, val kind: EnemyKind, val room: RoomId) : CombatEvent

    @Serializable
    @SerialName("enemy_appeared")
    data class EnemyAppeared(val enemy: EnemyId, val kind: EnemyKind, val room: RoomId, val through: PassageId) : CombatEvent

    @Serializable
    @SerialName("enemy_woke")
    data class EnemyWoke(val enemy: EnemyId) : CombatEvent

    @Serializable
    @SerialName("enemy_moved")
    data class EnemyMoved(val enemy: EnemyId, val from: RoomId, val to: RoomId, val through: PassageId) : CombatEvent

    @Serializable
    @SerialName("enemy_staggered")
    data class EnemyStaggered(val enemy: EnemyId) : CombatEvent

    @Serializable
    @SerialName("enemy_recovered")
    data class EnemyRecovered(val enemy: EnemyId) : CombatEvent

    @Serializable
    @SerialName("enemy_hurt")
    data class EnemyHurt(val enemy: EnemyId, val damage: Int) : CombatEvent

    @Serializable
    @SerialName("enemy_died")
    data class EnemyDied(val enemy: EnemyId) : CombatEvent

    /** A screamer saw the survivor on this turn. */
    @Serializable
    @SerialName("enemy_screamed")
    data class EnemyScreamed(val enemy: EnemyId) : CombatEvent

    /** It was killed up close. The harm it does follows as [SurvivorHurt]. */
    @Serializable
    @SerialName("enemy_burst")
    data class EnemyBurst(val enemy: EnemyId) : CombatEvent

    @Serializable
    @SerialName("survivor_hurt")
    data class SurvivorHurt(val by: EnemyId, val damage: Int, /** What armor took off it. */ val blocked: Int = 0) : CombatEvent

    @Serializable
    @SerialName("enemy_missed")
    data class EnemyMissed(val by: EnemyId) : CombatEvent

    /** The survivor sneaked in on it. If not [caught], it saw them coming. */
    @Serializable
    @SerialName("sneaked_up_on")
    data class SneakedUpOn(val enemy: EnemyId, val caught: Boolean) : CombatEvent
}
