package dev.whatsleft.app.people

import dev.whatsleft.model.Features
import kotlin.math.PI
import kotlin.math.roundToInt

/** The kinds of the dead. Each has a shape of its own, because in the dark there is little color. */
enum class Kind { SHAMBLER, RUNNER, SLEEPER, SCREAMER, RIOT, BLOATER, CRAWLER }

enum class Wear { LEATHER_JACKET, POLICE_VEST, COMBAT_VEST, BOARDS, GLOVES, HEADLAMP, RUNNING_SHOES }

enum class Tool { KNIFE, MACHETE, BAT, HAMMER, CROWBAR, AXE, PISTOL, SHOTGUN }

/** Everything about somebody that shows and stays the same while they move. The [number] of one of the dead says which arm it lost. */
data class Figure(
    val features: Features, val kind: Kind? = null, val number: Int = 0, val mood: Mood = Mood.WARY, val wears: Set<Wear> = emptySet(), val holds: Tool? = null, val pack: Boolean = false,
    /** From 0 to 2: how much blood and dirt is on them. Everybody has some dirt. */
    val stained: Int = 0,
) {
    /** 1 when they lie with the head to the right, and −1 to the left. */
    val falls: Int get() = if (number % 2 == 1) 1 else -1
}

/** How they stand. [step] is −1 or 1 with one foot in front, and [busy] is with both hands up. */
internal data class Stance(val facing: Facing = Facing.TOWARD, val step: Int = 0, val busy: Boolean = false)

/** Eight directions from five drawings: the three to the left are those to the right, mirrored. [angle] is in radians, with 0 to the right and a quarter turn down. */
internal fun facing(angle: Float): Pair<Facing, Boolean> {
    val eighth = (angle / (PI.toFloat() / 4)).roundToInt().mod(8)
    return listOf(Facing.SIDE, Facing.HALF_TOWARD, Facing.TOWARD, Facing.HALF_TOWARD, Facing.SIDE, Facing.HALF_AWAY, Facing.AWAY, Facing.HALF_AWAY)[eighth] to (eighth in 3..5)
}
