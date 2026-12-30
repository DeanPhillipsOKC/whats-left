package dev.whatsleft.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Somebody who is in the building already, in this [room], and waits. What they do next is up to whoever finds them. */
@Serializable
data class Meeting(
    val person: Survivor,
    val plight: Plight,
    val room: RoomId,
    /** The one thing they say. */
    val line: String,
    /** Somebody has been in their room. */
    val isKnown: Boolean = false,
)

/** Why somebody is still in there. */
@Serializable
enum class Plight {
    @SerialName("locked_in") LOCKED_IN,
    @SerialName("hurt") HURT,
    @SerialName("hiding") HIDING,
}
