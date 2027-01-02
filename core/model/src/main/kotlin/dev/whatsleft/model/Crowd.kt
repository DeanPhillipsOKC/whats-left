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
    /** Those with you who are down. The dead leave them alone, and somebody can help them up. */
    val fallen: Map<SurvivorId, Fallen> = emptyMap(),
    /** Where a body fell in this turn, or something broke. Everybody in those rooms hears it when the turn is over. */
    val thuds: List<Place> = emptyList(),
)

/** Somebody who can't get up alone. */
@Serializable
data class Fallen(
    val at: Place,
    val facing: Facing,
    /** So many turns somebody was beside them already. */
    val helped: Int = 0,
    val stopped: Int = 0,
    val found: List<ItemStack> = emptyList(),
)

/** What you can shout to those who are with you. */
@Serializable
enum class Order {
    @SerialName("protect") PROTECT,
    @SerialName("search") SEARCH,
    @SerialName("stay") STAY,
    @SerialName("out") OUT,
}

/** What somebody who is with you is told to do, and how far they are with it. */
@Serializable
data class Job(
    val order: Order = Order.PROTECT,
    /** They run back to you for so many more turns. */
    val afraid: Int = 0,
    /** There is nothing more to look for, or their hands are full. They are on the way back. */
    val done: Boolean = false,
    /** Found, and not given to you yet. */
    val found: List<ItemStack> = emptyList(),
    /** They guarded themselves in the last turn, and do something else now. */
    val braced: Boolean = false,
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
    /** Only for those who are with you. */
    val job: Job = Job(),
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
    /** So many times it heard a body fall, and slept on. The next time may be the last. */
    val stirred: Int = 0,
    /** Nothing drew it to where it [goes]. It only walks around. */
    val roams: Boolean = false,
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
