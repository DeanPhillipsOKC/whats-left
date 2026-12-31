package dev.whatsleft.content

import dev.whatsleft.model.MoveId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A technique: a blow that somebody has to learn. Each weapon has one of its own, and the [line] says what is special about it. It costs [noise] and [energy] whether or not it
 * works, and [chance] is a percentage. Books and people can teach them later, which is why they have a file of their own.
 */
@Serializable
data class Move(
    val id: MoveId,
    val name: String,
    val line: String,
    val noise: Int,
    val chance: Int,
    /** The health it takes. With 0, it only does whatever else it does. */
    val hits: Int,
    val energy: Int = 0,
    val reach: Reach = Reach.HAND,
    val also: Also = Also.NOBODY,
    /** For [Also.AROUND], how far from the one that is hit, in points. */
    val around: Int = 0,
    /** The health that it takes from everybody else, when that isn't the same. */
    val others: Int? = null,
    /** Whoever it hits falls, however heavy. */
    val trips: Boolean = false,
    /** How far back the one that is hit goes, in points, unless it is too heavy. Everybody in its way falls too, and takes what [others] take. */
    val pushes: Int = 0,
    /** Armor stops nothing of it. */
    val pierces: Boolean = false,
    /** The weapon leaves the hand, and lies on the floor afterwards. */
    val flies: Boolean = false,
    /** What a gun uses up. */
    val rounds: Int = 1,
)

@Serializable
enum class Reach {
    @SerialName("hand") HAND,

    /** As far as they see, as long as nobody is in the way. */
    @SerialName("sight") SIGHT,
}

/** Who else a [Move] hits. */
@Serializable
enum class Also {
    @SerialName("nobody") NOBODY,

    /** The nearest other one within reach. */
    @SerialName("next") NEXT,
    @SerialName("in_reach") IN_REACH,

    /** Everybody close to the one that is hit. */
    @SerialName("around") AROUND,

    /** Everybody in line behind it, as far as anybody can see. */
    @SerialName("in_line") IN_LINE,
}

/**
 * What throwing something does. Either it hits one of the dead, which falls when it works, with this [chance], and lies on the floor afterwards.
 * Or it breaks where it lands, and draws whoever isn't on somebody already for so many turns.
 */
@Serializable
data class ThrowRules(val noise: Int, val chance: Int = 0, val hits: Int = 0, val drawsTurns: Int = 0, val drawsSteps: Int = 0) {
    val draws: Boolean get() = drawsTurns > 0
}
