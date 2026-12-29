package dev.whatsleft.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Everybody in the building who is still up or could get up again, and where they are. */
@Serializable
data class Crowd(val people: Map<SurvivorId, Stand>, val dead: List<Dead>)

/** A direction, as so many points along each side. Only the angle counts, and not how long it is. */
@Serializable
data class Facing(val dx: Int, val dy: Int)

/** Somebody alive, and what they have left of this turn. */
@Serializable
data class Stand(
    val at: Place,
    val facing: Facing,
    /** The actions that are left in this turn. */
    val actions: Int,
    /** Ready for the next one that bites. It is over when the dead have had their turn. */
    val guards: Boolean = false,
    /** Has done nothing in this turn but sneak or stand still. */
    val isQuiet: Boolean = true,
)

/** One of the dead. */
@Serializable
data class Dead(
    val id: EnemyId,
    val kind: EnemyKind,
    val at: Place,
    val facing: Facing,
    val health: Int,
    val mood: Mood,
    /** Who it has noticed. The arrows on the screen follow this. */
    val after: SurvivorId? = null,
    /** It lies on the floor, and takes its next turn to get up. */
    val isDown: Boolean = false,
)

@Serializable
enum class Mood {
    /** Lies still until something wakes it. */
    @SerialName("asleep") ASLEEP,

    /** On its feet, and has noticed nobody. */
    @SerialName("idle") IDLE,

    /** Has noticed somebody. */
    @SerialName("hunting") HUNTING,
}
