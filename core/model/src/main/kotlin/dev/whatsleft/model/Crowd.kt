package dev.whatsleft.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Everybody in the building who is still up or could get up again, and where they are. */
@Serializable
data class Crowd(
    val people: Map<SurvivorId, Stand>,
    val dead: List<Dead>,
    /** Those who were ever in view. */
    val met: Set<EnemyId> = emptySet(),
    /** Where somebody waits who hasn't been talked to. The dead don't look for them. */
    val waiting: Place? = null,
    /** What somebody did last in this turn that could be heard. It is over when the turn is. */
    val lastNoise: Noise? = null,
)

/** Something that could be heard, and [who] did it, unless nobody did. */
@Serializable
data class Noise(val what: Sound, val who: SurvivorId? = null)

@Serializable
enum class Sound {
    @SerialName("blow") BLOW,
    @SerialName("shove") SHOVE,
    @SerialName("shot") SHOT,
    @SerialName("call") CALL,
    @SerialName("throw") THROW,
    @SerialName("search") SEARCH,
    @SerialName("door") DOOR,
    @SerialName("glass") GLASS,
    @SerialName("crash") CRASH,
    @SerialName("bell") BELL,
    @SerialName("work") WORK,
    @SerialName("lure") LURE,
    @SerialName("alarm") ALARM,
    @SerialName("scream") SCREAM,
}

/** A direction, as so many points along each side. Only the angle counts, and not how long it is. */
@Serializable
data class Facing(val dx: Int, val dy: Int)

/** Somebody alive, and what they do in this turn. */
@Serializable
data class Stand(
    val at: Place,
    val facing: Facing,
    /** Nobody bites them in this turn. It is over when the dead have had their turn. */
    val guards: Boolean = false,
    /** What they did in this turn was so loud. The building hears it when the turn is over. */
    val noise: Int = 0,
    /** What their armor has stopped since the door. The next building begins with whole armor. */
    val stopped: Int = 0,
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
    /** Where it goes: to whom it saw last, to what it heard, or to what broke. */
    val goes: Place? = null,
    /** So many turns ago it saw somebody last. */
    val lost: Int = 0,
    /** Something broke where it [goes], and for so many more turns it minds nothing else. */
    val drawn: Int = 0,
    /** It lies on the floor, and gets up with the last of so many of its turns. */
    val down: Int = 0,
    /** It has just walked past somebody it didn't see. Until its next turn, it is as open as from behind. */
    val isSurprised: Boolean = false,
    /** Somebody has called it, so it doesn't go for the nearest in its next turn. */
    val isCalled: Boolean = false,
) {
    val isDown: Boolean get() = down > 0

    /** Nobody knows that it is there until its room is searched, so nothing may tell the player about it. */
    val isHidden: Boolean get() = kind == EnemyKind.CRAWLER && mood == Mood.ASLEEP
}

@Serializable
enum class Mood {
    /** Lies still until something wakes it. */
    @SerialName("asleep") ASLEEP,

    /** On its feet, and has noticed nobody. */
    @SerialName("idle") IDLE,

    /** Has noticed somebody. */
    @SerialName("hunting") HUNTING,
}
